package net.nosial.socialbox.server.integration.support;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.interfaces.ChallengeHandlerInterface;
import net.nosial.socialbox.client.interfaces.TransportInterface;
import net.nosial.socialbox.client.methods.NotificationsMethods;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.RecoveryCode;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.extension.TestWatcher;
import org.junit.jupiter.api.function.Executable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
public abstract class SocialboxTestCase
{
    protected static final String DISPLAY_NAME = "Test User";

    static
    {
        TestServers.installDnsMocks();
    }

    private final List<SocialboxClient> clients = new ArrayList<>();
    protected List<String> servers;
    protected String home;
    protected String remote;
    protected String third;
    protected String fourth;

    @RegisterExtension
    protected final TestWatcher serversOnFailure = new TestWatcher()
    {
        @Override
        public void testFailed(ExtensionContext context, Throwable cause)
        {
            System.err.printf("%s failed on servers %s, rerun with -D%s=%d%n", context.getDisplayName(), SocialboxTestCase.this.servers,
                    TestServers.SEED_PROPERTY, TestServers.SEED);
        }
    };

    @BeforeEach
    public void pickServers(TestInfo info)
    {
        Class<?> type = info.getTestClass().orElseThrow();
        Method method = info.getTestMethod().orElseThrow();
        Servers needs = method.isAnnotationPresent(Servers.class) ? method.getAnnotation(Servers.class) : type.getAnnotation(Servers.class);
        TestServers.Pick pick = TestServers.pick(type.getName() + "#" + method.getName(), needs);
        this.servers = pick.matching();
        this.home = pick.all().get(0);
        this.remote = pick.all().get(1);
        this.third = pick.all().get(2);
        this.fourth = pick.all().get(3);
    }

    protected List<TestUser> registerAcross(String prefix, int count)
    {
        return parallel(count, index -> this.register(prefix, this.servers.get(index % this.servers.size())));
    }

    protected List<TestUser> registerHiddenAcross(String prefix, int count)
    {
        return parallel(count, index -> this.registerHidden(prefix, this.servers.get(index % this.servers.size())));
    }

    @AfterEach
    public void closeClients()
    {
        for(SocialboxClient client : this.clients)
        {
            try
            {
                client.close();
            }
            catch(RuntimeException ignored)
            {
            }
        }

        this.clients.clear();
    }

    private static String randomUsername(String prefix)
    {
        return uniqueName(prefix + "_");
    }

