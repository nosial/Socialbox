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

package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.updates.UpdateSelection;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.classes.encoding.Codec;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpReader;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.SessionInfo;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.protocol.Visit;
import net.nosial.socialbox.objects.protocol.TransportKey;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.MoveDelivery;
import net.nosial.socialbox.server.classes.PushWakes;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.rpc.SessionRpc;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.WriteBehind;
import net.nosial.socialbox.server.classes.rpc.ChallengeProviders;
import net.nosial.socialbox.server.objects.PendingHandshake;
import net.nosial.socialbox.server.objects.SessionRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Stream;

public final class SessionManager
{
    private static final Logger log = LoggerFactory.getLogger(SessionManager.class);

    public static final long SERVER_SEQ_BLOCK = 65_536;
    private static final long TOUCH_INTERVAL = 60_000L;

    private static final Cache<UUID, SessionRow> SESSIONS = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofHours(1))
            .build();
    private static final Map<UUID, Attachment> ATTACHED = new ConcurrentHashMap<>();
    private static final Cache<UUID, Boolean> MISSING = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofSeconds(30))
            .maximumSize(100_000)
            .build();

    /**
     * Stores a new session.
     *
     * @param session The session.
     */
    public static void createSession(SessionRow session)
    {
        session.setReservedClientSeq(Configuration.getLimitsConfiguration().get(ProtocolConstant.REPLAY_WINDOW));
        session.setReservedServerSeq(SERVER_SEQ_BLOCK);
        MISSING.invalidate(session.getUuid());
        DatabaseConnection.update("INSERT INTO sessions (uuid, address, account_uuid, identity_key, identity_key_hash, client_name, client_version, session_keys, flags, authenticated, client_seq_reserved, server_seq_reserved, standing_expires, created, last_request, keys_created, device_uuid, previous_uuid, visit) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                session.getUuid().toString(), session.getAddress() == null ? null : session.getAddress().toString(),
                session.getAccountUuid() == null ? null : session.getAccountUuid().toString(),
                session.getIdentityKey() == null ? null : session.getIdentityKey().toString(),
                session.getIdentityKey() == null ? null : session.getIdentityKey().fingerprint(), session.getClientName(),
                session.getClientVersion(), encryptKeys(session), session.serializeFlags(),
                session.isAuthenticated(), session.getReservedClientSeq(), session.getReservedServerSeq(), session.getStandingExpires(),
                session.getCreated(), session.getLastRequest(), session.getKeysCreated(),
                session.getDeviceUuid().toString(), session.getPreviousUuid() == null ? null : session.getPreviousUuid().toString(),
                session.getVisit() == null ? null : Codec.encode(Encoding.MSGPACK, session.getVisit()));
        SESSIONS.put(session.getUuid(), session);
    }

    /**
     * Returns a session.
     *
     * @param uuid The session identifier.
     * @return The session, or null if unknown.
     */
    public static SessionRow getSession(UUID uuid)
    {
        Attachment attachment = ATTACHED.get(uuid);
        if(attachment != null)
        {
            return attachment.session();
        }

        SessionRow cached = SESSIONS.getIfPresent(uuid);
        if(cached != null)
        {
            return cached;
        }

        if(MISSING.getIfPresent(uuid) != null)
        {
            return null;
        }

        SessionRow session = SESSIONS.get(uuid, key -> DatabaseConnection.queryOne("SELECT * FROM sessions WHERE uuid=?", SessionManager::mapSession, key.toString()));
        if(session == null)
        {
            MISSING.put(uuid, Boolean.TRUE);
        }

        return session;
    }

    /**
     * Returns the session a client may renew by a name it knows, which is the session itself or, if its client missed the
     * answer to an earlier renewal, the one that replaced it.
     *
     * @param uuid The session identifier the client knows.
     * @return The session, null if it ended.
     */
    public static SessionRow getRenewable(UUID uuid)
    {
        SessionRow session = getSession(uuid);
        if(session == null || session.isClosed())
        {
            session = successors(uuid).stream().filter(successor -> !successor.isClosed()).findFirst().orElse(null);
        }

        return session == null || isExpired(session) ? null : session;
    }

    /**
     * Returns the sessions that renewed a session, in order of creation.
     *
     * @param uuid The session identifier.
     * @return The sessions, empty if none.
     */
    private static List<SessionRow> successors(UUID uuid)
    {
        return DatabaseConnection.query("SELECT uuid FROM sessions WHERE previous_uuid=? ORDER BY keys_created DESC", resultSet -> UUID.fromString(resultSet.getString("uuid")),
                uuid.toString()).stream().map(SessionManager::getSession).filter(Objects::nonNull).toList();
    }

    /**
     * Continues a session under new keys. The new session has the old one's flags, age, device, push endpoint and update
     * selection. The old one ends once the client used the new one ({@link #confirm}), and an earlier renewal the client never
     * used ends at once.
     *
     * @param old The session to renew.
     * @param handshake The finished handshake.
     * @param standingExpires When the standing of a remote peer expires, 0 otherwise.
     * @return The new session.
     * @throws SocialboxException With SESSION_EXPIRED if the old session ended meanwhile.
     */
    public static SessionRow renew(SessionRow old, PendingHandshake handshake, long standingExpires)
    {
        SessionRow session;
        synchronized(old)
        {
            successors(old.getUuid()).forEach(SessionManager::closeSession);
            long now = System.currentTimeMillis();
            session = new SessionRow(handshake.sessionUuid(), old.getAddress(), old.getAccountUuid(), old.getIdentityKey(), handshake.finish().clientName(),
                    handshake.finish().clientVersion(), new TransportKey(0, handshake.keys().clientToServer()), new TransportKey(0, handshake.keys().serverToClient()),
                    old.getFlags(), old.isAuthenticated(), 1, 1, standingExpires, old.getCreated(), now, false, old.getDeviceUuid(), old.getUuid(), now);
            session.setUpdates(old.getUpdates());
            session.setVisit(old.getAccountUuid() == null ? handshake.finish().visit() : null);
            createSession(session);
            DatabaseConnection.update("UPDATE sessions AS renewed JOIN sessions AS old ON old.uuid=renewed.previous_uuid SET renewed.push=old.push, renewed.updates=old.updates WHERE renewed.uuid=?",
                    session.getUuid().toString());
        }

        // Whoever closed the old session meanwhile did not find this one
        if(old.isClosed())
        {
            closeSession(session);
            throw new SocialboxException(StandardError.SESSION_EXPIRED, "The session to renew ended");
        }

        PushWakes.forget(session.getAccountUuid());
        log.debug("Session {} renews session {}", session.getUuid(), old.getUuid());
        return session;
    }

    /**
     * Ends the session another one renewed, once the client used the new one.
     *
     * @param session The new session.
     */
    public static void confirm(SessionRow session)
    {
        if(session.isConfirmed())
        {
            return;
        }

        SessionRow old = getSession(session.getPreviousUuid());
        if(old != null && !old.isClosed())
        {
            synchronized(old)
            {
                if(session.isClosed())
                {
                    throw new SocialboxException(StandardError.SESSION_EXPIRED, "Another renewal took the place of this one");
                }

                end(old);
            }
        }

        session.confirm();
    }

    /**
     * Keeps a session in memory while a streaming connection uses it. Called once per session and connection.
     *
     * @param session The session.
     */
    public static void attach(SessionRow session)
    {
        ATTACHED.compute(session.getUuid(), (uuid, attachment) -> attachment == null ? new Attachment(session, 1) :
                new Attachment(attachment.session(), attachment.connections() + 1));
    }

    /**
     * Releases a session a closed connection used. The last release moves it back to the evictable cache.
     *
     * @param session The session.
     */
    public static void detach(SessionRow session)
    {
        ATTACHED.computeIfPresent(session.getUuid(), (uuid, attachment) ->
        {
            if(attachment.connections() > 1)
            {
                return new Attachment(attachment.session(), attachment.connections() - 1);
            }

            SESSIONS.put(uuid, attachment.session());
            return null;
        });
    }

    /**
     * Persists a session's state (account, flags, authentication, standing).
     *
     * @param session The session.
     */
    public static void updateSession(SessionRow session)
    {
        DatabaseConnection.update("UPDATE sessions SET account_uuid=?, flags=?, authenticated=?, standing_expires=? WHERE uuid=?",
                session.getAccountUuid() == null ? null : session.getAccountUuid().toString(), session.serializeFlags(),
                session.isAuthenticated(), session.getStandingExpires(), session.getUuid().toString());
    }

    /**
     * Makes sure a client sequence number is covered by a durable reservation before its request runs. A new
     * reservation reaches a replay window ahead, so this writes once per that many requests; after a restart every
     * number up to the reservation is rejected, so a request can never run twice.
     *
     * @param session The session.
     * @param seq The accepted client sequence number.
     * @throws SocialboxException If the reservation cannot be stored; the request must not run then.
     */
    public static void reserveClientSeq(SessionRow session, long seq)
    {
        if(seq <= session.getReservedClientSeq())
        {
            return;
        }

        synchronized(session.getReservationLock())
        {
            if(seq <= session.getReservedClientSeq())
            {
                return;
            }

            long reserved = seq + Configuration.getLimitsConfiguration().get(ProtocolConstant.REPLAY_WINDOW);
            DatabaseConnection.update("UPDATE sessions SET client_seq_reserved=GREATEST(client_seq_reserved, ?), session_keys=? WHERE uuid=?", reserved, encryptKeys(session),
                    session.getUuid().toString());
            session.setReservedClientSeq(reserved);
        }
    }

    /**
     * Returns the next server sequence number of a session, persisting a new reservation first when the current one
     * is used up, so a reloaded session never reuses a number.
     *
     * @param session The session.
     * @return The sequence number.
     * @throws SocialboxException If a needed reservation cannot be stored.
     */
    public static long nextServerSeq(SessionRow session)
    {
        long seq = session.nextServerSeq();
        if(seq > session.getReservedServerSeq())
        {
            synchronized(session.getReservationLock())
            {
                if(seq > session.getReservedServerSeq())
                {
                    long reserved = seq + SERVER_SEQ_BLOCK;
                    DatabaseConnection.update("UPDATE sessions SET server_seq_reserved=GREATEST(server_seq_reserved, ?), session_keys=? WHERE uuid=?", reserved, encryptKeys(session),
                            session.getUuid().toString());
                    session.setReservedServerSeq(reserved);
                }
            }
        }

        return seq;
    }

    /**
     * Records that a session was used. The time is kept in memory and persisted in the background at most once a
     * minute; it only decides inactivity expiry, so losing the last minute in a crash is harmless.
     *
     * @param session The session.
     */
    public static void touchSession(SessionRow session)
    {
        long now = System.currentTimeMillis();
        session.setLastRequest(now);
        if(now - session.getPersistedLastRequest() < TOUCH_INTERVAL)
        {
            return;
        }

        session.setPersistedLastRequest(now);
        WriteBehind.submit(session.getUuid(), () -> DatabaseConnection.update("UPDATE sessions SET last_request=GREATEST(last_request, ?) WHERE uuid=?",
                now, session.getUuid().toString()));
    }

    /**
     * Persists the exact sequence numbers and last use of every session in memory, on a graceful shutdown. Clients that
     * keep their sessions then continue without hitting the reservations.
     */
    public static void persistAll()
    {
        List<SessionRow> sessions = new ArrayList<>(SESSIONS.asMap().values());
        ATTACHED.values().forEach(attachment -> sessions.add(attachment.session()));
        for(SessionRow session : sessions)
        {
            if(session.isClosed())
            {
                continue;
            }

            try
            {
                synchronized(session.getReservationLock())
                {
                    DatabaseConnection.update("UPDATE sessions SET client_seq_reserved=?, server_seq_reserved=?, session_keys=?, last_request=GREATEST(last_request, ?) WHERE uuid=?",
                            session.getReplayWindow().getHighest(), session.getServerSeq(), encryptKeys(session), session.getLastRequest(), session.getUuid().toString());
                }
            }
            catch(RuntimeException e)
            {
                log.warn("Failed to persist the state of session {}", session.getUuid(), e);
            }
        }
    }

    /**
     * Deletes sessions inactive for longer than the inactivity limit, and the transport keys of those that have to be renewed.
     *
     * @return The number of deleted sessions.
     */
    public static int prune()
    {
        long now = System.currentTimeMillis();
        long inactivityCutoff = now - Configuration.getAccountsConfiguration().sessionInactivity();
        long lifetimeCutoff = now - Configuration.getLimitsConfiguration().get(ServerProperty.SESSION_LIFETIME);
        DatabaseConnection.update("UPDATE sessions SET session_keys=NULL WHERE keys_created<? AND session_keys IS NOT NULL",
                now - Configuration.getLimitsConfiguration().get(ProtocolConstant.TRANSPORT_KEY_LIFETIME));
        Stream.concat(SESSIONS.asMap().values().stream(), ATTACHED.values().stream().map(Attachment::session)).filter(session -> !session.hasKeys())
                .forEach(SessionRow::dropKeys);
        return pruneWhere("last_request < ?", lifetimeCutoff) +
                pruneWhere("last_request < ? AND account_uuid IS NULL", inactivityCutoff);
    }

    /**
     * Deletes sessions matching the given SQL condition in batches.
     *
     * @param condition The SQL condition to append after the WHERE clause.
     * @param parameters The parameters bound to the condition.
     * @return The total number of deleted sessions.
     */
    private static int pruneWhere(String condition, Object... parameters)
    {
        int total = 0;
        for(int batch = 0; batch < 1000; batch++)
        {
            int deleted = DatabaseConnection.update("DELETE FROM sessions WHERE " + condition + " LIMIT 1000", parameters);
            total += deleted;
            if(deleted < 1000)
            {
                break;
            }
        }

        return total;
    }

    /**
     * Closes a session, and a renewal of it that the client did not use yet.
     *
     * @param session The session.
     */
    public static void closeSession(SessionRow session)
    {
        end(session);
        successors(session.getUuid()).forEach(SessionManager::closeSession);
    }

    private static void end(SessionRow session)
    {
        session.close();
        // A closed session is deleted at once. Its closed copy in memory still answers late requests with SESSION_EXPIRED
        DatabaseConnection.update("DELETE FROM sessions WHERE uuid=?", session.getUuid().toString());
        UpdateHub.removeSession(session);
        SessionRpc.remove(session.getUuid());
        PushWakes.forget(session.getAccountUuid());
        log.debug("Closed session {}", session.getUuid());
    }

    /**
     * Closes every session signed by an identity key, e.g. after the account log revoked it.
     *
     * @param identityKey The identity key.
     */
    public static void closeSessionsOfIdentity(TypedKey identityKey)
    {
        DatabaseConnection.update("DELETE FROM sessions WHERE identity_key_hash=?", identityKey.fingerprint());
        PushWakes.forget(null);
        SESSIONS.asMap().values().stream().filter(session -> identityKey.equals(session.getIdentityKey())).forEach(SessionRow::close);
        ATTACHED.values().stream().map(Attachment::session).filter(session -> identityKey.equals(session.getIdentityKey())).forEach(session ->
        {
            session.close();
            UpdateHub.removeSession(session);
            SessionRpc.remove(session.getUuid());
        });
    }

    /**
     * Closes every session of a local account, open connections included, e.g. once its server disabled or deleted
     * it.
     *
     * @param accountUuid The account.
     */
    public static void closeSessionsOfAccount(UUID accountUuid)
    {
        DatabaseConnection.update("DELETE FROM sessions WHERE account_uuid=?", accountUuid.toString());
        // Only once the rows are gone for everyone, or a session could be loaded again in between
        DatabaseConnection.afterCommit(() -> endSessionsOfAccount(accountUuid));
    }

    private static void endSessionsOfAccount(UUID accountUuid)
    {
        log.debug("Closing every session of account {}", accountUuid);
        PushWakes.forget(accountUuid);
        SESSIONS.asMap().values().stream().filter(session -> accountUuid.equals(session.getAccountUuid())).forEach(SessionRow::close);
        ATTACHED.values().stream().map(Attachment::session).filter(session -> accountUuid.equals(session.getAccountUuid())).forEach(session ->
        {
            session.close();
            UpdateHub.removeSession(session);
            SessionRpc.remove(session.getUuid());
        });
    }

    /**
     * Closes the sessions of other domains' accounts and servers that match, open connections included, e.g. once the
     * server blocked them.
     *
     * @param matches Decides on a session's address.
     */
    public static void closeRemoteSessions(Predicate<PeerAddress> matches)
    {
        DatabaseConnection.query("SELECT DISTINCT address FROM sessions WHERE account_uuid IS NULL AND address IS NOT NULL", resultSet -> resultSet.getString("address"))
                .stream().filter(address -> matches.test(PeerAddress.parse(address)))
                .forEach(address -> DatabaseConnection.update("DELETE FROM sessions WHERE account_uuid IS NULL AND address=?", address));
        Predicate<SessionRow> remote = session -> session.getAccountUuid() == null && session.getAddress() != null && matches.test(session.getAddress());
        SESSIONS.asMap().values().stream().filter(remote).forEach(SessionRow::close);
        ATTACHED.values().stream().map(Attachment::session).filter(remote).forEach(session ->
        {
            session.close();
            UpdateHub.removeSession(session);
            SessionRpc.remove(session.getUuid());
        });
    }

    /**
     * Counts the open sessions of a local account.
     *
     * @param accountUuid The account.
     * @return The count.
     */
    public static long countOpen(UUID accountUuid)
    {
        return DatabaseConnection.count("SELECT COUNT(*) FROM sessions WHERE account_uuid=?", accountUuid.toString());
    }

    /**
     * Returns whether a session expired from inactivity or was closed.
     *
     * @param session The session.
     * @return True if no longer usable.
     */
    public static boolean isExpired(SessionRow session)
    {
        return session.isClosed() || System.currentTimeMillis() - session.getLastRequest() > inactivityLimit(session);
    }

    /**
     * Returns how long a session may stay unused. It is the session lifetime for local accounts, whose sessions
     * continue from their session files after being offline, and the shorter inactivity limit for everyone else.
     *
     * @param session The session.
     * @return The limit in milliseconds.
     */
    private static long inactivityLimit(SessionRow session)
    {
        return session.getAccountUuid() != null ? Configuration.getLimitsConfiguration().get(ServerProperty.SESSION_LIFETIME) :
                Configuration.getAccountsConfiguration().sessionInactivity();
    }

    /**
     * Completes challenges of a session. When no challenge is left the session becomes authenticated, and a
     * session that registers ({@link SessionFlag#REGISTRATION_REQUIRED}) finishes the registration, so the account
     * becomes ACTIVE.
     *
     * @param session The session.
     * @param completed The completed challenge flags.
     */
    public static void updateFlow(SessionRow session, SessionFlag... completed)
    {
        // A step can finish from outside a request (an extension's task), so two completions never both finish the registration
        synchronized(session)
        {
            session.removeFlags(completed);
            if(!session.isAuthenticated() && !session.hasPendingChallenges())
            {
                boolean registered = session.hasFlag(SessionFlag.REGISTRATION_REQUIRED);
                AccountRow registering = registered ? AccountManager.getAccount(session.getAccountUuid()) : null;
                // An import whose move was undone meanwhile is over as well
                if(registered && (registering == null || registering.status() != AccountStatus.PENDING))
                {
                    closeSession(session);
                    throw new SocialboxException(StandardError.SESSION_EXPIRED, "The registration ended, or another one of this username took its place");
                }

                if(registered && !InvitationManager.redeem(registering))
                {
                    // Its invitation was deleted or used up while it took too long; it needs another one
                    session.addFlag(SessionFlag.VER_INVITATION);
                    updateSession(session);
                    return;
                }

                session.removeFlags(SessionFlag.REGISTRATION_REQUIRED, SessionFlag.AUTHENTICATION_REQUIRED);
                session.setAuthenticated(true);
                if(registered)
                {
                    AccountManager.updateStatus(session.getAccountUuid(), AccountStatus.ACTIVE);
                    // Only now, since an abandoned import must not end the account at its old home
                    MoveDelivery.queueArrival(registering);
                    log.info("Registered {} ({})", registering.getAddress(), registering.uuid());
                }
            }

            updateSession(session);
        }
    }

    /**
     * Finishes a session's step from outside any request, for an extension challenge whose task is done elsewhere
     * (core section 11.1), such as a web page or a bot telling the server.
     *
     * @param sessionUuid The session.
     * @param flag The flag; only extension challenges are finished this way.
     * @return True if the step was pending and is now done, false if the session or step is gone.
     * @throws IllegalArgumentException If the flag is not an extension challenge.
     */
    public static boolean completeChallenge(UUID sessionUuid, SessionFlag flag)
    {
        if(!flag.isExtension())
        {
            throw new IllegalArgumentException(flag.getName() + " is not an extension challenge");
        }

        SessionRow session = getRenewable(sessionUuid);
        if(session == null)
        {
            return false;
        }

        synchronized(session)
        {
            if(!session.hasFlag(flag))
            {
                return false;
            }

            updateFlow(session, flag);
            return true;
        }
    }

    /**
     * Returns the public state of a session.
     *
     * @param session The session.
     * @return The session information.
     */
    public static SessionInfo toInformation(SessionRow session)
    {
        long inactivity = inactivityLimit(session);
        return new SessionInfo(session.getUuid(), session.getAddress(), session.isAuthenticated(),
                List.copyOf(session.getFlags()), ChallengeProviders.getChallenges(session), session.getCreated(),
                session.getLastRequest() + inactivity);
    }

    /**
     * Maps a session row.
     *
     * @param resultSet The result set.
     * @return The session.
     * @throws SQLException If reading fails.
     */
    private static SessionRow mapSession(ResultSet resultSet) throws SQLException
    {
        UUID uuid = UUID.fromString(resultSet.getString("uuid"));
        String address = resultSet.getString("address");
        String accountUuid = resultSet.getString("account_uuid");
        String identityKey = resultSet.getString("identity_key");
        byte[] updates = resultSet.getBytes("updates");
        byte[] sealedKeys = resultSet.getBytes("session_keys");
        LpReader keys = sealedKeys == null ? null : decryptKeys(uuid, sealedKeys);
        TransportKey clientKey = keys == null ? null : new TransportKey(keys.integer(), keys.lp());
        TransportKey serverKey = keys == null ? null : new TransportKey(keys.integer(), keys.lp());
        String previousUuid = resultSet.getString("previous_uuid");
        SessionRow session = new SessionRow(uuid, address == null ? null : PeerAddress.parse(address),
                accountUuid == null ? null : UUID.fromString(accountUuid), identityKey == null ? null : TypedKey.parse(identityKey),
                resultSet.getString("client_name"), resultSet.getString("client_version"),
                clientKey, serverKey, SessionRow.parseFlags(resultSet.getString("flags")),
                resultSet.getBoolean("authenticated"), resultSet.getLong("client_seq_reserved"),
                resultSet.getLong("server_seq_reserved"), resultSet.getLong("standing_expires"),
                resultSet.getLong("created"), resultSet.getLong("last_request"), false,
                UUID.fromString(resultSet.getString("device_uuid")), previousUuid == null ? null : UUID.fromString(previousUuid), resultSet.getLong("keys_created"));
        byte[] visit = resultSet.getBytes("visit");
        session.setVisit(visit == null ? null : Codec.decode(Encoding.MSGPACK, visit, Visit.class));
        if(updates != null)
        {
            try
            {
                session.setUpdates(Codec.decode(Encoding.MSGPACK, updates, UpdateSelection.class));
            }
            catch(RuntimeException e)
            {
                log.warn("Ignoring the unreadable update selection of session {}", uuid);
            }
        }

        return session;
    }

    /**
     * Stores the updates a session selected.
     *
     * @param session The session.
     * @param updates The selection, null for the defaults.
     */
    public static void setUpdates(SessionRow session, UpdateSelection updates)
    {
        DatabaseConnection.update("UPDATE sessions SET updates=? WHERE uuid=?", updates == null ? null : Codec.encode(Encoding.MSGPACK, updates),
                session.getUuid().toString());
        session.setUpdates(updates);
    }

    /**
     * Stores the endpoint that wakes a session while it does not listen, null for none.
     *
     * @param session The session.
     * @param endpoint The endpoint, already checked.
     */
    public static void setPush(SessionRow session, String endpoint)
    {
        // Sealed, so a copy of the database does not tie devices to their push accounts
        DatabaseConnection.update("UPDATE sessions SET push=? WHERE uuid=?", endpoint == null ? null : PushWakes.sealEndpoint(session.getDeviceUuid(), endpoint),
                session.getUuid().toString());
        PushWakes.forget(session.getAccountUuid());
    }

    /**
     * Seals a session's transport keys for storage. They are the oldest kept ones, since the keys only move forward, and they
     * are written with every reservation, so the database never holds the keys of much older envelopes.
     *
     * @param session The session.
     * @return The sealed keys, null once they are too old to keep.
     */
    private static byte[] encryptKeys(SessionRow session)
    {
        if(!session.hasKeys())
        {
            return null;
        }

        TransportKey client = session.getClientKey().oldest();
        TransportKey server = session.getServerKey().oldest();
        byte[] plaintext = new LpWriter().integer(client.getEpoch()).lp(client.getKey()).integer(server.getEpoch()).lp(server.getKey()).toByteArray();
        return Cryptography.seal(ServerIdentity.getInternalKey(), plaintext, LpWriter.label(DomainLabel.SESSION_KEYS).uuid(session.getUuid()).toByteArray());
    }

    /**
     * Decrypts stored session keys.
     *
     * @param uuid The session identifier.
     * @param encrypted The encrypted keys.
     * @return The epoch and key of what the client sends, then of what the server sends.
     */
    private static LpReader decryptKeys(UUID uuid, byte[] encrypted)
    {
        return new LpReader(Cryptography.unseal(ServerIdentity.getInternalKey(), encrypted,
                LpWriter.label(DomainLabel.SESSION_KEYS).uuid(uuid).toByteArray()));
    }

    /**
     * A session held in memory by open connections.
     *
     * @param session The session.
     * @param connections The number of connections using it.
     */
    private record Attachment(SessionRow session, int connections)
    {
    }
}
