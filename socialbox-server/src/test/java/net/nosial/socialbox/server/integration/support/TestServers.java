package net.nosial.socialbox.server.integration.support;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TestServers
{
    public static final String COFFEE = "coffee.com";
    public static final String TEAPOT = "teapot.com";
    public static final String MILK = "milk.com";
    public static final String SUGAR = "sugar.com";
    public static final List<String> ALL = List.of(COFFEE, TEAPOT, MILK, SUGAR);
    public static final String MALLORY = "mallory.com";
    public static final String NONEXISTENT = "socialbox.invalid";
    public static final String ADMINISTRATOR = "keeper";
    public static final String MOCKS_PROPERTY = "socialbox.dns.mocks";
    private static final String DEFAULT_MOCKS = "../docker/test/dns-mocks.txt";
    public static final String SEED_PROPERTY = "socialbox.test.seed";
    public static final long SEED = Long.getLong(SEED_PROPERTY, new SecureRandom().nextLong());
    private static final String ADMINISTRATOR_PASSWORD = "the keeper of the test servers";
    private static final Map<String, Set<FunctionSet>> FUNCTION_SETS = Map.of(
            COFFEE, EnumSet.complementOf(EnumSet.of(FunctionSet.UNKNOWN)),
            TEAPOT, EnumSet.of(FunctionSet.CORE, FunctionSet.FILES, FunctionSet.INBOX, FunctionSet.CHATS, FunctionSet.P2P, FunctionSet.MANAGEMENT),
            MILK, EnumSet.of(FunctionSet.CORE, FunctionSet.FILES, FunctionSet.BOARDS, FunctionSet.INBOX, FunctionSet.REPORTS, FunctionSet.MANAGEMENT),
            SUGAR, EnumSet.of(FunctionSet.CORE, FunctionSet.FILES, FunctionSet.CHATS, FunctionSet.MANAGEMENT));
    private static final Set<String> PRIVATE_SPACES = Set.of(COFFEE, SUGAR);
    private static final Pattern HOST_KEY = Pattern.compile("host_private_key: \"([^\"]+)\"");
    private static final Map<String, String> INVITATION_CODES = new HashMap<>();
    private static boolean installed;

    private TestServers()
    {
    }

    public record Pick(List<String> matching, List<String> all)
    {
    }

    public static Pick pick(String testId, Servers needs)
    {
        List<String> shuffled = new ArrayList<>(ALL);
        Collections.shuffle(shuffled, new Random(SEED ^ testId.hashCode()));
        if(needs == null)
        {
            return new Pick(List.copyOf(shuffled), List.copyOf(shuffled));
        }

        List<FunctionSet> every = List.of(needs.value());
        String home = shuffled.stream().filter(domain -> runs(domain, every) && runs(domain, List.of(needs.home())))
                .filter(domain -> !needs.privateSpaces() || PRIVATE_SPACES.contains(domain))
                .filter(domain -> !needs.openRegistration() || domain.equals(COFFEE))
                .findFirst().orElseThrow(() -> new IllegalStateException("No test server has what " + testId + " needs"));
        List<String> matching = new ArrayList<>(shuffled.stream().filter(domain -> !domain.equals(home) && runs(domain, every)).toList());
        matching.addFirst(home);
        List<String> all = new ArrayList<>(matching);
        shuffled.stream().filter(domain -> !matching.contains(domain)).forEach(all::add);
        return new Pick(List.copyOf(matching), List.copyOf(all));
    }

    public static boolean runs(String domain, Collection<FunctionSet> sets)
    {
        return FUNCTION_SETS.get(domain).containsAll(sets);
    }

    public static Set<FunctionSet> functionSets(String domain)
    {
        return FUNCTION_SETS.get(domain);
    }

    public static synchronized String invitationCode(String domain)
    {
        if(domain.equals(COFFEE))
        {
            return null;
        }

        String code = INVITATION_CODES.get(domain);
        if(code == null)
        {
            try(SocialboxClient administrator = administrator(domain))
            {
                code = administrator.invitations().create(0L, null).code();
            }

            INVITATION_CODES.put(domain, code);
        }

        return code;
    }

    public static synchronized SocialboxClient administrator(String domain)
    {
        for(int attempt = 1; ; attempt++)
        {
            try
            {
                return signInAdministrator(domain);
            }
            catch(SocialboxException e)
            {
                if(attempt >= 5)
                {
                    throw e;
                }

                Long retryAfter = e.getRetryAfter();
                LockSupport.parkNanos(retryAfter != null ? TimeUnit.SECONDS.toNanos(retryAfter) : TimeUnit.MILLISECONDS.toNanos(500));
            }
        }
    }

    private static SocialboxClient signInAdministrator(String domain)
    {
        SocialboxClient client = connectAdministrator(domain);
        if(!client.management().isAvailable())
        {
            client.settings().setPassword(ADMINISTRATOR_PASSWORD);
            client.close();
            client = connectAdministrator(domain);
        }

        return client;
    }

    private static SocialboxClient connectAdministrator(String domain)
    {
        PeerAddress address = new PeerAddress(ADMINISTRATOR, domain);
        IdentityFile identity = new IdentityFile(address, Cryptography.signingKeyPairFromSeed(seed(domain, "account")), 1_700_000_000_000L);
        SessionIdentity session = new SessionIdentity(address, Cryptography.signingKeyPairFromSeed(seed(domain, "session")),
                Cryptography.keyExchangeKeyPairFromSeed(seed(domain, "encryption")));
        return SocialboxClient.builder().identity(identity).session(session).recoveryKey(Cryptography.signingKeyPairFromSeed(seed(domain, "recovery")).publicKey())
                .challengeHandler(SocialboxTestCase.challengeHandler(ADMINISTRATOR_PASSWORD, null)).connect();
    }

    public static SocialboxClient manager(String domain)
    {
        return domain.equals(COFFEE) ? operator(domain) : administrator(domain);
    }

    public static SocialboxClient operator(String domain)
    {
        try
        {
            Matcher key = HOST_KEY.matcher(Files.readString(Path.of("../docker/test", domain.replace(".com", ""), "socialbox.yml")));
            if(!key.find())
            {
                throw new IllegalStateException("The configuration of " + domain + " has no host key");
            }

            return SocialboxClient.builder().host(domain, SigningKeyPair.fromPrivateString(key.group(1))).connect();
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] seed(String domain, String purpose)
    {
        return Cryptography.hash(("socialbox test administrator " + domain + " " + purpose).getBytes(StandardCharsets.UTF_8));
    }

    public static synchronized void installDnsMocks()
    {
        if(installed)
        {
            return;
        }

        ServerResolver.getDefault().loadMocks(Path.of(System.getProperty(MOCKS_PROPERTY, DEFAULT_MOCKS)));
        installed = true;
    }
}
