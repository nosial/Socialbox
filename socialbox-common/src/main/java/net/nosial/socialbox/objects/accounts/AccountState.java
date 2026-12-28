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

package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class AccountState
{
    /**
     * What a verifier keeps of each entry, which is what deciding an override needs.
     *
     * @param hash The entry's hash.
     * @param time The entry's time.
     * @param type The entry's type.
     * @param recoveryKey The recovery key if it signed the entry, null if another key did.
     */
    public record Mark(byte[] hash, long time, AccountLogEntryType type, TypedKey recoveryKey)
    {
        /**
         * Returns whether the recovery key signed the entry.
         *
         * @return True if it did.
         */
        public boolean recovery()
        {
            return this.recoveryKey != null;
        }
    }

    /**
     * An address the account held, from the entry that gave it to the one before the next move.
     *
     * @param address The address.
     * @param fromSeq The first seq it held.
     */
    public record HeldAddress(PeerAddress address, long fromSeq)
    {
    }

    private final PeerAddress address;
    private final List<HeldAddress> addresses;
    private final TypedKey accountKey;
    private final TypedKey accountKexKey;
    private final TypedKey recoveryKey;
    private final Map<TypedKey, AccountSession> sessions;
    private final List<Generation> generations;
    private final List<Mark> marks;
    private final long time;

    private AccountState(PeerAddress address, List<HeldAddress> addresses, TypedKey accountKey, TypedKey accountKexKey, TypedKey recoveryKey,
                         Map<TypedKey, AccountSession> sessions, List<Generation> generations, List<Mark> marks, long time)
    {
        this.address = address;
        this.addresses = addresses;
        this.accountKey = accountKey;
        this.accountKexKey = accountKexKey;
        this.recoveryKey = recoveryKey;
        this.sessions = sessions;
        this.generations = generations;
        this.marks = marks;
        this.time = time;
    }

    /**
     * Returns the state of an empty log.
     *
     * @param address The address the log is fetched from. The genesis entry may name another, the account's origin,
     *                when the account moved; {@link #isKnownAddress} tells whether the log held it.
     * @return The state.
     */
    public static AccountState empty(PeerAddress address)
    {
        return new AccountState(address, List.of(), null, null, null, Map.of(), List.of(), List.of(), 0);
    }

    /**
     * Replays a whole log.
     *
     * @param address The account.
     * @param entries The entries, starting at seq 0.
     * @return The state.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID if any entry is invalid.
     */
    public static AccountState replay(PeerAddress address, List<AccountLogEntry> entries)
    {
        return empty(address).apply(entries);
    }

    /**
     * Applies entries in order.
     *
     * @param entries The entries that follow this state.
     * @return The new state.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID if any entry is invalid.
     */
    public AccountState apply(List<AccountLogEntry> entries)
    {
        AccountState state = this;
        for(AccountLogEntry entry : entries)
        {
            state = state.apply(entry);
        }

        return state;
    }

    /**
     * Verifies an entry against this state and applies it.
     *
     * @param entry The entry that follows this state.
     * @return The new state.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID if the entry does not validly follow this state.
     */
    public AccountState apply(AccountLogEntry entry)
    {
        boolean move = entry != null && entry.type() == AccountLogEntryType.MOVE;
        if(entry == null || !entry.isWellFormed() || entry.seq() != this.marks.size() ||
                entry.seq() >= ProtocolConstant.ACCOUNT_LOG_MAX_ENTRIES.getValue() ||
                (!this.isEmpty() && !move && !this.address.equals(entry.address())) ||
                (move && entry.address().domain().equals(this.address.domain())) ||
                !Arrays.equals(entry.prev(), this.isEmpty() ? new byte[0] : this.getHash()) || entry.time() < this.time ||
                entry.time() > System.currentTimeMillis() + ProtocolConstant.MAX_CLOCK_SKEW.getValue())
        {
            throw invalid("The entry is malformed or does not follow the log");
        }

        if(entry.seq() == 1 && entry.type() != AccountLogEntryType.RECOVERY_KEY_SET && !this.getOrigin().isBot())
        {
            throw invalid("The second entry of an account log sets the recovery key");
        }

        if(!this.isAllowedSigner(entry) || !entry.verifySignature())
        {
            throw invalid("The entry is not signed by a key allowed to sign it");
        }

        PeerAddress newAddress = this.address;
        List<HeldAddress> newAddresses = this.addresses;
        TypedKey newRecoveryKey = this.recoveryKey;
        TypedKey newAccountKey = this.accountKey;
        TypedKey newAccountKexKey = this.accountKexKey;
        Map<TypedKey, AccountSession> newSessions = new LinkedHashMap<>(this.sessions);
        List<Generation> newGenerations = this.generations;
        switch(entry.type())
        {
            case GENESIS ->
            {
                newAddress = entry.address();
                newAddresses = List.of(new HeldAddress(entry.address(), 0));
                newAccountKey = entry.key();
                newAccountKexKey = entry.kexKey();
            }
            case RECOVERY_KEY_SET ->
            {
                if(entry.key().equals(newAccountKey) || newSessions.containsKey(entry.key()))
                {
                    throw invalid("The recovery key is never the account key or a session key");
                }

                newRecoveryKey = entry.key();
            }
            case MOVE ->
            {
                if(this.addresses.stream().anyMatch(held -> held.address().equals(entry.address())))
                {
                    throw invalid("The account held that address before");
                }

                newAddress = entry.address();
                List<HeldAddress> extended = new ArrayList<>(this.addresses);
                extended.add(new HeldAddress(entry.address(), entry.seq()));
                newAddresses = Collections.unmodifiableList(extended);
            }
            case SESSION_ADD ->
            {
                if(newSessions.containsKey(entry.key()) || entry.key().equals(this.accountKey) || entry.key().equals(this.recoveryKey))
                {
                    throw invalid("The key is in use already");
                }

                newSessions.put(entry.key(), new AccountSession(entry.key(), entry.kexKey(), entry.time(), 0, SessionStatus.ACTIVE, null, null, false, null));
            }
            case SESSION_REVOKE ->
            {
                AccountSession session = newSessions.get(entry.key());
                if(session == null || !session.isActive())
                {
                    throw invalid("Only added sessions can be revoked, once");
                }

                newSessions.put(entry.key(), new AccountSession(session.signingKey(), session.kexKey(), session.added(), entry.time(),
                        SessionStatus.REVOKED, entry.blocksHead(), entry.revocationsHead(), entry.compromised(), entry.spaceHeads()));
            }
            case GENERATION ->
            {
                for(TypedKey member : entry.members())
                {
                    AccountSession session = newSessions.get(member);
                    if(session == null || !session.isActive())
                    {
                        throw invalid("A generation can only include active sessions");
                    }
                }

                if(this.generations.stream().anyMatch(generation -> generation.encryptionKey().equals(entry.key())))
                {
                    throw invalid("Every generation has a new encryption key");
                }

                int number = this.generations.size() + 1;
                int chainFrom = entry.chainFrom() == 0 ? number - 1 : (int) entry.chainFrom();
                if(chainFrom != number - 1 && (!entry.signer().equals(newAccountKey) || chainFrom < 1 || chainFrom >= number - 1 || !isLive(this.generations, chainFrom)))
                {
                    throw invalid("Only the account key chains a generation from an older live one");
                }

                List<Generation> extended = new ArrayList<>(this.generations);
                extended.add(new Generation(number, entry.key(), entry.rootCheck(), entry.members(), entry.signer(), entry.time(), chainFrom));
                newGenerations = Collections.unmodifiableList(extended);
            }
            case ACCOUNT_KEY_ROTATE ->
            {
                if(entry.key().equals(this.accountKey) || entry.key().equals(this.recoveryKey) || newSessions.containsKey(entry.key()))
                {
                    throw invalid("The new account key must be a new key");
                }

                newAccountKey = entry.key();
                newAccountKexKey = entry.kexKey();
            }
        }

        List<Mark> newMarks = new ArrayList<>(this.marks);
        newMarks.add(new Mark(entry.hash(), entry.time(), entry.type(), entry.signer().equals(this.recoveryKey) ? this.recoveryKey : null));
        return new AccountState(newAddress, newAddresses, newAccountKey, newAccountKexKey, newRecoveryKey, Collections.unmodifiableMap(newSessions),
                newGenerations, Collections.unmodifiableList(newMarks), entry.time());
    }

    /**
     * Returns whether the entry's signer may sign it: the account key for every entry, the recovery key for
     * {@code account_key_rotate}, {@code recovery_key_set} and {@code move}, and any active session for a generation.
     * The first entry signs itself.
     *
     * @param entry The entry.
     * @return True if the signer is allowed.
     */
    private boolean isAllowedSigner(AccountLogEntry entry)
    {
        if(this.isEmpty())
        {
            return entry.type() == AccountLogEntryType.GENESIS;
        }

        if(entry.signer().equals(this.accountKey))
        {
            return true;
        }

        if(entry.signer().equals(this.recoveryKey))
        {
            return entry.type() == AccountLogEntryType.ACCOUNT_KEY_ROTATE || entry.type() == AccountLogEntryType.RECOVERY_KEY_SET ||
                    entry.type() == AccountLogEntryType.MOVE;
        }

        AccountSession session = this.sessions.get(entry.signer());
        return entry.type() == AccountLogEntryType.GENERATION && session != null && session.isActive() &&
                entry.seq() < ProtocolConstant.ACCOUNT_LOG_MAX_ENTRIES.getValue() - ProtocolConstant.ACCOUNT_LOG_RESERVED.getValue();
    }

    /**
     * Returns whether this log extends a pinned head: it reaches the pinned position with the pinned hash.
     *
     * @param seq The pinned seq.
     * @param hash The pinned hash.
     * @return True if the pin is part of this log.
     */
    public boolean extendsHead(long seq, byte[] hash)
    {
        return seq >= 0 && seq < this.marks.size() && Arrays.equals(this.marks.get((int) seq).hash(), hash);
    }

    /**
     * Returns what a verifier keeps of every entry, in order.
     *
     * @return The marks.
     */
    public List<Mark> getMarks()
    {
        return this.marks;
    }

    /**
     * Returns the account's identity, which never changes: {@code H(label("SB account-id") || lp(hash(genesis)))}.
     *
     * @return The account id, null for an empty log.
     */
    public byte[] getAccountId()
    {
        return this.isEmpty() ? null : accountId(this.marks.getFirst().hash());
    }

    /**
     * Returns the safety code people compare to verify the account. It stays the same when the account changes its key or moves.
     *
     * @return The code.
     */
    public String getSafetyCode()
    {
        return Cryptography.safetyCode("sb:" + Totp.base32Encode(this.getAccountId()).toLowerCase(Locale.ROOT));
    }

    /**
     * Returns when the account was created: the time of its genesis entry. Anything given to its address before then
     * was given to another account and does not apply to this one.
     *
     * @return The time (ms), 0 for an empty log.
     */
    public long getGenesisTime()
    {
        return this.isEmpty() ? 0 : this.marks.getFirst().time();
    }

    /**
     * Computes an account id from the hash of its genesis entry.
     *
     * @param genesisHash The genesis entry's hash.
     * @return The account id.
     */
    public static byte[] accountId(byte[] genesisHash)
    {
        return Cryptography.hash(LpWriter.label(DomainLabel.ACCOUNT_ID).lp(genesisHash).toByteArray());
    }

    /**
     * Returns the address the account was created with, which every key derived from its identity binds.
     *
     * @return The origin, the fetched address for an empty log.
     */
    public PeerAddress getOrigin()
    {
        return this.addresses.isEmpty() ? this.address : this.addresses.getFirst().address();
    }

    /**
     * Returns every address the account held, oldest first.
     *
     * @return The address history.
     */
    public List<HeldAddress> getAddresses()
    {
        return this.addresses;
    }

    /**
     * Returns whether the account held an address at some point.
     *
     * @param address The address.
     * @return True if the log gave it the address.
     */
    public boolean isKnownAddress(PeerAddress address)
    {
        return this.addresses.stream().anyMatch(held -> held.address().equals(address));
    }

    /**
     * Returns the address the account held when an entry was appended, which signatures made then name.
     *
     * @param seq The seq.
     * @return The address, null if the log has no such entry.
     */
    public PeerAddress getAddressAt(long seq)
    {
        PeerAddress held = null;
        for(HeldAddress address : this.addresses)
        {
            if(address.fromSeq() <= seq)
            {
                held = address.address();
            }
        }

        return seq < this.marks.size() ? held : null;
    }

    /**
     * Returns whether the account moved away from its origin.
     *
     * @return True after a {@code move}.
     */
    public boolean hasMoved()
    {
        return this.addresses.size() > 1;
    }

    /**
     * Returns the recovery key.
     *
     * @return The key, null if none is set.
     */
    public TypedKey getRecoveryKey()
    {
        return this.recoveryKey;
    }

    /**
     * Returns the status of a session.
     *
     * @param signingKey The session's signing key.
     * @return ACTIVE or REVOKED, NOT_FOUND if the log never added it.
     */
    public SessionStatus getSessionStatus(TypedKey signingKey)
    {
        AccountSession session = signingKey == null ? null : this.sessions.get(signingKey);
        return session == null ? SessionStatus.NOT_FOUND : session.status();
    }

    /**
     * Returns a session.
     *
     * @param signingKey The session's signing key.
     * @return The session, null if the log never added it.
     */
    public AccountSession getSession(TypedKey signingKey)
    {
        return signingKey == null ? null : this.sessions.get(signingKey);
    }

    /**
     * Returns every session the log added, in order.
     *
     * @return The sessions.
     */
    public List<AccountSession> getSessions()
    {
        return List.copyOf(this.sessions.values());
    }

    /**
     * Returns the sessions that are active.
     *
     * @return The active sessions, in the order they were added.
     */
    public List<AccountSession> getActiveSessions()
    {
        return this.sessions.values().stream().filter(AccountSession::isActive).toList();
    }

    /**
     * Returns the number of sessions that are active.
     *
     * @return The count.
     */
    public long countActiveSessions()
    {
        return this.sessions.values().stream().filter(AccountSession::isActive).count();
    }

    /**
     * Returns the account's current address, the last {@code move}'s or the origin.
     *
     * @return The address.
     */
    public PeerAddress getAddress()
    {
        return this.address;
    }

    /**
     * Returns the current account key.
     *
     * @return The key, null for an empty log.
     */
    public TypedKey getAccountKey()
    {
        return this.accountKey;
    }

    /**
     * Returns the current account kex key, which key boxes for the identity file are sealed to.
     *
     * @return The key, null for an empty log.
     */
    public TypedKey getAccountKexKey()
    {
        return this.accountKexKey;
    }

    /**
     * Returns the root secret generations, oldest first.
     *
     * @return The generations.
     */
    public List<Generation> getGenerations()
    {
        return this.generations;
    }

    /**
     * Returns when a generation was replaced by the next one.
     *
     * @param number The generation.
     * @return The time (ms), {@link Long#MAX_VALUE} for the newest one, 0 for one the log does not list.
     */
    public long getReplaced(long number)
    {
        if(number < 1 || number > this.generations.size())
        {
            return 0;
        }

        return number == this.generations.size() ? Long.MAX_VALUE : this.generations.get((int) number).time();
    }

    /**
     * Returns the current generation.
     *
     * @return The newest generation, null if none was started.
     */
    public Generation getCurrentGeneration()
    {
        return this.generations.isEmpty() ? null : this.generations.getLast();
    }

    /**
     * Returns a generation by number.
     *
     * @param number The generation number, starting at 1.
     * @return The generation, null if there is no such generation.
     */
    public Generation getGeneration(long number)
    {
        return number < 1 || number > this.generations.size() ? null : this.generations.get((int) (number - 1));
    }

    /**
     * Returns whether a generation still counts, which it does unless a newer generation's chain steps over it. Nothing
     * seals under a void generation again, and its secret is never unwound.
     *
     * @param number The generation number.
     * @return True if it is on the chain from the newest generation.
     */
    public boolean isLive(long number)
    {
        return isLive(this.generations, number);
    }

    /**
     * Determines whether the specified generation is still live. A generation is considered
     * live if it is part of the chain from the newest generation and has not been stepped over.
     *
     * @param generations The list of root secret generations, ordered from oldest to newest.
     * @param number The generation number to check for liveness, starting at 1.
     * @return True if the specified generation is live, false otherwise.
     */
    private static boolean isLive(List<Generation> generations, long number)
    {
        long current = generations.size();
        while(current > number)
        {
            current = generations.get((int) (current - 1)).chainFrom();
        }

        return current == number && number >= 1;
    }

    /**
     * Returns whether the log is empty.
     *
     * @return True if no entry was applied.
     */
    public boolean isEmpty()
    {
        return this.marks.isEmpty();
    }

    /**
     * Returns the seq of the head.
     *
     * @return The seq of the last entry, -1 for an empty log.
     */
    public long getSeq()
    {
        return this.marks.size() - 1L;
    }

    /**
     * Returns the hash of the head.
     *
     * @return The hash of the last entry, empty for an empty log.
     */
    public byte[] getHash()
    {
        return this.isEmpty() ? new byte[0] : this.marks.getLast().hash().clone();
    }

    /**
     * Returns the head of the log.
     *
     * @return The head.
     */
    public AccountLogHead getHead()
    {
        return new AccountLogHead(this.getSeq(), this.getHash());
    }

    /**
     * Returns the time of the last entry.
     *
     * @return The time (ms), 0 for an empty log.
     */
    public long getTime()
    {
        return this.time;
    }

    private static VerificationException invalid(String message)
    {
        return new VerificationException(VerificationException.Reason.LOG_INVALID, message);
    }
}
