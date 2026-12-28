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

package net.nosial.socialbox.server.objects;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.classes.protocol.ReplayWindow;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.protocol.Visit;
import net.nosial.socialbox.objects.protocol.TransportKey;
import net.nosial.socialbox.objects.updates.UpdateSelection;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

public final class SessionRow
{
    private final UUID uuid;
    private final PeerAddress address;
    private final TypedKey identityKey;
    private final String clientName;
    private final String clientVersion;
    private final UUID deviceUuid;
    private final UUID previousUuid;
    private final long keysCreated;
    private final long created;
    private final EnumSet<SessionFlag> flags;
    private final ReplayWindow replayWindow;
    private final AtomicLong serverSeq;
    private final Object reservationLock;

    private final UUID accountUuid;
    private volatile boolean authenticated;
    private volatile long lastRequest;
    private volatile long standingExpires;
    private volatile boolean closed;
    private volatile long reservedClientSeq;
    private volatile long reservedServerSeq;
    private volatile long persistedLastRequest;
    private volatile UpdateSelection updates;
    private volatile Visit visit;
    private volatile TransportKey clientKey;
    private volatile TransportKey serverKey;
    private volatile boolean confirmed;

    /**
     * Creates the record of a session that continues no other.
     */
    public SessionRow(UUID uuid, PeerAddress address, UUID accountUuid, TypedKey identityKey, String clientName,
                         String clientVersion, TransportKey clientKey, TransportKey serverKey, Set<SessionFlag> flags, boolean authenticated, long clientSeqFloor,
                         long serverSeq, long standingExpires, long created, long lastRequest, boolean closed)
    {
        this(uuid, address, accountUuid, identityKey, clientName, clientVersion, clientKey, serverKey, flags, authenticated, clientSeqFloor, serverSeq,
                standingExpires, created, lastRequest, closed, uuid, null, created);
    }

    /**
     * Creates a session record.
     *
     * @param uuid The session identifier.
     * @param address The address the session acts as, null when anonymous.
     * @param accountUuid The local account, null for anonymous sessions and sessions of other domains.
     * @param identityKey The key the client proved in the handshake, null when anonymous.
     * @param clientName The client name.
     * @param clientVersion The client version.
     * @param clientKey The key of what the client sends, null once it was deleted.
     * @param serverKey The key of what the server sends, null once it was deleted.
     * @param flags The session flags.
     * @param authenticated Whether every challenge is completed.
     * @param clientSeqFloor The client sequence number up to which every number is rejected. This is the persisted
     *                       reservation of a reloaded session, 0 for a new one.
     * @param serverSeq The last sequence number the server used, which is the persisted reservation of a reloaded
     *                  session.
     * @param standingExpires When the standing of a remote peer expires, in milliseconds, 0 otherwise.
     * @param created When the session was created, in milliseconds.
     * @param lastRequest When the session was last used, in milliseconds.
     * @param closed Whether the session was closed.
     * @param deviceUuid The first session identifier of the device, which renewals keep.
     * @param previousUuid The session this one renewed, null if none.
     * @param keysCreated When the handshake that made the keys ended, in milliseconds.
     */
    public SessionRow(UUID uuid, PeerAddress address, UUID accountUuid, TypedKey identityKey, String clientName,
                         String clientVersion, TransportKey clientKey, TransportKey serverKey, Set<SessionFlag> flags, boolean authenticated, long clientSeqFloor,
                         long serverSeq, long standingExpires, long created, long lastRequest, boolean closed,
                         UUID deviceUuid, UUID previousUuid, long keysCreated)
    {
        this.uuid = uuid;
        this.deviceUuid = deviceUuid;
        this.previousUuid = previousUuid;
        this.keysCreated = keysCreated;
        this.confirmed = previousUuid == null;
        this.address = address;
        this.accountUuid = accountUuid;
        this.identityKey = identityKey;
        this.clientName = clientName;
        this.clientVersion = clientVersion;
        this.clientKey = clientKey;
        this.serverKey = serverKey;
        this.flags = flags.isEmpty() ? EnumSet.noneOf(SessionFlag.class) : EnumSet.copyOf(flags);
        this.authenticated = authenticated;
        this.replayWindow = new ReplayWindow(clientSeqFloor, Configuration.getLimitsConfiguration().getInt(ProtocolConstant.REPLAY_WINDOW));
        this.serverSeq = new AtomicLong(serverSeq);
        this.reservationLock = new Object();
        this.reservedClientSeq = clientSeqFloor;
        this.reservedServerSeq = serverSeq;
        this.persistedLastRequest = lastRequest;
        this.standingExpires = standingExpires;
        this.created = created;
        this.lastRequest = lastRequest;
        this.closed = closed;
    }

