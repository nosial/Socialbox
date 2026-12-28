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

package net.nosial.socialbox.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.contacts.RelationshipEntryType;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.RelationshipEntry;
import net.nosial.socialbox.objects.contacts.RelationshipHead;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

public final class RelationshipLog
{
    private final PeerAddress address;
    private final boolean blockList;
    private final List<byte[]> hashes = new ArrayList<>();
    private final Set<String> current = new LinkedHashSet<>();
    private final long base;
    private long time;

    /**
     * Creates an empty relationship log for the specified account and list type.
     *
     * @param address The account address.
     * @param blockList Whether this log is the block list, otherwise the grant revocation list.
     */
    private RelationshipLog(PeerAddress address, boolean blockList)
    {
        this(address, blockList, 0);
    }

    /**
     * Creates an empty relationship log for the specified account, list type, and base position.
     *
     * @param address The account address.
     * @param blockList Whether this log is the block list, otherwise the grant revocation list.
     * @param base The base position from which this log starts.
     */
    private RelationshipLog(PeerAddress address, boolean blockList, long base)
    {
        this.address = address;
        this.blockList = blockList;
        this.base = base;
    }

    /**
     * Resumes a list at a head its devices pinned, for checking cheaply that the list a server serves still holds the
     * pinned entry and that what follows it extends it validly. The entry at the head is verified like any other
     * (except that what came before it is not known). Such a list knows only the chain from the head on, and only the
     * blocked tags or revoked grants of those entries ({@link #isPartial()}), {@link #isBlocked} and
     * {@link #isRevoked} answer fully only for a list replayed from the start.
     *
     * @param address The account.
     * @param blockList Whether it is the block list (otherwise the revocation list).
     * @param state The account's verified state.
     * @param pin The pinned head.
     * @param entry The entry the list serves at the pinned position.
     * @return The list, at the pinned head.
     * @throws VerificationException With INTEGRITY if the entry is not the pinned one, or not validly signed.
     */
    public static RelationshipLog resume(PeerAddress address, boolean blockList, AccountState state, RelationshipHead pin, RelationshipEntry entry)
    {
        if(pin == null || pin.seq() < 0 || entry == null || entry.seq() != pin.seq() || !Arrays.equals(entry.hash(), pin.hash()))
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, String.format("The %s of %s does not reach the head seen before",
                    blockList ? "block list" : "revocation list", address));
        }

        if(!entry.isWellFormed() || !address.equals(entry.address()) || entry.type().isBlockList() != blockList)
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, String.format("The %s of %s is broken at entry %d",
                    blockList ? "block list" : "revocation list", address, pin.seq()));
        }

        RelationshipLog log = new RelationshipLog(address, blockList, pin.seq());
        log.requireSigned(state, entry);

        if(entry.type() == RelationshipEntryType.UNBLOCK)
        {
            log.current.remove(keyOf(entry));
        }
        else
        {
            log.current.add(keyOf(entry));
        }

        log.hashes.add(entry.hash());
        log.time = entry.time();
        return log;
    }

    /**
     * Returns whether this list was resumed at a pinned head ({@link #resume}), so it knows only the chain from there.
     *
     * @return True if partial.
     */
    public boolean isPartial()
    {
        return this.base > 0;
    }

    /**
     * Returns an empty block list.
     *
     * @param address The account.
     * @return The list.
     */
    public static RelationshipLog blocks(PeerAddress address)
    {
        return new RelationshipLog(address, true);
    }

    /**
     * Returns an empty grant revocation list.
     *
     * @param address The account.
     * @return The list.
     */
    public static RelationshipLog revocations(PeerAddress address)
    {
        return new RelationshipLog(address, false);
    }

    /**
     * Blinds an address under an account's block salt, {@code HMAC(salt, lowercase(address))}.
     *
     * @param salt The account's block salt.
     * @param blocked The address.
     * @return The tag.
     */
    public static byte[] tag(byte[] salt, PeerAddress blocked)
    {
        return Cryptography.hmac(salt, blocked.toString().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Verifies and applies entries in order. Not atomic: when an entry fails, those before it stay applied, so a
     * caller that catches the failure discards this list rather than reuse it.
     *
     * @param state The account's verified state, which lists every session that signed.
     * @param entries The entries that follow this list.
     * @return This list.
     * @throws VerificationException With INTEGRITY if an entry does not validly follow the list.
     */
    public RelationshipLog apply(AccountState state, List<RelationshipEntry> entries)
    {
        for(RelationshipEntry entry : entries)
        {
            this.apply(state, entry);
        }

        return this;
    }

    /**
     * Verifies an entry against this list and applies it.
     *
     * @param state The account's verified state.
     * @param entry The entry that follows this list.
     * @return This list.
     * @throws VerificationException With INTEGRITY if the entry does not validly follow the list.
     */
    public synchronized RelationshipLog apply(AccountState state, RelationshipEntry entry)
    {
        this.requireFollows(state, entry);
        String key = keyOf(entry);
        switch(entry.type())
        {
            case BLOCK -> this.current.add(key);
            case UNBLOCK -> this.current.remove(key);
            case REVOKE -> this.current.add(key);
        }

        this.hashes.add(entry.hash());
        this.time = entry.time();
        return this;
    }

    /**
     * Checks that an entry validly follows this list without applying it.
     *
     * @param state The account's verified state.
     * @param entry The entry.
     * @throws VerificationException With INTEGRITY otherwise.
     */
    public synchronized void requireFollows(AccountState state, RelationshipEntry entry)
    {
        if(entry == null || !entry.isWellFormed() || !this.address.equals(entry.address()) || entry.type().isBlockList() != this.blockList ||
                entry.seq() != this.base + this.hashes.size() || !Arrays.equals(entry.prev(), this.hashes.isEmpty() ? new byte[0] : this.hashes.getLast()) ||
                entry.time() < this.time)
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, String.format("The %s of %s is broken at entry %d",
                    this.blockList ? "block list" : "revocation list", this.address, this.base + this.hashes.size()));
        }

        this.requireSigned(state, entry);
        if(entry.type() == RelationshipEntryType.REVOKE && this.current.contains(keyOf(entry)))
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, "A grant is revoked once");
        }
    }

    /**
     * Requires the relationship entry to be signed by an active session of this log's account at the entry time.
     *
     * @param state The verified account state containing the signing sessions.
     * @param entry The relationship entry whose signer and signature are verified.
     * @throws VerificationException With INTEGRITY if the account state does not match this log, the signer is not an
     * active session at the entry time, or the entry signature is invalid.
     */
    private void requireSigned(AccountState state, RelationshipEntry entry)
    {
        AccountSession session = state == null || !this.address.equals(state.getOrigin()) ? null : state.getSession(entry.signer());
        if(session == null || session.added() > entry.time() || !isWithinRevocation(session, entry) || !entry.verifySignature())
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, String.format("Entry %d of the %s of %s is not signed by one of its sessions",
                    entry.seq(), this.blockList ? "block list" : "revocation list", this.address));
        }

        // Each revocation fixed the list as it stood then: a list that differs at that position was rewritten
        for(AccountSession revoked : state.getSessions())
        {
            RelationshipHead head = this.blockList ? revoked.blocksHead() : revoked.revocationsHead();
            if(head != null && head.seq() == entry.seq() && !Arrays.equals(head.hash(), entry.hash()))
            {
                throw new VerificationException(VerificationException.Reason.INTEGRITY, String.format("The %s of %s differs at entry %d from the one a " +
                        "session revocation named", this.blockList ? "block list" : "revocation list", this.address, entry.seq()));
            }
        }
    }

    /**
     * Returns whether a session may have signed an entry: an active session any, a revoked one only entries up to the
     * list head its revocation named (signed by the account key, and checked against the list by its server under the
     * same lock as appends), so a revoked key cannot add entries later, whatever time it signs.
     *
     * @param session The signing session.
     * @param entry The entry.
     * @return True if the entry lies within what the session could sign.
     */
    public static boolean isWithinRevocation(AccountSession session, RelationshipEntry entry)
    {
        if(session.isActive())
        {
            return true;
        }

        RelationshipHead head = entry.type().isBlockList() ? session.blocksHead() : session.revocationsHead();
        return head != null && entry.seq() <= head.seq();
    }

    /**
     * Requires this list to reach a pinned head with the pinned hash.
     *
     * @param pin The head the account's devices saw, null for none.
     * @throws VerificationException With INTEGRITY if the list was cut short or rewritten.
     */
    public synchronized void requireExtends(RelationshipHead pin)
    {
        if(pin != null && (pin.seq() < this.base || pin.seq() >= this.base + this.hashes.size() ||
                !Arrays.equals(this.hashes.get((int) (pin.seq() - this.base)), pin.hash())))
        {
            throw new VerificationException(VerificationException.Reason.INTEGRITY, String.format("The %s of %s does not reach the head seen before",
                    this.blockList ? "block list" : "revocation list", this.address));
        }
    }

    /**
     * Returns the head.
     *
     * @return The head, null for an empty list.
     */
    public synchronized RelationshipHead getHead()
    {
        return this.hashes.isEmpty() ? null : new RelationshipHead(this.base + this.hashes.size() - 1, this.hashes.getLast(), this.time);
    }

    /**
     * Returns the position of the newest entry.
     *
     * @return The position, -1 for an empty list.
     */
    public synchronized long getSeq()
    {
        return this.base + this.hashes.size() - 1;
    }

    /**
     * Returns whether a tag is blocked.
     *
     * @param tag The tag.
     * @return True if blocked.
     */
    public synchronized boolean isBlocked(byte[] tag)
    {
        return this.blockList && tag != null && this.current.contains(HexFormat.of().formatHex(tag));
    }

    /**
     * Returns whether a grant is revoked.
     *
     * @param grantUuid The grant.
     * @return True if revoked.
     */
    public synchronized boolean isRevoked(UUID grantUuid)
    {
        return !this.blockList && grantUuid != null && this.current.contains(grantUuid.toString());
    }

    /**
     * Returns the account.
     *
     * @return The address.
     */
    public PeerAddress getAddress()
    {
        return this.address;
    }

    /**
     * Returns the lookup key represented by a relationship entry.
     *
     * @param entry The relationship entry.
     * @return The hexadecimal tag for a block-list entry, or the grant UUID string for a revocation entry.
     */
    private static String keyOf(RelationshipEntry entry)
    {
        return entry.type().isBlockList() ? HexFormat.of().formatHex(entry.tag()) : entry.grantUuid().toString();
    }
}
