/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.server.classes;

import java.util.List;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.RemovalCause;
import net.nosial.socialbox.classes.AccountVerifier;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.client.classes.resolvers.ValidatingDnsResolver;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountPins;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.protocol.Visit;
import net.nosial.socialbox.objects.server.DnsRecord;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.server.classes.configuration.FederationConfiguration;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.AccountPinManager;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.HostKeyManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.SessionKeyManager;
import net.nosial.socialbox.server.objects.AccountRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;

import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.IntPredicate;

public final class Federation
{
    private static final String SERVER_CLIENT_NAME = "Socialbox Server";
    /** The domains refused because none of their known keys vouches for the new ones, for the operator to look at. */
    private static final Cache<String, Boolean> CHANGED = Caffeine.newBuilder().maximumSize(1_000).expireAfterWrite(Duration.ofDays(1)).build();

    private static final Logger log = LoggerFactory.getLogger(Federation.class);

    private static final Cache<String, Host> HOSTS = Caffeine.newBuilder()
            .maximumSize(Configuration.getFederationConfiguration().maxClients())
            .expireAfterAccess(Duration.ofMillis(Configuration.getFederationConfiguration().clientIdleTimeout()))
            .removalListener((String domain, Host peer, RemovalCause cause) ->
            {
                if(peer != null && cause != RemovalCause.REPLACED)
                {
                    peer.close();
                }
            })
            .build();

    private static final Cache<String, Standing> STANDINGS = Caffeine.newBuilder()
            .maximumSize(Math.max(10_000, Configuration.getCacheConfiguration().maxSize()))
            .expireAfterWrite(Duration.ofMillis(Math.max(1, Configuration.getFederationConfiguration().standingCache())))
            .build();
    private static final ConcurrentHashMap<String, CompletableFuture<Standing>> FETCHING =
            new ConcurrentHashMap<>();

    private static final Cache<PeerAddress, AccountState> REMOTE_STATES = Caffeine.newBuilder()
            .maximumSize(100_000)
            .expireAfterAccess(Duration.ofHours(24))
            .build();

    private static volatile ServerResolver resolver;

    /**
     * Returns the domains refused lately because their server started over or was taken over (core section 4.4).
     *
     * @return The domains.
     */
    public static List<String> changedDomains()
    {
        return CHANGED.asMap().keySet().stream().sorted().toList();
    }

    /**
     * Accepts new host keys of a domain in place of the known ones.
     *
     * @param domain The domain.
     * @param keys Every key it publishes.
     * @throws VerificationException If it publishes others.
     */
    public static void acceptHostKeys(String domain, List<HostKeyFingerprint> keys)
    {
        getResolver().acceptHostKeys(domain, keys);
        CHANGED.invalidate(domain);
    }

    /**
     * Returns the resolver used to find other servers.
     *
     * @return The resolver.
     */
    public static ServerResolver getResolver()
    {
        if(resolver == null)
        {
            synchronized(Federation.class)
            {
                if(resolver == null)
                {
                    ServerResolver created = new ServerResolver(new ValidatingDnsResolver(Configuration.getDnsConfiguration().server()));
                    created.setHostKeyStore(new HostKeyManager());
                    Configuration.getDnsConfiguration().mocks().forEach(created::addMock);
                    resolver = created;
                }
            }
        }

        return resolver;
    }