    /**
     * Returns the session identifier.
     *
     * @return The identifier.
     */
    public UUID getUuid()
    {
        return this.uuid;
    }

    /**
     * Returns the identifier of the device behind the session, which stays the same when the session is renewed. What a
     * device acknowledged and used of its budgets is kept under it.
     *
     * @return The first session identifier of the device.
     */
    public UUID getDeviceUuid()
    {
        return this.deviceUuid;
    }

    /**
     * Returns the session this one renewed.
     *
     * @return Its identifier, null if this one renewed none.
     */
    public UUID getPreviousUuid()
    {
        return this.previousUuid;
    }

    /**
     * Returns whether the client used this session, which is what ends the one it renewed.
     *
     * @return True once it did, and for a session that renewed none.
     */
    public boolean isConfirmed()
    {
        return this.confirmed;
    }

    /**
     * Records that the client used this session.
     */
    public void confirm()
    {
        this.confirmed = true;
    }

    /**
     * Returns whether the session has no identity.
     *
     * @return True for anonymous sessions.
     */
    public boolean isAnonymous()
    {
        return this.address == null;
    }

    /**
     * Returns whether the session acts as an identity without an account here, which is a remote peer or a host. Such
     * sessions are authenticated during the handshake and never carry flags.
     *
     * @return True for sessions without a local account.
     */
    public boolean isExternal()
    {
        return this.address != null && this.accountUuid == null;
    }

    /**
     * Returns whether the session acts as {@code host@domain}, which is another server or this server's operator.
     *
     * @return True for host sessions.
     */
    public boolean isHost()
    {
        return this.isExternal() && this.address.isHost();
    }

    /**
     * Returns the address the session acts as.
     *
     * @return The address, null when anonymous.
     */
    public PeerAddress getAddress()
    {
        return this.address;
    }

    /**
     * Returns the local account of the session.
     *
     * @return The account identifier, null if the session has none.
     */
    public UUID getAccountUuid()
    {
        return this.accountUuid;
    }

    /**
     * Returns the key the client proved in the handshake.
     *
     * @return The identity key, null when anonymous.
     */
    public TypedKey getIdentityKey()
    {
        return this.identityKey;
    }

    /**
     * Returns the client name.
     *
     * @return The client name.
     */
    public String getClientName()
    {
        return this.clientName;
    }

    /**
     * Returns the client version.
     *
     * @return The client version.
     */
    public String getClientVersion()
    {
        return this.clientVersion;
    }

    /**
     * Returns the key of what the client sends.
     *
     * @return The key.
     * @throws SocialboxException With SESSION_EXPIRED once the keys are too old.
     */
    public TransportKey getClientKey()
    {
        return this.requireLive(this.clientKey);
    }

    /**
     * Returns the key of what the server sends.
     *
     * @return The key.
     * @throws SocialboxException With SESSION_EXPIRED once the keys are too old.
     */
    public TransportKey getServerKey()
    {
        return this.requireLive(this.serverKey);
    }

