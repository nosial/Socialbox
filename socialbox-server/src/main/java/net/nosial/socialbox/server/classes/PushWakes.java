package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.updates.UpdateSelection;
import net.nosial.socialbox.server.classes.rpc.SessionRpc;
import net.nosial.socialbox.server.objects.SessionRow;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class PushWakes
{
    private static final Logger log = LoggerFactory.getLogger(PushWakes.class);

    public static final int MAX_ENDPOINT = 512;
    private static final long LOST_DELAY = 10_000L;
    private static final long RING_CHECK_DELAY = 3_000L;
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private static final ScheduledExecutorService LATER = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("socialbox-push").daemon(true).factory());

    private static final Cache<UUID, List<Target>> TARGETS = Caffeine.newBuilder()
            .maximumSize(200_000)
            .expireAfterWrite(Duration.ofMinutes(10))
            .build();
    private static final Cache<UUID, Long> LAST_WAKE = Caffeine.newBuilder()
            .maximumSize(200_000)
            .expireAfterWrite(Duration.ofHours(1))
            .build();
    private static final Set<UUID> PENDING = ConcurrentHashMap.newKeySet();
    private static final Cache<UUID, Boolean> RING_WAKES = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(Duration.ofSeconds(5)).build();

    /**
     * A session to wake.
     *
     * @param session The session.
     * @param endpoint Where to wake it.
     * @param streams The streams it selected, empty for the defaults.
     */
    private record Target(UUID session, String endpoint, byte[] sealed, List<String> streams)
    {
    }

    /**
     * Checks an endpoint a session registers: an HTTPS URL of at most {@link #MAX_ENDPOINT} characters whose host is
     * public.
     *
     * @param endpoint The endpoint.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if malformed, FORBIDDEN if the host is internal.
     */
    public static void requireEndpoint(String endpoint)
    {
        URI uri;
        try
        {
            uri = endpoint == null || endpoint.length() > MAX_ENDPOINT ? null : URI.create(endpoint);
        }
        catch(IllegalArgumentException e)
        {
            uri = null;
        }

        if(uri == null || !"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A push endpoint is an https URL of at most " + MAX_ENDPOINT + " characters");
        }

        OutboundGuard.requirePublic(uri.getHost());
    }

    /**
     * Forgets the endpoints known for an account, after one of its sessions changed or closed.
     *
     * @param accountUuid The account, null to forget every account's.
     */
    public static void forget(UUID accountUuid)
    {
        if(accountUuid == null)
        {
            TARGETS.invalidateAll();
        }
        else
        {
            TARGETS.invalidate(accountUuid);
        }
    }

    /**
     * Wakes the account's sleeping sessions that follow a stream that changed.
     *
     * @param accountUuid The account.
     * @param stream The stream.
     */
    public static void changed(UUID accountUuid, String stream)
    {
        if(accountUuid == null || !Configuration.getBoolean("push.enabled"))
        {
            return;
        }

        List<Target> targets = TARGETS.get(accountUuid, PushWakes::load);
        for(Target target : targets)
        {
            if(follows(target.streams(), stream) && !isAwake(target.session()))
            {
                schedule(target);
            }
        }
    }

    /**
     * Returns whether a session hears its changes without a wake. Its listener outlives its connection, so that alone
     * does not tell.
     *
     * @param session The session.
     * @return True if it listens and its client can be reached.
     */
    private static boolean isAwake(UUID session)
    {
        return UpdateHub.isListening(session) && SessionRpc.isReachable(session);
    }

    /**
     * Wakes a session whose last connection closed while pushes on it were unanswered, unless it is back after a
     * moment.
     *
     * @param session The session.
     */
    public static void lost(SessionRow session)
    {
        UUID accountUuid = session.getAccountUuid();
        if(accountUuid == null || !Configuration.getBoolean("push.enabled"))
        {
            return;
        }

        LATER.schedule(() -> Thread.ofVirtual().name("socialbox-push-lost").start(() ->
        {
            if(!isAwake(session.getUuid()))
            {
                TARGETS.get(accountUuid, PushWakes::load).stream().filter(target -> target.session().equals(session.getUuid()))
                        .forEach(PushWakes::schedule);
            }
        }), LOST_DELAY, TimeUnit.MILLISECONDS);
    }

    /**
     * Wakes the account's sleeping sessions that follow the {@code p2p} stream at once, for a ring. A
     * call rings only briefly, so this skips {@code push.min_interval}, and sends {@code Urgency: high}. A session is
     * woken for rings at most once every few seconds, so a caller cannot use rings to flood its push service. A session
     * that looks connected is woken too if it stays silent, because its connection may have died unnoticed.
     *
     * @param accountUuid The account.
     */
    public static void ring(UUID accountUuid)
    {
        if(accountUuid == null || !Configuration.getBoolean("push.enabled"))
        {
            return;
        }

        for(Target target : TARGETS.get(accountUuid, PushWakes::load))
        {
            if(!follows(target.streams(), UpdateStreams.P2P))
            {
                continue;
            }

            if(!isAwake(target.session()))
            {
                wakeForRing(target);
                continue;
            }

            long rung = System.currentTimeMillis();
            LATER.schedule(() ->
            {
                if(!isAwake(target.session()) || SessionRpc.isSilent(target.session(), rung))
                {
                    wakeForRing(target);
                }
            }, RING_CHECK_DELAY, TimeUnit.MILLISECONDS);
        }
    }

    private static void wakeForRing(Target target)
    {
        if(RING_WAKES.asMap().putIfAbsent(target.session(), Boolean.TRUE) == null)
        {
            Thread.ofVirtual().name("socialbox-push-ring").start(() -> send(target, "high"));
        }
    }

    /**
     * Returns whether a wake follows a stream: the session's selected streams, or by default every own stream but
     * {@code sync}, whose changes come from the account's own devices and wait for the next poll.
     *
     * @param selected The streams the session selected, empty for the defaults.
     * @param stream The stream that changed.
     * @return True if the session is woken for it.
     */
    static boolean follows(List<String> selected, String stream)
    {
        return selected.isEmpty() ? UpdateStreams.isOwn(stream) && !UpdateStreams.SYNC.equals(stream) : selected.contains(stream);
    }

    /**
     * Returns how long a wake waits so a session is woken at most once per interval.
     *
     * @param last When the session was last woken (ms), null if never.
     * @param now The time (ms).
     * @param interval The interval (ms).
     * @return 0 to wake now, otherwise the milliseconds to wait.
     */
    static long delay(Long last, long now, long interval)
    {
        return last == null || now - last >= interval ? 0 : last + interval - now;
    }

    /**
     * Returns the configured minimum interval between push wakes, constrained to the supported range.
     *
     * @return The push minimum interval in milliseconds, between 5 seconds and 1 hour.
     */
    private static long interval()
    {
        return Math.clamp(Configuration.getLong("push.min_interval"), 5_000L, 3_600_000L);
    }

    /**
     * Schedules a normal push wake for a session, collapsing duplicate wakes already pending for the same session and delaying
     * the wake when needed to respect the configured minimum interval.
     *
     * @param target The session target to wake.
     */
    private static void schedule(Target target)
    {
        if(!PENDING.add(target.session()))
        {
            return;
        }

        long wait = delay(LAST_WAKE.getIfPresent(target.session()), System.currentTimeMillis(), interval());
        Runnable send = () -> Thread.ofVirtual().name("socialbox-push-wake").start(() -> send(target));
        if(wait == 0)
        {
            send.run();
        }
        else
        {
            LATER.schedule(send, wait, TimeUnit.MILLISECONDS);
        }
    }

    /**
     * Sends a normal push wake for a target immediately, clearing any pending wake for the same session and recording the
     * current wake time before dispatch.
     *
     * @param target The session target to wake.
     */
    private static void send(Target target)
    {
        PENDING.remove(target.session());
        LAST_WAKE.put(target.session(), System.currentTimeMillis());
        send(target, "normal");
    }

    /**
     * Sends a push wake for a target immediately with the specified urgency. The endpoint host is checked before sending,
     * dispatch is rate-limited per host, and subscriptions reported gone by the push service are removed.
     *
     * @param target The session target to wake.
     * @param urgency The value to send in the {@code Urgency} request header.
     */
    private static void send(Target target, String urgency)
    {
        try
        {
            URI uri = URI.create(target.endpoint());
            // Checked again at each wake, since a name may resolve elsewhere by now
            OutboundGuard.requirePublic(uri.getHost());
            RateLimiter.acquire("push/" + uri.getHost(), RateLimiter.scaled(6_000), 60);
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).header("TTL", "86400").header("Urgency", urgency)
                    .POST(HttpRequest.BodyPublishers.noBody()).build();
            int status = CLIENT.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if(status == 404 || status == 410)
            {
                // The push service says the subscription is gone (RFC 8030)
                DatabaseConnection.update("UPDATE sessions SET push=NULL WHERE uuid=? AND push=?", target.session().toString(), target.sealed());
                LAST_WAKE.invalidate(target.session());
                TARGETS.invalidateAll();
            }
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
        catch(Exception e)
        {
            log.debug("Could not wake session {}: {}", target.session(), e.getMessage());
        }
    }

    /**
     * Loads the push wake targets registered for an account.
     *
     * @param accountUuid The account.
     * @return The sessions with a stored push endpoint and their selected streams, empty for the default stream selection.
     */
    private static List<Target> load(UUID accountUuid)
    {
        return DatabaseConnection.query("SELECT uuid, push, updates FROM sessions WHERE account_uuid=? AND push IS NOT NULL", resultSet ->
        {
            byte[] updates = resultSet.getBytes("updates");
            List<String> streams = List.of();
            if(updates != null)
            {
                try
                {
                    streams = Codec.decode(Encoding.MSGPACK, updates, UpdateSelection.class).streams();
                }
                catch(RuntimeException ignored)
                {
                    // An unreadable selection is the default one, as for the session itself
                }
            }

            UUID session = UUID.fromString(resultSet.getString("uuid"));
            byte[] sealed = resultSet.getBytes("push");
            return new Target(session, openEndpoint(session, sealed), sealed, streams == null ? List.of() : streams);
        }, accountUuid.toString());
    }

    /**
     * Seals a push endpoint for storage under the server's internal key, bound to its session.
     *
     * @param session The session.
     * @param endpoint The endpoint.
     * @return The sealed endpoint.
     */
    public static byte[] sealEndpoint(UUID session, String endpoint)
    {
        return Cryptography.seal(ServerIdentity.getInternalKey(), endpoint.getBytes(StandardCharsets.UTF_8), endpointAad(session));
    }

    /**
     * Opens a sealed push endpoint using the server's internal key and the additional authenticated data bound to the session.
     *
     * @param session The session the sealed endpoint is bound to.
     * @param sealed The sealed endpoint bytes.
     * @return The unsealed endpoint string.
     */
    private static String openEndpoint(UUID session, byte[] sealed)
    {
        return new String(Cryptography.unseal(ServerIdentity.getInternalKey(), sealed, endpointAad(session)), StandardCharsets.UTF_8);
    }

    /**
     * Builds the additional authenticated data used to bind a sealed push endpoint to its session.
     *
     * @param session The session the endpoint is bound to.
     * @return The encoded additional authenticated data for the push endpoint.
     */
    private static byte[] endpointAad(UUID session)
    {
        return LpWriter.label(DomainLabel.PUSH_ENDPOINT).uuid(session).toByteArray();
    }
}