    protected static String uniqueName(String prefix)
    {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    protected static PeerAddress randomAddress(String prefix, String domain)
    {
        return new PeerAddress(randomUsername(prefix), domain);
    }

    protected TestUser register(String prefix, String domain)
    {
        return this.register(prefix, domain, TransportType.TCP);
    }

    protected TestUser register(String prefix, String domain, TransportType transport)
    {
        TestUser user = this.registerHidden(prefix, domain, transport);
        user.client().settings().setDiscoverable(true);
        user.client().settings().updateInformationPrivacy(InformationFieldName.DISPLAY_NAME, PrivacyState.PUBLIC);
        return user;
    }

    protected TestUser registerHidden(String prefix, String domain)
    {
        return this.registerHidden(prefix, domain, TransportType.TCP);
    }

    protected TestUser registerHidden(String prefix, String domain, TransportType transport)
    {
        IdentityFile identity = IdentityFile.generate(randomAddress(prefix, domain));
        RecoveryCode code = RecoveryCode.generate();
        SocialboxClient client = this.track(SocialboxClient.builder()
                .identity(identity)
                .recoveryKey(code.publicKey())
                .transport(transport)
                .challengeHandler(registrationHandler(domain))
                .connect());
        return new TestUser(identity, client, code.format());
    }

    protected SocialboxClient signIn(IdentityFile identity)
    {
        return this.track(SocialboxClient.builder().identity(identity).recoveryKey(RecoveryCode.generate().publicKey()).connect());
    }

    protected SocialboxClient anonymous(String domain, TransportType transport)
    {
        return this.track(SocialboxClient.builder().server(domain).transport(transport).connect());
    }

    protected synchronized SocialboxClient track(SocialboxClient client)
    {
        this.clients.add(client);
        return client;
    }

    protected static ChallengeHandlerInterface registrationHandler(String domain)
    {
        ChallengeHandlerInterface handler = challengeHandler(null, null);
        return challenge -> challenge.flag() == SessionFlag.VER_INVITATION ? TestServers.invitationCode(domain) : handler.answer(challenge);
    }

    protected static ChallengeHandlerInterface challengeHandler(String password, byte[] otpSecret)
    {
        return challengeHandler(password, otpSecret, 0);
    }

    protected static ChallengeHandlerInterface challengeHandler(String password, byte[] otpSecret, int stepOffset)
    {
        return (Challenge challenge) -> switch(challenge.input().type())
        {
            case NONE -> "";
            case PASSWORD -> password;
            case OTP -> otpSecret == null ? null : Totp.generate(otpSecret, System.currentTimeMillis() / 1000L + (long) stepOffset * Totp.PERIOD);
            case TEXT -> challenge.parameters() != null && InformationFieldName.DISPLAY_NAME.getName().equals(challenge.parameters().get("field")) ?
                    DISPLAY_NAME : null;
        };
    }

    protected static byte[] otpSecret(String uri)
    {
        for(String parameter : URI.create(uri).getRawQuery().split("&"))
        {
            String[] pair = parameter.split("=", 2);
            if(pair[0].equals("secret"))
            {
                return Totp.base32Decode(URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
            }
        }

        throw new IllegalArgumentException("The URI has no secret");
    }

    protected static void assertError(StandardError expected, Executable executable)
    {
        SocialboxException exception = assertThrows(SocialboxException.class, executable);
        assertEquals(expected, exception.getError(), exception.getMessage());
    }

    protected static void assertLimited(StandardError expected, Executable executable)
    {
        SocialboxException exception = assertThrows(SocialboxException.class, executable);
        assertTrue(exception.getError() == expected || exception.getError() == StandardError.SERVER_UNAVAILABLE, exception.getMessage());
    }

    protected static void assertCleanAnswer(String what, Executable call)
    {
        try
        {
            call.execute();
        }
        catch(SocialboxException e)
        {
            assertFalse(Set.of(StandardError.INTERNAL_SERVER_ERROR, StandardError.SERVER_ERROR, StandardError.UNKNOWN).contains(e.getError()),
                    what + " failed inside the server: " + e.getMessage());
        }
        catch(AssertionError e)
        {
            throw e;
        }
        catch(Throwable e)
        {
            throw new AssertionError(what + " failed outside the protocol", e);
        }
    }

    protected static void assertNoAccountRefusal(Executable call)
    {
        SocialboxException exception = assertThrows(SocialboxException.class, call);
        assertTrue(exception.getError() == StandardError.METHOD_NOT_ALLOWED || exception.getError() == StandardError.AUTHENTICATION_REQUIRED,
                exception.getMessage());
    }

    protected static void assertRefused(StandardError reason, Executable executable)
    {
        TransportException exception = assertThrows(TransportException.class, executable);
        assertEquals(StandardError.HANDSHAKE_REFUSED, exception.getError(), exception.getMessage());
        assertEquals(reason, exception.getReason(), exception.getMessage());
    }

    protected static <T> List<T> parallel(int tasks, IntFunction<T> task)
    {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>(tasks);
        try(ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor())
        {
            for(int i = 0; i < tasks; i++)
            {
                int index = i;
                futures.add(executor.submit(() ->
                {
                    start.await();
                    return task.apply(index);
                }));
            }

            start.countDown();
            List<T> results = new ArrayList<>(tasks);
            long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(1);
            for(Future<T> future : futures)
            {
                try
                {
                    results.add(future.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS));
                }
                catch(ExecutionException e)
                {
                    futures.forEach(other -> other.cancel(true));
                    if(e.getCause() instanceof RuntimeException runtime)
                    {
                        throw runtime;
                    }

                    if(e.getCause() instanceof Error error)
                    {
                        throw error;
                    }

                    throw new AssertionError(e.getCause());
                }
                catch(TimeoutException e)
                {
                    futures.forEach(other -> other.cancel(true));
                    throw new AssertionError("Parallel tasks did not finish within a minute", e);
                }
                catch(InterruptedException e)
                {
                    futures.forEach(other -> other.cancel(true));
                    Thread.currentThread().interrupt();
                    throw new AssertionError("Interrupted while waiting for parallel tasks", e);
                }
            }

            return results;
        }
    }

    protected static <T> T eventually(Supplier<T> supplier, Predicate<T> condition)
    {
        return eventually(supplier, condition, 10_000L);
    }

    protected static <T> T eventually(Supplier<T> supplier, Predicate<T> condition, long timeoutMillis)
    {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        RuntimeException last = null;
        while(System.currentTimeMillis() < deadline)
        {
            try
            {
                T value = supplier.get();
                if(condition.test(value))
                {
                    return value;
                }
            }
            catch(RuntimeException e)
            {
                last = e;
            }

            try
            {
                Thread.sleep(200);
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
                break;
            }
        }

        throw new AssertionError("The condition was not fulfilled in time", last);
    }

    protected static UUID threadOf(BoardAddress board, BoardItemView post)
    {
        return NotificationsMethods.threadUuid(board.domain(), board.thread(post.item().itemUuid()));
    }

    protected NotificationEntry awaitNotification(TestUser user, UUID thread)
    {
        return eventually(() ->
        {
            user.client().notifications().sync();
            return this.notifications(user, thread);
        }, notifications -> !notifications.isEmpty()).getFirst();
    }

    protected List<NotificationEntry> notifications(TestUser user, UUID thread)
    {
        return user.client().notifications().listEntries().stream().filter(entry -> entry.content() != null && thread.equals(entry.threadUuid()))
                .toList();
    }

    protected static List<String> names(NotificationEntry entry)
    {
        return entry.participants().stream().map(Alias::address).toList();
    }

    protected NotificationEntry awaitNotification(TestUser user, String category)
    {
        return eventually(() ->
        {
            user.client().notifications().sync();
            return user.client().notifications().listEntries();
        }, entries -> entries.stream().anyMatch(entry -> entry.content() != null && category.equals(entry.content().category())), 20_000).stream()
                .filter(entry -> entry.content() != null && category.equals(entry.content().category())).findFirst().orElseThrow();
    }

    protected NotificationEntry awaitAlert(TestUser user, String category)
    {
        return eventually(() ->
        {
            user.client().notifications().syncAlerts();
            return user.client().notifications().listAlerts();
        }, alerts -> alerts.stream().anyMatch(alert -> category.equals(alert.content().category())), 20_000).stream()
                .filter(alert -> category.equals(alert.content().category())).findFirst().orElseThrow();
    }

    protected static UUID minutesAgo(int minutes)
    {
        UUID now = Uuids.generate();
        long time = System.currentTimeMillis() - minutes * 60_000L;
        long msb = (time << 16) | (now.getMostSignificantBits() & 0xFFFFL);
        return new UUID(msb, now.getLeastSignificantBits());
    }

    protected static void waitUntil(long time) throws InterruptedException
    {
        long wait = time - System.currentTimeMillis() + 250;
        if(wait > 0)
        {
            Thread.sleep(wait);
        }
    }

    protected static void dropConnection(SocialboxClient client) throws ReflectiveOperationException
    {
        Field field = SocialboxClient.class.getDeclaredField("transport");
        field.setAccessible(true);
        TransportInterface transport = (TransportInterface) field.get(client);
        if(transport != null)
        {
            transport.close();
        }
    }
}