    private TransportKey requireLive(TransportKey key)
    {
        if(key == null || !this.hasKeys())
        {
            throw new SocialboxException(StandardError.SESSION_EXPIRED, "The session has to be renewed");
        }

        return key;
    }

    /**
     * Returns when the handshake that made the transport keys ended.
     *
     * @return The time in milliseconds.
     */
    public long getKeysCreated()
    {
        return this.keysCreated;
    }

    /**
     * Returns whether the session still has transport keys. Without them it can only be renewed.
     *
     * @return True if it has.
     */
    public boolean hasKeys()
    {
        return this.clientKey != null && System.currentTimeMillis() - this.keysCreated < Configuration.getLimitsConfiguration().get(ProtocolConstant.TRANSPORT_KEY_LIFETIME);
    }

    /**
     * Deletes the transport keys.
     */
    public void dropKeys()
    {
        this.clientKey = null;
        this.serverKey = null;
    }

    /**
     * Returns a copy of the flags.
     *
     * @return The flags.
     */
    public synchronized Set<SessionFlag> getFlags()
    {
        return this.flags.isEmpty() ? EnumSet.noneOf(SessionFlag.class) : EnumSet.copyOf(this.flags);
    }

    /**
     * Returns whether the session has a flag.
     *
     * @param flag The flag.
     * @return True if set.
     */
    public synchronized boolean hasFlag(SessionFlag flag)
    {
        return this.flags.contains(flag);
    }