    /**
     * Acts on another server as {@code host@domain}, through this server's peer channel with it. The server is an
     * ordinary user of {@code socialbox-client} here, and the channel behaves as follows.
     * <ul>
     *     <li>Calls spread over a few host sessions ({@code federation.connections_per_peer}), at most
     *     {@code federation.max_calls_per_peer} at once.</li>
     *     <li>A lost session or connection is replaced and the action runs again once; losing that one too fails
     *     with {@code SERVER_UNAVAILABLE}, never with the lost session's error. A call that times out fails
     *     alone, and the connection it ran on keeps serving the other calls.</li>
     *     <li>A peer that keeps failing opens a circuit breaker. Calls then fail at once with
     *     {@code SERVER_UNAVAILABLE} and a {@code retry_after} that grows up to a minute, until one probe call gets
     *     through. A peer that answers, even with an error of its own, is reachable.</li>
     * </ul>
     *
     * @param domain The other server's domain.
     * @param action What to do with the host session's client, using its typed methods.
     * @param <T> The result type.
     * @return The action's result.
     * @throws SocialboxException The other server's error, or RESOLUTION_FAILED / SERVER_UNAVAILABLE if it cannot be
     *                            reached (both retryable, see {@link StandardError#retry()}).
     */
    public static <T> T withExternal(String domain, Function<SocialboxClient, T> action)
    {
        if(ServerIdentity.getDomain().equals(domain))
        {
            throw new SocialboxException(StandardError.BAD_REQUEST, "Refusing to call this server through federation");
        }

        Host peer = HOSTS.get(domain, Host::new);
        boolean probe = peer.admit();
        try
        {
            return call(peer, domain, action);
        }
        finally
        {
            if(probe)
            {
                peer.endProbe();
            }
        }
    }

    private static <T> T call(Host peer, String domain, Function<SocialboxClient, T> action)
    {
        RateLimiter.acquire("outbound/" + domain, Configuration.getFederationConfiguration().outboundPerMinute(), 60);
        try
        {
            if(!peer.calls.tryAcquire(Configuration.getFederationConfiguration().callWait(), TimeUnit.MILLISECONDS))
            {
                throw new SocialboxException(StandardError.SERVER_UNAVAILABLE, String.format("Too many calls to %s are in flight", domain),
                        Map.of(SocialboxException.RETRY_AFTER, 1L));
            }
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new SocialboxException(StandardError.SERVER_UNAVAILABLE, "Interrupted", Map.of(SocialboxException.RETRY_AFTER, 1L));
        }

        try
        {
            // The second attempt keeps the slot, so it runs on a new session. The peer may have ended every one this server
            // holds, and another slot's would be as dead
            int slot = peer.slot();
            for(int attempt = 1; ; attempt++)
            {
                SocialboxClient client;
                try
                {
                    client = peer.client(slot);
                }
                catch(SocialboxException e)
                {
                    peer.failed(e.getMessage());
                    throw e;
                }

                try
                {
                    T result = action.apply(client);
                    peer.succeeded();
                    return result;
                }
                catch(SocialboxException e)
                {
                    boolean lost = !client.isConnected() || e.is(StandardError.SESSION_NOT_FOUND) || e.is(StandardError.SESSION_EXPIRED);
                    if(lost)
                    {
                        peer.drop(slot, client);
                        if(attempt < 2)
                        {
                            continue;
                        }
                    }

                    if(lost)
                    {
                        peer.failed(e.getMessage());
                        throw new SocialboxException(StandardError.SERVER_UNAVAILABLE, String.format("Lost the connection to %s: %s", domain, e.getMessage()),
                                Map.of(SocialboxException.RETRY_AFTER, 1L), e);
                    }

                    if(e.isTransport() && unreachable(e))
                    {
                        peer.failed(e.getMessage());
                    }
                    else
                    {
                        peer.succeeded();
                    }

                    throw e;
                }
            }
        }
        finally
        {
            peer.release();
        }
    }

    /**
     * Returns the verified server information of another server, as its host session received it, which holds its
     * capabilities and the limits it publishes.
     *
     * @param domain The other server's domain.
     * @return The server information.
     * @throws SocialboxException With RESOLUTION_FAILED or SERVER_UNAVAILABLE if it cannot be reached.
     */
    public static ServerInfo getServerInfo(String domain)
    {
        return withExternal(domain, client -> client.getServer().information());
    }

    /**
     * Returns whether a failure means the other server cannot be reached (rather than busy, or refusing one request).
     */
    private static boolean unreachable(SocialboxException e)
    {
        return e.is(StandardError.SERVER_UNAVAILABLE) || e.is(StandardError.SERVER_ERROR) || e.is(StandardError.TRANSPORT_DISABLED) ||
                e.is(StandardError.UNSUPPORTED_VERSION) || e.is(StandardError.HANDSHAKE_FAILED) || e.is(StandardError.WRONG_DOMAIN);
    }

