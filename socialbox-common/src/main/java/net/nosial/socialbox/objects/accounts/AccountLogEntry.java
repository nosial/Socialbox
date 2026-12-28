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
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.HashSet;
import java.util.List;

/**
 * One entry of an account log: the append-only, hash-chained record of an account's keys, sessions and root secret
 * generations. Entries are signed by the account key current at that point, except {@code generation} entries, which
 * any active session may sign. Servers store and serve entries but cannot write one. (see {@link AccountLogEntryType}).
 *
 * @param address The account.
 * @param seq The position in the log, starting at 0.
 * @param prev The hash of the previous entry, empty for the first one.
 * @param type The entry type.
 * @param key The key the entry is about: the account key, a session signing key or the encryption key.
 * @param kexKey The account kex key of a {@code genesis} or {@code account_key_rotate}, or the session's kex key of a
 *               {@code session_add}; otherwise null.
 * @param members The signing keys of the sessions a {@code generation} includes; otherwise empty.
 * @param blocksHead The account's block list head when a {@code session_revoke} was signed, null for an empty list and
 *                   for every other type: entries the revoked session signed are valid only up to it.
 * @param revocationsHead The grant revocation list head likewise.
 * @param chainFrom The generation whose root secret a {@code generation}'s link seals, 0 for the one before it. Only the account
 *                  key names an older one, to step over generations that do not open. 0 for every other type.
 * @param rootCheck What shows a root secret to be the one of a {@code generation} ({@link SyncCryptography#rootCheck}), empty for every
 *                  other type. The secret has 256 random bits, so this tells nobody anything about it.
 * @param compromised Whether a {@code session_revoke} revokes a session the user believes was taken. Its signatures then
 *                    count only for devices that stored them before they learned of the revocation. A retired session's
 *                    count when dated at or before the revocation. False for every other type.
 * @param spaceHeads The space log heads the revocation of a compromised session vouches for ({@link SpaceCryptography#logHead}). What the
 *                   session signed in a space's log counts up to the head named here. Empty for every other entry.
 * @param time When the entry was signed (ms); never goes backwards.
 * @param signer The key that signed the entry.
 * @param signature The signature.
 */
