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

import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.classes.encoding.Codec;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.RelationshipLog;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.enums.contacts.GrantStatus;
import net.nosial.socialbox.enums.contacts.RelationshipEntryType;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.GrantCheck;
import net.nosial.socialbox.objects.contacts.RelationshipEntry;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.objects.contacts.RelationshipPage;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.server.classes.Caches;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ProfileNotices;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.enums.DatabaseTable;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.AccountRow;

import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

public final class RelationshipManager
{
    private static final Cache<String, RelationshipLog> LOGS = Caches.create();
    private static final Cache<UUID, byte[]> SALTS = Caffeine.newBuilder().maximumSize(200_000).build();
    private static final Cache<String, Boolean> VERIFIED = Caffeine.newBuilder().maximumSize(200_000).expireAfterWrite(Duration.ofMinutes(10)).build();

    /**
     * Returns an account's block salt.
     *
     * @param accountUuid The account.
     * @return The salt.
     */
    public static byte[] salt(UUID accountUuid)
    {
        return SALTS.get(accountUuid, uuid ->
        {
            byte[] context = LpWriter.label(DomainLabel.BLOCK_SALT).uuid(uuid).toByteArray();
            try
            {
                byte[] sealed = DatabaseConnection.queryOne("SELECT block_salt FROM accounts WHERE uuid=?", resultSet -> resultSet.getBytes("block_salt"),
                        uuid);
                if(sealed != null)
                {
                    return ServerIdentity.unseal(sealed, context);
                }
            }
            catch(CryptographyException e)
            {
                // The host key it was sealed under is gone. The account's devices notice that the salt changed
            }

            return Cryptography.hmac(ServerIdentity.getInternalKey(), context);
        });
    }

    /**
     * Seals an account's block salt for storage.
     *
     * @param uuid The account.
     * @param salt The salt.
     * @return The sealed salt.
     */
    public static byte[] sealSalt(UUID uuid, byte[] salt)
    {
        return Cryptography.seal(ServerIdentity.getInternalKey(), salt, LpWriter.label(DomainLabel.BLOCK_SALT).uuid(uuid).toByteArray());
    }

    /**
     * Returns whether a local account blocked a sender. One HMAC and a lookup in the account's cached list.
     *
     * @param recipient The local account.
     * @param sender The sender, null when this server does not know it (it is sealed).
     * @return True if blocked.
     */
    public static boolean isBlocked(AccountRow recipient, PeerAddress sender)
    {
        if(recipient == null || sender == null || sender.isHost() || sender.equals(recipient.getAddress()))
        {
            return false;
        }

        RelationshipLog log = getLog(recipient, true);
        return log.getSeq() >= 0 && log.isBlocked(RelationshipLog.tag(salt(recipient.uuid()), sender));
    }

    /**
     * Returns whether an account blocked a sender, as far as this server knows. Accounts of other domains keep their
     * blocks at home.
     *
     * @param recipient The account.
     * @param sender The sender.
     * @return True if the account is local and blocked it.
     */
    public static boolean isBlocked(PeerAddress recipient, PeerAddress sender)
    {
        return ServerIdentity.isLocal(recipient) && isBlocked(AccountManager.getAccountByUsername(recipient.username()), sender);
    }

    /**
     * Verifies and appends an entry to one of an account's lists, under the account's lock. The entry must follow the
     * list's head and be signed by the calling session, which the account log lists as active.
     *
     * @param peer The account.
     * @param sessionKey The calling session's signing key.
     * @param entry The entry.
     * @return The new head.
     * @throws SocialboxException With FORBIDDEN if the entry is not the caller's own, CONFLICT if the list moved on (or the
     *                            grant is revoked already), LIMIT_EXCEEDED past the list's size, RPC_INVALID_ARGUMENTS if
     *                            the entry does not validly follow the list.
     */
    public static RelationshipHead append(AccountRow peer, TypedKey sessionKey, RelationshipEntry entry)
    {
        if(entry == null || entry.type() == null || !entry.isWellFormed())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The entry is malformed");
        }

