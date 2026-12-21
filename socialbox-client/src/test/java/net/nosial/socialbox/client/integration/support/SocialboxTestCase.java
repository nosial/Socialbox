package net.nosial.socialbox.client.integration.support;

import net.nosial.socialbox.client.support.ErrorAssert;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.interfaces.ChallengeHandlerInterface;
import net.nosial.socialbox.client.methods.NotificationsMethods;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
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

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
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
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("integration")
public abstract class SocialboxTestCase
{
    /**
     * The display name test users register with.
     */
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
                // Already closed
            }
        }

        this.clients.clear();
    }

    /**
     * Returns a random unused username.
     *
     * @param prefix A readable prefix.
     * @return The username.
     */
    private static String randomUsername(String prefix)
    {
        return uniqueName(prefix + "_");
    }

    /**
     * Returns a name no earlier run used, for an account, board, chat or bot, which share one namespace and outlive a run.
     *
     * @param prefix A readable prefix.
     * @return The prefix and 12 random hex digits.
     */
    protected static String uniqueName(String prefix)
    {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    /**
     * Returns a new address on a domain.
     *
     * @param prefix A readable prefix.
     * @param domain The domain.
     * @return The address.
     */
    protected static PeerAddress randomAddress(String prefix, String domain)
    {
        return new PeerAddress(randomUsername(prefix), domain);
    }

    /**
     * Registers a new user over TCP.
     *
     * @param prefix A readable username prefix.
     * @param domain The home domain.
     * @return The registered user.
     */
    protected TestUser register(String prefix, String domain)
    {
        return this.register(prefix, domain, TransportType.TCP);
    }

    /**
     * Registers a new user that anyone may find, with a public display name, which most tests rely on. Tests of
     * privacy use {@link #registerHidden(String, String)}.
     *
     * @param prefix A readable username prefix.
     * @param domain The home domain.
     * @param transport The transport.
     * @return The registered user.
     */
    protected TestUser register(String prefix, String domain, TransportType transport)
    {
        TestUser user = this.registerHidden(prefix, domain, transport);
        user.client().settings().setDiscoverable(true);
        user.client().settings().updateInformationPrivacy(InformationFieldName.DISPLAY_NAME, PrivacyState.PUBLIC);
        return user;
    }

    /**
     * Registers a new user over TCP with the defaults every account starts with: nobody finds it without a reach pass,
     * and its display name is for its contacts.
     *
     * @param prefix A readable username prefix.
     * @param domain The home domain.
     * @return The registered user.
     */
    protected TestUser registerHidden(String prefix, String domain)
    {
        return this.registerHidden(prefix, domain, TransportType.TCP);
    }

    /**
     * Registers a new user with the defaults every account starts with.
     *
     * @param prefix A readable username prefix.
     * @param domain The home domain.
     * @param transport The transport.
     * @return The registered user.
     */
    protected TestUser registerHidden(String prefix, String domain, TransportType transport)
    {
        IdentityFile identity = IdentityFile.generate(randomAddress(prefix, domain));
        SocialboxClient client = this.track(SocialboxClient.builder()
                .identity(identity)
                .transport(transport)
                .challengeHandler(registrationHandler(domain))
                .connect());
        return new TestUser(identity, client);
    }

    /**
     * Signs in with an identity on a new device without completing challenges.
     *
     * @param identity The identity.
     * @return The connected client.
     */
    protected SocialboxClient signIn(IdentityFile identity)
    {
        return this.track(SocialboxClient.builder().identity(identity).connect());
    }

    /**
     * Connects anonymously.
     *
     * @param domain The server domain.
     * @param transport The transport.
     * @return The connected client.
     */
    protected SocialboxClient anonymous(String domain, TransportType transport)
    {
        return this.track(SocialboxClient.builder().server(domain).transport(transport).connect());
    }

    /**
     * Tracks a client so it is closed after the test.
     *
     * @param client The client.
     * @return The same client.
     */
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

    /**
     * Returns a challenge handler that answers like a cooperative user.
     *
     * @param password The password to answer password challenges with, may be null.
     * @param otpSecret The one-time password secret, may be null.
     * @return The handler.
     */
    protected static ChallengeHandlerInterface challengeHandler(String password, byte[] otpSecret)
    {
        return challengeHandler(password, otpSecret, 0);
    }

    /**
     * Returns a challenge handler answering one-time password challenges with the code of a later time step. Codes
     * are single-use, so a second sign-in within one step needs the next step's code (servers accept one step of
     * drift).
     *
     * @param password The password, may be null.
     * @param otpSecret The one-time password secret, may be null.
     * @param stepOffset How many time steps ahead the code is.
     * @return The handler.
     */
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

    /**
     * Asserts that a call fails with a standard error.
     *
     * @param expected The expected error.
     * @param executable The call.
     */
    protected static void assertError(StandardError expected, Executable executable)
    {
        SocialboxException exception = assertThrows(SocialboxException.class, executable);
        assertEquals(expected, exception.getError(), exception.getMessage());
    }

    /**
     * Asserts that a local check refuses something, for the given reason.
     *
     * @param reason The expected reason.
     * @param executable The call.
     */
    protected static void assertVerification(VerificationException.Reason reason, Executable executable)
    {
        ErrorAssert.assertVerification(reason, executable);
    }

    /**
     * Asserts that something fails to decrypt or decode locally.
     *
     * @param executable The call.
     */
    protected static void assertCryptography(Executable executable)
    {
        ErrorAssert.assertCryptography(executable);
    }

    /**
     * Runs tasks at the same moment on virtual threads, so their requests overlap on the servers, and waits for all of
     * them. Tasks may share a client, which pipelines concurrent calls over its one session. The first failure fails the
     * test as itself, so a failed assertion in a task reads the same as one in the test.
     *
     * @param tasks How many tasks.
     * @param task The task, given its index from 0.
     * @param <T> The result type.
     * @return The results, in index order.
     * @throws AssertionError If the tasks do not all finish within a minute.
     */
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

    /**
     * Waits until a value fulfils a condition, for effects that reach another server through the outbound queue.
     *
     * @param supplier Produces the value; errors count as not fulfilled yet.
     * @param condition The condition.
     * @param <T> The value type.
     * @return The first value that fulfils the condition.
     * @throws AssertionError If the condition is not fulfilled within ten seconds.
     */
    protected static <T> T eventually(Supplier<T> supplier, Predicate<T> condition)
    {
        return eventually(supplier, condition, 10_000L);
    }

    /**
     * Waits until a value fulfils a condition, for at most a given time.
     *
     * @param supplier Produces the value; errors count as not fulfilled yet.
     * @param condition The condition.
     * @param timeoutMillis How long to wait.
     * @param <T> The value type.
     * @return The first value that fulfils the condition.
     */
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

    /**
     * Returns the notification thread of a post.
     *
     * @param board The board.
     * @param post The post.
     * @return The thread.
     */
    protected static UUID threadOf(BoardAddress board, BoardItemView post)
    {
        return NotificationsMethods.threadUuid(board.domain(), board.thread(post.item().itemUuid()));
    }

    /**
     * Waits for a notification of a thread.
     *
     * @param user The user.
     * @param thread The thread.
     * @return The first notification of the thread.
     */
    protected NotificationEntry awaitNotification(TestUser user, UUID thread)
    {
        return eventually(() ->
        {
            user.client().notifications().sync();
            return this.notifications(user, thread);
        }, notifications -> !notifications.isEmpty()).getFirst();
    }

    /**
     * Returns the notifications of a thread in the local view.
     *
     * @param user The user.
     * @param thread The thread.
     * @return The notifications.
     */
    protected List<NotificationEntry> notifications(TestUser user, UUID thread)
    {
        return user.client().notifications().listEntries().stream().filter(entry -> entry.content() != null && thread.equals(entry.threadUuid()))
                .toList();
    }

    /**
     * Returns the addresses a notification names as participants.
     *
     * @param entry The notification.
     * @return The addresses.
     */
    protected static List<String> names(NotificationEntry entry)
    {
        return entry.participants().stream().map(Alias::address).toList();
    }

    /**
     * Waits for a notification of a category.
     *
     * @param user The user.
     * @param category The category.
     * @return The first notification of the category.
     */
    protected NotificationEntry awaitNotification(TestUser user, String category)
    {
        return eventually(() ->
        {
            user.client().notifications().sync();
            return user.client().notifications().listEntries();
        }, entries -> entries.stream().anyMatch(entry -> entry.content() != null && category.equals(entry.content().category())), 20_000).stream()
                .filter(entry -> entry.content() != null && category.equals(entry.content().category())).findFirst().orElseThrow();
    }

    /**
     * Returns a UUID v7 of a time some minutes ago.
     *
     * @param minutes How many minutes ago.
     * @return The UUID.
     */
    protected static UUID minutesAgo(int minutes)
    {
        UUID now = Uuids.generate();
        long time = System.currentTimeMillis() - minutes * 60_000L;
        long msb = (time << 16) | (now.getMostSignificantBits() & 0xFFFFL);
        return new UUID(msb, now.getLeastSignificantBits());
    }

    /**
     * Waits until a time has passed, with a margin for clocks.
     *
     * @param time The time, in milliseconds.
     * @throws InterruptedException If interrupted.
     */
    protected static void waitUntil(long time) throws InterruptedException
    {
        long wait = time - System.currentTimeMillis() + 250;
        if(wait > 0)
        {
            Thread.sleep(wait);
        }
    }
}