public record AccountLogEntry(PeerAddress address, long seq, byte[] prev, AccountLogEntryType type, TypedKey key, TypedKey kexKey,
                              List<TypedKey> members, RelationshipHead blocksHead, RelationshipHead revocationsHead, long chainFrom,
                              byte[] rootCheck, boolean compromised, List<byte[]> spaceHeads, long time, TypedKey signer, byte[] signature) implements SignedInterface
{
    public static final int MAX_MEMBERS = 256;
    public static final int MAX_SPACE_HEADS = 1_024;

    /**
     * Normalizes missing lists and a missing root check to empty ones.
     */
    public AccountLogEntry
    {
        members = members == null ? List.of() : List.copyOf(members);
        rootCheck = rootCheck == null ? new byte[0] : rootCheck;
        spaceHeads = spaceHeads == null ? List.of() : List.copyOf(spaceHeads);
    }

    /**
     * Creates and signs an entry that follows the given state.
     *
     * @param head The state of the log so far, null for the first entry.
     * @param address The account.
     * @param type The entry type.
     * @param key The key the entry is about.
     * @param kexKey The kex key, null unless {@code genesis}, {@code session_add} or {@code account_key_rotate}.
     * @param members The included sessions, null unless {@code generation}.
     * @param signerKeyPair The account key pair, the recovery key pair, or an active session's key pair for a
     *                      {@code generation}.
     * @return The signed entry.
     */
    public static AccountLogEntry create(AccountState head, PeerAddress address, AccountLogEntryType type, TypedKey key, TypedKey kexKey,
                                         List<TypedKey> members, SigningKeyPair signerKeyPair)
    {
        return create(head, address, type, key, kexKey, members, null, null, 0, signerKeyPair);
    }

    /**
     * Creates and signs an entry that follows the given state, with the relationship list heads a
     * {@code session_revoke} carries.
     *
     * @param head The state of the log so far, null for the first entry.
     * @param address The account.
     * @param type The entry type.
     * @param key The key the entry is about.
     * @param kexKey The kex key, null unless {@code genesis}, {@code session_add} or {@code account_key_rotate}.
     * @param members The included sessions, null unless {@code generation}.
     * @param blocksHead The block list head, for a {@code session_revoke}; null for an empty list.
     * @param revocationsHead The grant revocation list head, for a {@code session_revoke}; null for an empty list.
     * @param chainFrom The generation the link seals, for a {@code generation} that steps over broken ones; 0 otherwise.
     * @param signerKeyPair The account key pair, or an active session's key pair for a {@code generation}.
     * @return The signed entry.
     */
    public static AccountLogEntry create(AccountState head, PeerAddress address, AccountLogEntryType type, TypedKey key, TypedKey kexKey,
                                         List<TypedKey> members, RelationshipHead blocksHead, RelationshipHead revocationsHead,
                                         long chainFrom, SigningKeyPair signerKeyPair)
    {
        return create(head, address, type, key, kexKey, members, blocksHead, revocationsHead, chainFrom, false, signerKeyPair);
    }

    /**
     * Creates and signs an entry that follows the given state, saying whether a {@code session_revoke} revokes a
     * compromised session.
     *
     * @param head The state of the log so far, null for the first entry.
     * @param address The account.
     * @param type The entry type.
     * @param key The key the entry is about.
     * @param kexKey The kex key, null unless {@code genesis}, {@code session_add} or {@code account_key_rotate}.
     * @param members The included sessions, null unless {@code generation}.
     * @param blocksHead The block list head, for a {@code session_revoke}; null for an empty list.
     * @param revocationsHead The grant revocation list head, for a {@code session_revoke}; null for an empty list.
     * @param chainFrom The generation the link seals, for a {@code generation} that steps over broken ones; 0 otherwise.
     * @param compromised Whether a {@code session_revoke} revokes a compromised session; false otherwise.
     * @param signerKeyPair The account key pair, or an active session's key pair for a {@code generation}.
     * @return The signed entry.
     */
    public static AccountLogEntry create(AccountState head, PeerAddress address, AccountLogEntryType type, TypedKey key, TypedKey kexKey,
                                         List<TypedKey> members, RelationshipHead blocksHead, RelationshipHead revocationsHead,
                                         long chainFrom, boolean compromised, SigningKeyPair signerKeyPair)
    {
        return create(head, address, type, key, kexKey, members, blocksHead, revocationsHead, chainFrom, null, compromised, null, signerKeyPair);
    }

    /**
     * Creates and signs the revocation of a compromised session.
     *
     * @param head The state of the log so far.
     * @param address The account.
     * @param sessionKey The session's signing key.
     * @param blocksHead The block list head, null for an empty list.
     * @param revocationsHead The grant revocation list head, null for an empty list.
     * @param spaceHeads The space log heads it vouches for.
     * @param signerKeyPair The account key pair.
     * @return The signed entry.
     */
    public static AccountLogEntry revokeCompromised(AccountState head, PeerAddress address, TypedKey sessionKey, RelationshipHead blocksHead,
                                                    RelationshipHead revocationsHead, List<byte[]> spaceHeads, SigningKeyPair signerKeyPair)
    {
        return create(head, address, AccountLogEntryType.SESSION_REVOKE, sessionKey, null, null, blocksHead, revocationsHead, 0, null, true, spaceHeads, signerKeyPair);
    }

    /**
     * Creates and signs a {@code generation} that follows the given state.
     *
     * @param head The state of the log so far.
     * @param address The account.
     * @param encryptionKey The generation's encryption key.
     * @param rootCheck What shows its root secret to be genuine.
     * @param members The included sessions.
     * @param chainFrom The generation the link seals, 0 for the one before.
     * @param signerKeyPair The account key pair, or an active session's key pair.
     * @return The signed entry.
     */
    public static AccountLogEntry generation(AccountState head, PeerAddress address, TypedKey encryptionKey, byte[] rootCheck, List<TypedKey> members,
                                             long chainFrom, SigningKeyPair signerKeyPair)
    {
        return create(head, address, AccountLogEntryType.GENERATION, encryptionKey, null, members, null, null, chainFrom, rootCheck, false, null, signerKeyPair);
    }

    private static AccountLogEntry create(AccountState head, PeerAddress address, AccountLogEntryType type, TypedKey key, TypedKey kexKey,
                                          List<TypedKey> members, RelationshipHead blocksHead, RelationshipHead revocationsHead,
                                          long chainFrom, byte[] rootCheck, boolean compromised, List<byte[]> spaceHeads, SigningKeyPair signerKeyPair)
    {
        long seq = head == null || head.isEmpty() ? 0 : head.getSeq() + 1;
        byte[] prev = head == null || head.isEmpty() ? new byte[0] : head.getHash();
        long time = Math.max(System.currentTimeMillis(), head == null ? 0 : head.getTime());
        AccountLogEntry unsigned = new AccountLogEntry(address, seq, prev, type, key, kexKey, members, blocksHead, revocationsHead, chainFrom, rootCheck, compromised, spaceHeads, time,
                signerKeyPair.publicKey(), new byte[0]);
        return new AccountLogEntry(address, seq, prev, type, key, kexKey, members, blocksHead, revocationsHead, chainFrom, rootCheck, compromised, spaceHeads, time,
                signerKeyPair.publicKey(), signerKeyPair.sign(unsigned.tbs()));
    }

    /**
     * Creates a {@code move} to another address, signed by the account key or the recovery key.
     *
     * @param head The state of the log so far.
     * @param newAddress The address on the new server.
     * @param signerKeyPair The account key pair or the recovery key pair.
     * @return The signed entry.
     */
    public static AccountLogEntry move(AccountState head, PeerAddress newAddress, SigningKeyPair signerKeyPair)
    {
        return create(head, newAddress, AccountLogEntryType.MOVE, null, null, null, signerKeyPair);
    }

    /**
     * Creates the first entry of a new account's log.
     *
     * @param address The account.
     * @param accountKeyPair The account key pair.
     * @param accountKexKey The account kex public key derived from the account key.
     * @return The signed entry.
     */
    public static AccountLogEntry genesis(PeerAddress address, SigningKeyPair accountKeyPair, TypedKey accountKexKey)
    {
        return create(null, address, AccountLogEntryType.GENESIS, accountKeyPair.publicKey(), accountKexKey, null, accountKeyPair);
    }

    @Override
    public byte[] tbs()
    {
        LpWriter writer = LpWriter.label(DomainLabel.ACCOUNT_LOG_ENTRY)
                .str(this.address)
                .integer(this.seq)
                .lp(this.prev)
                .str(this.type)
                .key(this.key)
                .key(this.kexKey)
                .integer(this.members.size());
        for(TypedKey member : this.members)
        {
            writer.key(member);
        }

        writeHead(writer, this.blocksHead);
        writeHead(writer, this.revocationsHead);
        writer.integer(this.chainFrom).lp(this.rootCheck).bool(this.compromised).integer(this.spaceHeads.size());
        this.spaceHeads.forEach(writer::lp);
        return writer.integer(this.time).key(this.signer).toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        boolean keyless = this.type == AccountLogEntryType.MOVE;
        if(this.address == null || this.address.isHost() || this.type == null || (this.key == null && !keyless) || this.seq < 0 || this.prev == null ||
                (this.seq == 0) != (this.prev.length == 0) || (this.seq > 0 && this.prev.length != Cryptography.HASH_LENGTH) ||
                this.signer == null || !this.signer.isAlgorithm(Algorithm.ML_DSA_65))
        {
            return false;
        }

        boolean generation = this.type == AccountLogEntryType.GENERATION;
        if(this.chainFrom < 0 || (!generation && this.chainFrom != 0) || this.rootCheck.length != (generation ? Cryptography.HASH_LENGTH : 0))
        {
            return false;
        }

        if(generation == this.members.isEmpty() || this.members.size() > MAX_MEMBERS ||
                this.members.stream().anyMatch(member -> member == null || !member.isAlgorithm(Algorithm.ML_DSA_65)) ||
                new HashSet<>(this.members).size() != this.members.size())
        {
            return false;
        }

        boolean revoke = this.type == AccountLogEntryType.SESSION_REVOKE;
        if((!revoke && (this.blocksHead != null || this.revocationsHead != null || this.compromised)) || !isValidHead(this.blocksHead) || !isValidHead(this.revocationsHead))
        {
            return false;
        }

        if((!this.compromised && !this.spaceHeads.isEmpty()) || this.spaceHeads.size() > MAX_SPACE_HEADS ||
                this.spaceHeads.stream().anyMatch(head -> head == null || head.length != Cryptography.HASH_LENGTH))
        {
            return false;
        }

        boolean hasKex = this.type == AccountLogEntryType.GENESIS || this.type == AccountLogEntryType.SESSION_ADD || this.type == AccountLogEntryType.ACCOUNT_KEY_ROTATE;
        if(hasKex == (this.kexKey == null) || (hasKex && !this.kexKey.isAlgorithm(Algorithm.X25519_MLKEM768)))
        {
            return false;
        }

        return switch(this.type)
        {
            case GENESIS -> this.seq == 0 && this.key.equals(this.signer) && this.key.isAlgorithm(Algorithm.ML_DSA_65);
            case SESSION_ADD, SESSION_REVOKE, ACCOUNT_KEY_ROTATE -> this.seq > 0 && this.key.isAlgorithm(Algorithm.ML_DSA_65);
            case GENERATION -> this.seq > 0 && this.key.isAlgorithm(Algorithm.X25519_MLKEM768);
            case RECOVERY_KEY_SET -> this.seq > 0 && this.key.isAlgorithm(Algorithm.ML_DSA_65);
            case MOVE -> this.seq > 0 && this.key == null;
        };
    }

    /**
     * Writes a relationship list head to the given length-prefixed writer.
     *
     * @param writer The writer to receive the encoded head fields.
     * @param head The relationship list head to write, or null to write an empty head marker.
     */
    private static void writeHead(LpWriter writer, RelationshipHead head)
    {
        writer.integer(head == null ? -1 : head.seq()).lp(head == null ? new byte[0] : head.hash()).integer(head == null ? 0 : head.time());
    }

    /**
     * Checks whether a relationship list head is absent or contains a non-negative sequence number, a non-null hash of the
     * expected cryptographic hash length, and a positive timestamp.
     *
     * @param head The relationship list head to validate, or null when no head is present.
     * @return true if the head is null or well formed; false otherwise.
     */
    private static boolean isValidHead(RelationshipHead head)
    {
        return head == null || (head.seq() >= 0 && head.hash() != null && head.hash().length == Cryptography.HASH_LENGTH && head.time() > 0);
    }
}