        if(!AccountLogManager.getState(peer).getOrigin().equals(entry.address()) || sessionKey == null || !sessionKey.equals(entry.signer()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "An entry is the account's own, signed by the calling session");
        }

        long now = System.currentTimeMillis();
        long skew = Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_CLOCK_SKEW);
        if(Math.abs(entry.time() - now) > skew)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The entry's time is not current");
        }

        boolean blockList = entry.type().isBlockList();
        return DatabaseConnection.withPeerLock(peer.uuid(), () ->
        {
            AccountState state = AccountLogManager.getState(peer);
            if(state.getSessionStatus(sessionKey) != SessionStatus.ACTIVE)
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "The account log does not list the calling session as active");
            }

            RelationshipLog log = getLog(peer, blockList);
            if(entry.seq() != log.getSeq() + 1)
            {
                throw new SocialboxException(StandardError.CONFLICT, "The list moved on: append after its head", log.getHead());
            }

            if(entry.type() == RelationshipEntryType.REVOKE && log.isRevoked(entry.grantUuid()))
            {
                throw new SocialboxException(StandardError.CONFLICT, "The grant is revoked already", log.getHead());
            }

            long max = Configuration.getLimitsConfiguration().get(ServerLimit.RELATIONSHIPS_MAX_ENTRIES);
            if(entry.seq() >= max)
            {
                throw SocialboxException.limit(StandardError.LIMIT_EXCEEDED, "The list holds as many entries as this server allows", max);
            }

            try
            {
                log.requireFollows(state, entry);
            }
            catch(VerificationException e)
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, e.getMessage());
            }

            store(peer, entry, now);
            log.apply(state, entry);
            String key = peer.uuid() + (blockList ? "/blocks" : "/revocations");
            LOGS.invalidate(key);
            DatabaseConnection.afterCommit(() -> LOGS.invalidate(key));
            if(!blockList)
            {
                ProfileNotices.end(peer.getAddress());
            }

            return log.getHead();
        });
    }

    /**
     * Stores an entry of the block list or the list of revoked grants.
     *
     * @param peer The account.
     * @param entry The entry.
     * @param now The current time (ms).
     */
    private static void store(AccountRow peer, RelationshipEntry entry, long now)
    {
        if(entry.type().isBlockList())
        {
            DatabaseConnection.update("INSERT INTO blocks (account_uuid, seq, tag, blocked, entry, created) VALUES (?, ?, ?, ?, ?, ?)", peer.uuid(),
                    entry.seq(), HexFormat.of().formatHex(entry.tag()), entry.type() == RelationshipEntryType.BLOCK, Codec.encode(Encoding.MSGPACK, entry),
                    now);
        }
        else
        {
            DatabaseConnection.update("INSERT INTO grant_revocations (account_uuid, seq, grant_uuid, entry, created) VALUES (?, ?, ?, ?, ?)", peer.uuid(),
                    entry.seq(), entry.grantUuid(), Codec.encode(Encoding.MSGPACK, entry), now);
        }
    }

    /**
     * Takes in entries an account's sessions signed before the account moved here. Each must follow its list and check against
     * the account log. Entries the lists hold already are skipped, so a batch may come again.
     *
     * @param peer The account.
     * @param entries The entries of either list, each list in order.
     * @param salt The key the block list's tags are made under, null to keep the one the account has.
     * @throws SocialboxException With FORBIDDEN if the account did not move here, CONFLICT if a list or the salt already differs,
     *                            LIMIT_EXCEEDED past a list's size, RPC_INVALID_ARGUMENTS if an entry does not check.
     */
    public static void importEntries(AccountRow peer, List<RelationshipEntry> entries, byte[] salt)
    {
        if(salt != null && salt.length != Cryptography.KEY_LENGTH)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A block salt is 32 bytes");
        }

        long now = System.currentTimeMillis();
        long max = Configuration.getLimitsConfiguration().get(ServerLimit.RELATIONSHIPS_MAX_ENTRIES);
        DatabaseConnection.withPeerLock(peer.uuid(), () ->
        {
            AccountState state = AccountLogManager.getState(peer);
            if(!state.hasMoved())
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "Only an account that moved here brings its lists");
            }

            long arrived = state.getMarks().get((int) state.getAddresses().getLast().fromSeq()).time() +
                    Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_CLOCK_SKEW);
            RelationshipLog blocks = getLog(peer, true);
            RelationshipLog revocations = getLog(peer, false);
            try
            {
                if(salt != null && !Arrays.equals(salt, salt(peer.uuid())))
                {
                    if(blocks.getSeq() >= 0)
                    {
                        throw new SocialboxException(StandardError.CONFLICT, "The block list was made under another salt");
                    }

                    DatabaseConnection.update("UPDATE accounts SET block_salt=? WHERE uuid=?", sealSalt(peer.uuid(), salt), peer.uuid());
                }

                for(RelationshipEntry entry : entries)
                {
                    if(entry == null || entry.type() == null || !entry.isWellFormed() || entry.time() > arrived)
                    {
                        throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The entry is malformed or newer than the move");
                    }

                    RelationshipLog log = entry.type().isBlockList() ? blocks : revocations;
                    if(entry.seq() <= log.getSeq())
                    {
                        requireHeld(log, entry);
                        continue;
                    }

                    if(entry.seq() >= max)
                    {
                        throw SocialboxException.limit(StandardError.LIMIT_EXCEEDED, "The list holds as many entries as this server allows", max);
                    }

                    try
                    {
                        log.apply(state, entry);
                    }
                    catch(VerificationException e)
                    {
                        throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, e.getMessage());
                    }

                    store(peer, entry, now);
                }
            }
            finally
            {
                forget(peer.uuid());
                DatabaseConnection.afterCommit(() -> forget(peer.uuid()));
            }

            ProfileNotices.end(peer.getAddress());
            return null;
        });
    }

    /**
     * Refuses an entry that differs from the one a list holds at its place.
     *
     * @param log The list.
     * @param entry The entry.
     * @throws SocialboxException With CONFLICT if it differs.
     */
    private static void requireHeld(RelationshipLog log, RelationshipEntry entry)
    {
        try
        {
            log.requireExtends(new RelationshipHead(entry.seq(), entry.hash(), entry.time()));
        }
        catch(VerificationException e)
        {
            throw new SocialboxException(StandardError.CONFLICT, "The list holds another entry at this place", log.getHead());
        }
    }

    /**
     * Drops an account's lists from the cache.
     *
     * @param accountUuid The account.
     */
    private static void forget(UUID accountUuid)
    {
        LOGS.invalidate(accountUuid + "/blocks");
        LOGS.invalidate(accountUuid + "/revocations");
        SALTS.invalidate(accountUuid);
    }

    /**
     * Returns a page of an account's own list.
     *
     * @param peer The account.
     * @param blockList The block list, or else the revocation list.
     * @param after The position after which to start, -1 for the whole list.
     * @param limit The page size.
     * @return The page; the block list's carries the account's salt.
     */
    public static RelationshipPage list(AccountRow peer, boolean blockList, long after, int limit)
    {
        List<RelationshipEntry> entries = getEntries(peer.uuid(), blockList, after, limit + 1);
        boolean more = entries.size() > limit;
        return new RelationshipPage(blockList ? salt(peer.uuid()) : null, more ? entries.subList(0, limit) : entries, more);
    }

    /**
     * Returns stored entries of an account's list, in order.
     *
     * @param accountUuid The account.
     * @param blockList The block list, or else the revocation list.
     * @param after The position after which to start, -1 for the whole list.
     * @param limit The most entries.
     * @return The entries.
     */
    private static List<RelationshipEntry> getEntries(UUID accountUuid, boolean blockList, long after, int limit)
    {
        DatabaseTable table = blockList ? DatabaseTable.BLOCKS : DatabaseTable.GRANT_REVOCATIONS;
        return DatabaseConnection.query("SELECT entry FROM " + table.getTableName() + " WHERE account_uuid=? AND seq>? ORDER BY seq LIMIT ?", resultSet ->
                Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("entry"), RelationshipEntry.class), accountUuid, after, limit);
    }

    /**
     * Checks a trust grant one of this server's accounts issued. It must be signed by a session its log lists as
     * active, current, and not in its revocation list. Nothing about the grant is stored.
     *
     * @param grant The grant.
     * @return The outcome; a revoked grant carries the signed revocation.
     */
    public static GrantCheck check(TrustGrant grant)
    {
        if(grant == null || !grant.isWellFormed() || !ServerIdentity.isLocal(grant.grantor()))
        {
            return new GrantCheck(GrantStatus.INVALID, null);
        }

        AccountRow grantor = AccountManager.getAccountByUsername(grant.grantor().username());
        if(grantor == null || !grantor.isActive())
        {
            return new GrantCheck(GrantStatus.INVALID, null);
        }

        AccountState state = AccountLogManager.getState(grantor);
        long now = System.currentTimeMillis();
        String verified = Cryptography.hashHex(grant.tbs()) + "|" + (grant.signature() == null ? "" :
                HexFormat.of().formatHex(grant.signature())) + "|" + state.getSeq();
        if(VERIFIED.getIfPresent(verified) != null)
        {
            if(grant.expires() != 0 && grant.expires() <= now)
            {
                return new GrantCheck(GrantStatus.EXPIRED, null);
            }
        }
        else
        {
            GrantStatus status = grant.check(state, now, Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_CLOCK_SKEW));
            if(status != GrantStatus.VALID)
            {
                return new GrantCheck(status, null);
            }

            VERIFIED.put(verified, Boolean.TRUE);
        }

        if(!getLog(grantor, false).isRevoked(grant.grantUuid()))
        {
            return new GrantCheck(GrantStatus.VALID, null);
        }

        RelationshipEntry revocation = DatabaseConnection.queryOne("SELECT entry FROM grant_revocations WHERE account_uuid=? AND grant_uuid=?",
                resultSet -> Codec.decodeStored(Encoding.MSGPACK, resultSet.getBytes("entry"), RelationshipEntry.class), grantor.uuid(), grant.grantUuid());
        return new GrantCheck(GrantStatus.REVOKED, revocation);
    }

    /**
     * Returns whether an account revoked a grant or a reach pass, by its uuid.
     *
     * @param peer The account.
     * @param grantUuid The grant or pass.
     * @return True if its revocation list holds it.
     */
    public static boolean isRevoked(AccountRow peer, UUID grantUuid)
    {
        return getLog(peer, false).isRevoked(grantUuid);
    }

    /**
     * Returns the head of one of an account's lists, which a revocation of one of its sessions must name. Called under
     * the account's lock, which appends hold too.
     *
     * @param peer The account.
     * @param blockList The block list, or else the revocation list.
     * @return The head, null for an empty list.
     */
    public static RelationshipHead getHead(AccountRow peer, boolean blockList)
    {
        return getLog(peer, blockList).getHead();
    }

    /**
     * Returns whether two list heads are the same, both absent or naming the same entry.
     *
     * @param a One head.
     * @param b The other.
     * @return True if the same.
     */
    public static boolean sameHead(RelationshipHead a, RelationshipHead b)
    {
        return a == null ? b == null : b != null && a.seq() == b.seq() && a.time() == b.time() && Arrays.equals(a.hash(), b.hash());
    }

    /**
     * Returns an account's replayed list, cached.
     *
     * @param peer The account.
     * @param blockList True for the block list, false for the list of revoked grants.
     * @return The list.
     */
    private static RelationshipLog getLog(AccountRow peer, boolean blockList)
    {
        return LOGS.get(peer.uuid() + (blockList ? "/blocks" : "/revocations"), key ->
        {
            PeerAddress origin = AccountLogManager.getState(peer).getOrigin();
            RelationshipLog log = blockList ? RelationshipLog.blocks(origin) : RelationshipLog.revocations(origin);
            List<RelationshipEntry> entries = getEntries(peer.uuid(), blockList, -1, Integer.MAX_VALUE);
            return entries.isEmpty() ? log : log.apply(AccountLogManager.getState(peer), entries);
        });
    }
}