    /**
     * Returns the active host keys another domain publishes in DNS.
     *
     * @param domain The domain.
     * @return The DNS record of the domain.
     * @throws SocialboxException With RESOLUTION_FAILED if the domain cannot be resolved.
     */
    public static DnsRecord resolveDomain(String domain)
    {
        try
        {
            return getResolver().resolveRecord(domain);
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            throw new SocialboxException(StandardError.RESOLUTION_FAILED, String.format("Failed to resolve %s: %s", domain, e.getMessage()), e);
        }
    }

    /**
     * Issues a standing statement for one of this server's accounts, with its status and the head of its account log.
     * Asked for a session key, the status is SESSION_EXPIRED once this server no longer serves that session, and the
     * request counts as use of the key if {@code accounts.remote_activity_renews} is on (the session is in use on the
     * server that asks).
     *
     * @param address The account.
     * @param sessionKey The session key the standing is for, may be null.
     * @param visible Whether the asker may learn that the account exists; otherwise the statement is
     *                the one for an address nobody holds.
     * @return The signed statement.
     */
    public static Standing issueStanding(PeerAddress address, TypedKey sessionKey, boolean visible)
    {
        AccountRow peer = visible && ServerIdentity.isLocal(address) && !address.isHost() ? AccountManager.getAccountByUsername(address.username()) : null;
        StandingStatus status = peer == null ? StandingStatus.NOT_FOUND : peer.status().toStandingStatus();
        AccountLogHead head = status == StandingStatus.NOT_FOUND ? new AccountLogHead(-1, new byte[0]) : AccountLogManager.getState(peer).getHead();
        if(peer != null && sessionKey != null && status == StandingStatus.ACTIVE)
        {
            if(SessionKeyManager.isExpired(peer.uuid(), sessionKey))
            {
                status = StandingStatus.SESSION_EXPIRED;
            }
            else if(Configuration.getAccountsConfiguration().remoteActivityRenews())
            {
                SessionKeyManager.touch(peer.uuid(), sessionKey);
            }
        }

        long lifetime = Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_STANDING_LIFETIME);
        return Standing.create(address, sessionKey, status, head, lifetime, ServerIdentity.getHostKeyPair());
    }

    /**
     * Returns whether a host key belongs to a domain, which it does when published in its DNS record and pinned, or
     * when endorsed by a pinned key. A key that is published but not yet pinned (the domain rotated its key) is
     * checked once more after fetching the domain's server information, whose endorsements may vouch for it.
     *
     * @param domain The domain.
     * @param key The host key.
     * @return True if trusted.
     * @throws SocialboxException With RESOLUTION_FAILED if the domain cannot be resolved.
     */
    public static boolean isTrustedHostKey(String domain, TypedKey key)
    {
        DnsRecord record = resolveDomain(domain);
        if(key == null || !ServerResolver.isActiveKey(record, key))
        {
            return false;
        }

        if(getResolver().isTrustedKey(domain, key))
        {
            return true;
        }

        try
        {
            ServerInfo information = withExternal(domain, SocialboxClient::getServerInfo);
            getResolver().verify(domain, record, information);
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            log.warn("{} presented host key {}, which is not pinned or endorsed: {}", domain, key, e.getMessage());
            return false;
        }

        return getResolver().isTrustedKey(domain, key);
    }

    /**
     * Fetches a standing for a session key where a slightly old answer will do, such as showing later whose key it was.
     *
     * @param address The account of another domain.
     * @param visit The visit of the session key.
     * @return The verified statement.
     */
    public static Standing fetchRecentStanding(PeerAddress address, Visit visit)
    {
        AccountPinManager.Pin pin = AccountPinManager.getPin(address);
        return fetchStanding(address, visit, true, proof(pin));
    }

    /**
     * Returns what shows an account's home server that this server knew it already: its account id, which no recovery changes.
     */
    private static AccountLogHead proof(AccountPinManager.Pin pin)
    {
        return pin == null ? null : new AccountLogHead(0, pin.accountId());
    }

    /**
     * Fetches a standing statement. Callers asking about the same account and key at the same time share one fetch;
     * only a caller that tolerates a slightly old answer may reuse a recent one.
     *
     * @param address The account of another domain.
     * @param visit The visit of the session key to ask about, null to ask about the account alone.
     * @param recent Whether a standing fetched within {@code federation.standing_cache} will do. Never for anything
     *               that decides access, because revocations and new sessions must take effect at once.
     * @param known What this server pinned of the account ({@link #proof}), which shows its home server that this server knew it
     *              already, may be null.
     * @return The verified statement.
     */
    private static Standing fetchStanding(PeerAddress address, Visit visit, boolean recent, AccountLogHead known)
    {
        TypedKey sessionKey = visit == null ? null : visit.signer();
        String key = address + "|" + sessionKey;
        Standing cached = recent ? STANDINGS.getIfPresent(key) : null;
        if(cached != null && cached.expires() > System.currentTimeMillis() + 1_000)
        {
            return cached;
        }

        // Single flight without holding a cache lock across the network call
        CompletableFuture<Standing> mine = new CompletableFuture<>();
        CompletableFuture<Standing> running = FETCHING.putIfAbsent(key, mine);
        if(running != null)
        {
            try
            {
                return running.join();
            }
            catch(CompletionException e)
            {
                throw e.getCause() instanceof RuntimeException runtime ? runtime : e;
            }
        }

        try
        {
            Standing standing = withExternal(address.domain(), client -> client.getStanding(address, sessionKey, null, known, visit));
            AccountVerifier.verifyStanding(standing, address, sessionKey, Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_CLOCK_SKEW),
                    trusted -> isTrustedHostKey(address.domain(), trusted));
            STANDINGS.put(key, standing);
            mine.complete(standing);
            return standing;
        }
        catch(Throwable e)
        {
            mine.completeExceptionally(e);
            throw e;
        }
        finally
        {
            FETCHING.remove(key, mine);
        }
    }

    /**
     * Resolves an account of another domain using a fresh standing from its home server and its account log,
     * verified entry by entry, which must reach the head the standing vouches for and extend the head this server
     * pinned before. The verified head is pinned. Every call asks for a fresh standing (concurrent calls share one), so
     * revocations take effect at once; only the entries this server has not verified yet are fetched.
     *
     * @param address The account of another domain.
     * @return The verified account, with its log state and standing.
     * @throws SocialboxException With STANDING_INVALID, ACCOUNT_LOG_INVALID or ACCOUNT_LOG_FORKED if the home server's
     *                            answers do not add up.
     */
    public static RemoteAccount resolveRemoteAccount(PeerAddress address)
    {
        return resolveRemoteAccount(address, null);
    }

    /**
     * Resolves an account of another domain for sealing to it (notifications). A standing up to
     * {@code federation.standing_cache} old will do, so a burst of notifications to one account costs one call. Never
     * use it to decide access.
     *
     * @param address The account of another domain.
     * @return The verified account.
     */
    public static RemoteAccount resolveRemoteAccountForSealing(PeerAddress address)
    {
        return resolveRemoteAccount(address, null, true);
    }

    /**
     * Resolves an account of another domain with a standing asked for one of its sessions. See
     * {@link #resolveRemoteAccount(PeerAddress)}.
     *
     * @param address The account of another domain.
     * @param visit The visit of the session the standing is asked for, may be null.
     * @return The verified account.
     */
    public static RemoteAccount resolveRemoteAccount(PeerAddress address, Visit visit)
    {
        return resolveRemoteAccount(address, visit, false);
    }

    /**
     * Resolves a remote account by fetching its standing, verifying and replaying any unverified account log entries,
     * enforcing federation limits, updating the account pin when appropriate, and returning the resulting remote account
     * state and standing.
     *
     * @param address the peer address of the remote account to resolve
     * @param visit the visit of the session asked about, null for the account alone
     * @param recent whether the standing should be fetched with a preference or requirement for recent information
     * @return the resolved remote account containing the verified account state and fetched standing
     */
    private static RemoteAccount resolveRemoteAccount(PeerAddress address, Visit visit, boolean recent)
    {
        TypedKey sessionKey = visit == null ? null : visit.signer();
        AccountPinManager.Pin pinned = AccountPinManager.getPin(address);
        Standing standing = fetchStanding(address, visit, recent, proof(pinned));
        if(standing.status() == StandingStatus.NOT_FOUND)
        {
            return new RemoteAccount(AccountState.empty(address), standing);
        }

        AccountState state = REMOTE_STATES.getIfPresent(address);
        // A cached log at the vouched seq with another hash is of an account that is gone, which replaying would keep
        if(state == null || state.getSeq() > standing.logSeq() || (state.getSeq() == standing.logSeq() && !Arrays.equals(state.getHash(), standing.logHash())))
        {
            state = AccountState.empty(address);
        }

        FederationConfiguration federation = Configuration.getFederationConfiguration();
        if(standing.logSeq() > federation.maxRemoteLogEntries())
        {
            throw new SocialboxException(StandardError.ACCOUNT_LOG_INVALID, String.format("The account log of %s is longer than this server verifies", address));
        }

        long unverified = standing.logSeq() - state.getSeq();
        if(unverified > 0)
        {
            RateLimiter.acquire("replay/" + address.domain(), federation.replayPerMinute(), 60, (int) Math.min(Integer.MAX_VALUE, unverified));
        }

        AccountVerifier.LogSource source = (peer, after) -> withExternal(peer.domain(), client -> client.getAccountLog(peer, after, null, proof(pinned), sessionKey));
        try
        {
            state = AccountVerifier.replay(state, source, standing.logSeq(), null);
        }
        catch(VerificationException e)
        {
            if(state.isEmpty())
            {
                throw e;
            }

            state = AccountVerifier.replay(AccountState.empty(address), source, standing.logSeq(), null);
        }

        AccountVerifier.requireHeld(state, address);
        AccountVerifier.requireVouched(state, standing);
        // Another account id is another account: the one pinned was deleted, not moved, and nothing it held here passes on
        boolean replaced = pinned != null && !state.isEmpty() && !Arrays.equals(pinned.accountId(), state.getAccountId());
        long now = System.currentTimeMillis();
        AccountState verified = state;
        if(pinned != null && !replaced)
        {
            AccountVerifier.requireExtends(state, pinned.pins(), now, () -> withExternal(verified.getAddress().domain(), client -> client.getReceipts(verified.getAddress(), null,
                    proof(pinned), sessionKey)), TransparencyHeads::agrees);
        }

        if(!state.isEmpty())
        {
            if(replaced)
            {
                log.info("{} belongs to another account now; dropping what the earlier one held here", address);
                forgetAddress(address);
                AccountPinManager.replacePin(address, AccountPins.of(state, now), state.getAccountId());
            }
            else if(pinned == null)
            {
                AccountPinManager.setPin(address, AccountPins.of(state, now), state.getAccountId());
            }
            else if(!state.extendsHead(pinned.pins().head().seq(), pinned.pins().head().hash()))
            {
                AccountPinManager.replacePin(address, pinned.pins().advance(state, now), state.getAccountId());
            }
            else if(state.getSeq() > pinned.pins().head().seq())
            {
                AccountPinManager.setPin(address, pinned.pins().advance(state, now), state.getAccountId());
            }

            REMOTE_STATES.put(address, state);
        }

        return new RemoteAccount(state, standing);
    }

    /**
     * Requires a session of another domain's user to be valid. The user's home server must vouch for the account, and
     * the account log must list the session's signing key as active.
     *
     * @param address The user.
     * @param sessionKey The session's signing key.
     * @param visit The visit the session came with.
     * @return The standing, whose expiry bounds how long the check holds.
     * @throws SocialboxException With STANDING_INVALID or SESSION_NOT_ACTIVE otherwise,
     *                            SESSION_EXPIRED if the visit is too old, or FORBIDDEN if this server blocked it.
     */
    public static Standing requireRemoteSession(PeerAddress address, TypedKey sessionKey, Visit visit)
    {
        requireNotBlocked(address);
        long now = System.currentTimeMillis();
        if(visit != null && !visit.isUsable(now))
        {
            throw new SocialboxException(StandardError.SESSION_EXPIRED, "The visit of the session is too old to ask its home server");
        }

        if(visit == null || !visit.admits(address, sessionKey, ServerIdentity.getDomain(), now))
        {
            throw new SocialboxException(StandardError.STANDING_INVALID, "The session brought no visit for this server");
        }

        RemoteAccount account = resolveRemoteAccount(address, visit);
        // Again, because its log now tells whether it is a blocked account that moved
        requireNotBlocked(address);
        if(account.standing().status() == StandingStatus.SESSION_EXPIRED)
        {
            throw new SocialboxException(StandardError.SESSION_NOT_ACTIVE, String.format("%s no longer serves this session", address.domain()));
        }

        if(!account.standing().isGood())
        {
            throw new SocialboxException(StandardError.STANDING_INVALID, String.format("%s does not vouch for %s", address.domain(), address));
        }

        if(account.state().getSessionStatus(sessionKey) != SessionStatus.ACTIVE)
        {
            throw new SocialboxException(StandardError.SESSION_NOT_ACTIVE, String.format("The account log of %s does not list this session", address));
        }

        return account.standing();
    }

    /**
     * Refuses an account or server this server blocked.
     *
     * @param address The account, or {@code host@domain}.
     * @throws SocialboxException With FORBIDDEN if it is blocked.
     */
    public static void requireNotBlocked(PeerAddress address)
    {
        if(ServerBlocks.isBlocked(address))
        {
            throw blocked(address);
        }
    }

    /**
     * Returns the error a blocked account or server is refused with.
     *
     * @param address The account, or {@code host@domain}.
     * @return The error.
     */
    public static SocialboxException blocked(PeerAddress address)
    {
        return new SocialboxException(StandardError.FORBIDDEN, String.format("This server does not serve %s", address));
    }

    /**
     * Returns the account log of another domain's account as far as this server verified it lately.
     *
     * @param address The account.
     * @return The state, null if it was not verified lately.
     */
    public static AccountState getKnownState(PeerAddress address)
    {
        return REMOTE_STATES.getIfPresent(address);
    }

    /**
     * Drops what this server holds for an address whose account is gone: erased here, or replaced by a new account at
     * another domain (core section 5.2), so nothing given to the old account passes on to whoever holds the address
     * next. Signed things, such as space logs and trust grants, are not dropped here. Wherever they are used, what they
     * give an address is checked against the genesis of the account that holds it now.
     *
     * @param address The address.
     */
    public static void forgetAddress(PeerAddress address)
    {
        String name = address.toString();
        DatabaseConnection.update("DELETE FROM chat_members WHERE address=?", name);
        DatabaseConnection.update("DELETE FROM file_grants WHERE grantee_address=?", name);
        DatabaseConnection.update("DELETE FROM board_watchers WHERE address=?", name);
        DatabaseConnection.update("DELETE FROM notification_mutes WHERE address=?", name);
        REMOTE_STATES.invalidate(address);
        PeerResolver.forget(address);
        ChatManager.forget(address);
        Notifications.forget(address);
    }

    /**
     * An account of another domain as verified by {@link #resolveRemoteAccount(PeerAddress)}.
     *
     * @param state The replayed account log.
     * @param standing The home server's standing statement.
     */
    public record RemoteAccount(AccountState state, Standing standing)
    {
    }

    /**
     * Closes every federation session.
     */
    public static void shutdown()
    {
        HOSTS.invalidateAll();
        HOSTS.cleanUp();
    }

    /**
     * Reconnects a host session whose connection dropped, keeping the session.
     *
     * @param domain The other server's domain.
     * @param client The disconnected client.
     * @return True if the session is connected and live again.
     */
    private static boolean reusable(String domain, SocialboxClient client)
    {
        OutboundGuard.requirePublic(resolveDomain(domain).host());
        return client.resumeConnection();
    }

    /**
     * Connects a new host session with another server.
     *
     * @param domain The other server's domain.
     * @return The client.
     */
    private static SocialboxClient connect(String domain)
    {
        OutboundGuard.requirePublic(resolveDomain(domain).host());
        try
        {
            SocialboxClient client = SocialboxClient.builder()
                    .host(ServerIdentity.getDomain(), ServerIdentity.getHostKeyPair())
                    .server(domain)
                    .transports(SocialboxClient.preferenceStartingWith(TransportType.TCP))
                    .resolver(getResolver())
                    .client(SERVER_CLIENT_NAME, SocialboxClient.DEFAULT_CLIENT_VERSION)
                    .connect();
            CHANGED.invalidate(domain);
            log.info("Opened a host session with {} over {}", domain, client.getTransportType().getName());
            return client;
        }
        catch(SocialboxException e)
        {
            throw e.isTransport() || e.is(StandardError.RESOLUTION_FAILED) ? e :
                    new SocialboxException(StandardError.RESOLUTION_FAILED, String.format("Failed to connect to %s: %s", domain, e.getMessage()), e);
        }
        catch(CryptographyException | VerificationException | IllegalArgumentException e)
        {
            if(e instanceof VerificationException changed && changed.is(VerificationException.Reason.HOST_KEY_CHANGED))
            {
                CHANGED.put(domain, true);
                log.warn("{} publishes new host keys that none of its known keys endorses. If its server started over, accept them with: trust-host-keys {} {}",
                        domain, domain, String.join(" ", changed.getPresentedKeys().stream().map(HostKeyFingerprint::toString).toList()));
            }

            throw new SocialboxException(StandardError.RESOLUTION_FAILED, String.format("%s could not be verified: %s", domain, e.getMessage()), e);
        }
    }

    /**
     * Returns the connection a call takes, which is the one whose turn it is or the next open one after it.
     *
     * @param wanted The connection whose turn it is.
     * @param count How many there are.
     * @param open Whether a connection is open.
     * @return The connection, the one whose turn it is if none is open.
     */
    static int chooseSlot(int wanted, int count, IntPredicate open)
    {
        for(int offset = 0; offset < count; offset++)
        {
            int slot = (wanted + offset) % count;
            if(open.test(slot))
            {
                return slot;
            }
        }

        return wanted;
    }

    /**
     * This server's channel to one other server, with a few host sessions used in turn, a bound on calls in flight,
     * and a circuit breaker.
     */
    static final class Host
    {
        private static final int BREAKER_THRESHOLD = 5;
        private static final long OPEN_PAUSE = 10_000L;

        private final String domain;
        private final SocialboxClient[] clients;
        private final CompletableFuture<?>[] connecting;
        private final Semaphore calls;
        private final int maxCalls;
        private final AtomicInteger next;
        private int failures;
        private long openUntil;
        private boolean probing;
        private String lastFailure;
        private long openNotBefore;
        private boolean closed;

        Host(String domain)
        {
            this.domain = domain;
            FederationConfiguration configuration = Configuration.getFederationConfiguration();
            this.clients = new SocialboxClient[configuration.connectionsPerPeer()];
            this.connecting = new CompletableFuture<?>[this.clients.length];
            this.maxCalls = configuration.maxCallsPerPeer();
            this.calls = new Semaphore(this.maxCalls);
            this.next = new AtomicInteger();
        }

        /**
         * Lets a call through, or refuses it while the breaker is open.
         *
         * @return True if the call is the probe of an open breaker, which must end with {@link #endProbe()}.
         */
        synchronized boolean admit()
        {
            long now = System.currentTimeMillis();
            if(this.openUntil == 0)
            {
                return false;
            }

            if(this.openUntil > now || this.probing)
            {
                long wait = Math.max(1, (Math.max(this.openUntil, now + 1_000) - now + 999) / 1000);
                throw new SocialboxException(StandardError.SERVER_UNAVAILABLE, String.format("%s was unreachable moments ago: %s", this.domain,
                        this.lastFailure), Map.of(SocialboxException.RETRY_AFTER, wait));
            }

            this.probing = true;
            return true;
        }

        /**
         * Lets the next call probe. A probe may end without an outcome, refused by this server's own limits before it
         * reached the peer.
         */
        synchronized void endProbe()
        {
            this.probing = false;
        }

        synchronized void succeeded()
        {
            if(this.openUntil != 0)
            {
                log.info("{} answers again", this.domain);
            }

            this.failures = 0;
            this.openUntil = 0;
            this.probing = false;
        }

        synchronized void failed(String reason)
        {
            this.failures++;
            this.probing = false;
            this.lastFailure = reason;
            if(this.failures >= BREAKER_THRESHOLD)
            {
                long wait = Math.min(60_000L, 1_000L << Math.min(6, this.failures - BREAKER_THRESHOLD));
                this.openUntil = System.currentTimeMillis() + wait;
                // Warned about once, when the pause starts, and not again with every probe that fails
                log.atLevel(this.failures == BREAKER_THRESHOLD ? Level.WARN : Level.DEBUG)
                        .log("{} keeps failing ({}); calls to it pause for {} ms", this.domain, reason, wait);
            }
        }

        /**
         * Returns the connection to call on. Connections take turns, and one that is not open yet is opened in the
         * background while an open one takes its turn.
         */
        int slot()
        {
            int wanted = Math.floorMod(this.next.getAndIncrement(), this.clients.length);
            int chosen;
            boolean open = false;
            synchronized(this)
            {
                chosen = chooseSlot(wanted, this.clients.length, slot -> this.clients[slot] != null && this.clients[slot].isConnected());
                if(chosen != wanted && this.connecting[wanted] == null && System.currentTimeMillis() >= this.openNotBefore)
                {
                    // Held off until the attempt ends, so one attempt runs at a time
                    this.openNotBefore = Long.MAX_VALUE;
                    open = true;
                }
            }

            if(open)
            {
                Thread.ofVirtual().name("socialbox-federation-open").start(() -> this.open(wanted));
            }

            return chosen;
        }

        /**
         * Opens a connection in the background. A failure is not counted against the peer, whose other connections
         * work, and holds off the next attempt for a while.
         */
        private void open(int slot)
        {
            long notBefore = 0;
            try
            {
                this.client(slot);
            }
            catch(RuntimeException e)
            {
                notBefore = System.currentTimeMillis() + OPEN_PAUSE;
                log.debug("Could not open another connection to {}", this.domain, e);
            }

            boolean late;
            synchronized(this)
            {
                this.openNotBefore = notBefore;
                late = this.closed;
            }

            if(late)
            {
                this.close();
            }
        }

        SocialboxClient client(int slot)
        {
            SocialboxClient current;
            synchronized(this)
            {
                current = this.clients[slot];
            }

            if(current != null && current.isConnected())
            {
                return current;
            }

            CompletableFuture<SocialboxClient> future;
            boolean mine = false;
            synchronized(this)
            {
                future = (CompletableFuture<SocialboxClient>) this.connecting[slot];
                if(future == null)
                {
                    future = new CompletableFuture<>();
                    this.connecting[slot] = future;
                    mine = true;
                }
            }

            if(!mine)
            {
                try
                {
                    return future.join();
                }
                catch(CompletionException e)
                {
                    throw e.getCause() instanceof SocialboxException socialbox ? socialbox :
                            new SocialboxException(StandardError.RESOLUTION_FAILED, "Failed to connect to " + this.domain, e.getCause());
                }
            }

            try
            {
                SocialboxClient previous;
                synchronized(this)
                {
                    previous = this.clients[slot];
                }

                SocialboxClient client = previous != null && reusable(this.domain, previous) ? previous : connect(this.domain);
                SocialboxClient old;
                synchronized(this)
                {
                    old = this.clients[slot];
                    this.clients[slot] = client;
                }

                if(old != null && old != client)
                {
                    old.close();
                }

                future.complete(client);
                return client;
            }
            catch(Throwable e)
            {
                future.completeExceptionally(e);
                throw e;
            }
            finally
            {
                synchronized(this)
                {
                    this.connecting[slot] = null;
                }
            }
        }

        void drop(int slot, SocialboxClient client)
        {
            synchronized(this)
            {
                if(this.clients[slot] != client)
                {
                    return;
                }

                this.clients[slot] = null;
            }

            client.close();
        }

        /**
         * Ends a call. The last one of a channel that was closed meanwhile closes what the calls opened after that, since
         * nothing else would.
         */
        void release()
        {
            this.calls.release();
            boolean late;
            synchronized(this)
            {
                late = this.closed && this.calls.availablePermits() == this.maxCalls;
            }

            if(late)
            {
                this.close();
            }
        }

        void close()
        {
            SocialboxClient[] open;
            synchronized(this)
            {
                this.closed = true;
                open = this.clients.clone();
                Arrays.fill(this.clients, null);
            }

            for(SocialboxClient client : open)
            {
                if(client != null)
                {
                    client.close();
                }
            }
        }
    }
}