    /**
     * Returns whether the session has any of the flags.
     *
     * @param candidates The flags.
     * @return True if any is set.
     */
    public synchronized boolean hasAnyFlag(SessionFlag... candidates)
    {
        for(SessionFlag flag : candidates)
        {
            if(this.flags.contains(flag))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Removes flags.
     *
     * @param removed The flags to remove.
     */
    public synchronized void removeFlags(SessionFlag... removed)
    {
        Arrays.asList(removed).forEach(this.flags::remove);
    }

    /**
     * Adds a flag.
     *
     * @param flag The flag.
     */
    public synchronized void addFlag(SessionFlag flag)
    {
        this.flags.add(flag);
    }

    /**
     * Returns whether any challenge flag is left.
     *
     * @return True if challenges remain.
     */
    public synchronized boolean hasPendingChallenges()
    {
        return this.flags.stream().anyMatch(SessionFlag::isChallenge);
    }

    /**
     * Returns whether every challenge is completed.
     *
     * @return True if authenticated.
     */
    public boolean isAuthenticated()
    {
        return this.authenticated;
    }

    /**
     * Sets whether every challenge is completed.
     *
     * @param authenticated True if authenticated.
     */
    public void setAuthenticated(boolean authenticated)
    {
        this.authenticated = authenticated;
    }

    /**
     * Returns the replay window of client sequence numbers.
     *
     * @return The replay window.
     */
    public ReplayWindow getReplayWindow()
    {
        return this.replayWindow;
    }

    /**
     * Returns the next server to client sequence number.
     *
     * @return The sequence number.
     */
    public long nextServerSeq()
    {
        return this.serverSeq.incrementAndGet();
    }

    /**
     * Returns the last sequence number the server used.
     *
     * @return The sequence number.
     */
    public long getServerSeq()
    {
        return this.serverSeq.get();
    }

    /**
     * Returns the client sequence number up to which a durable reservation exists. After a restart every number up to
     * it is rejected, so a request must not run before its number is covered.
     *
     * @return The reserved client sequence number.
     */
    public long getReservedClientSeq()
    {
        return this.reservedClientSeq;
    }

    /**
     * Records a durable client sequence reservation; callers hold {@link #getReservationLock()}.
     *
     * @param reservedClientSeq The reserved client sequence number.
     */
    public void setReservedClientSeq(long reservedClientSeq)
    {
        this.reservedClientSeq = reservedClientSeq;
    }

    /**
     * Returns the server sequence number up to which a durable reservation exists. A reloaded session continues after
     * it, so it never reuses a number.
     *
     * @return The reserved server sequence number.
     */
    public long getReservedServerSeq()
    {
        return this.reservedServerSeq;
    }

    /**
     * Records a durable server sequence reservation; callers hold {@link #getReservationLock()}.
     *
     * @param reservedServerSeq The reserved server sequence number.
     */
    public void setReservedServerSeq(long reservedServerSeq)
    {
        this.reservedServerSeq = reservedServerSeq;
    }

    /**
     * Returns the lock reservations are taken under.
     *
     * @return The lock.
     */
    public Object getReservationLock()
    {
        return this.reservationLock;
    }

    /**
     * Returns when the session's last use was last persisted.
     *
     * @return The time in milliseconds.
     */
    public long getPersistedLastRequest()
    {
        return this.persistedLastRequest;
    }

    /**
     * Records that the session's last use was persisted.
     *
     * @param persistedLastRequest The persisted time in milliseconds.
     */
    public void setPersistedLastRequest(long persistedLastRequest)
    {
        this.persistedLastRequest = persistedLastRequest;
    }

    /**
     * Returns when the remote peer standing expires.
     *
     * @return The expiry in milliseconds, 0 if not applicable.
     */
    public long getStandingExpires()
    {
        return this.standingExpires;
    }

    /**
     * Sets when the remote peer standing expires.
     *
     * @param standingExpires The expiry in milliseconds.
     */
    public void setStandingExpires(long standingExpires)
    {
        this.standingExpires = standingExpires;
    }

    /**
     * Returns when the session was created.
     *
     * @return The creation time in milliseconds.
     */
    public long getCreated()
    {
        return this.created;
    }

    /**
     * Returns when the session was last used.
     *
     * @return The time in milliseconds.
     */
    public long getLastRequest()
    {
        return this.lastRequest;
    }

    /**
     * Records that the session was used.
     *
     * @param lastRequest The time in milliseconds.
     */
    public void setLastRequest(long lastRequest)
    {
        this.lastRequest = lastRequest;
    }

    /**
     * Returns whether the session was closed.
     *
     * @return True if closed.
     */
    public boolean isClosed()
    {
        return this.closed;
    }

    /**
     * Marks the session closed.
     */
    public void close()
    {
        this.closed = true;
    }

    /**
     * Serializes the flags for storage.
     *
     * @return The comma separated flags.
     */
    public synchronized String serializeFlags()
    {
        return this.flags.stream().map(Enum::name).collect(Collectors.joining(","));
    }

    /**
     * Parses stored flags.
     *
     * @param value The comma separated flags.
     * @return The flags.
     */
    public static Set<SessionFlag> parseFlags(String value)
    {
        Set<SessionFlag> flags = EnumSet.noneOf(SessionFlag.class);
        if(value != null && !value.isBlank())
        {
            Arrays.stream(value.split(",")).map(String::trim).filter(flag -> !flag.isEmpty()).map(SessionFlag::valueOf).forEach(flags::add);
        }

        return flags;
    }

    /**
     * Returns the updates the session selected, null if it never chose.
     *
     * @return The selection.
     */
    public UpdateSelection getUpdates()
    {
        return this.updates;
    }

    /**
     * Sets the updates the session selected. {@code SessionManager.setUpdates} also stores them.
     *
     * @param updates The selection, null for the defaults.
     */
    public void setUpdates(UpdateSelection updates)
    {
        this.updates = updates;
    }

    /**
     * Returns what lets this server ask the session's home server about it.
     *
     * @return The visit, null for a session of this server or of no account.
     */
    public Visit getVisit()
    {
        return this.visit;
    }

    /**
     * Sets the visit the session came with.
     *
     * @param visit The visit, may be null.
     */
    public void setVisit(Visit visit)
    {
        this.visit = visit;
    }
}
