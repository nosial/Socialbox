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

package net.nosial.socialbox.objects.contacts;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.contacts.RelationshipEntryType;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * One entry of an account's block list or grant revocation list: signed by one of the account's sessions
 * and chained to the entry before it, so the server that stores the lists can neither write, change, reorder nor
 * silently drop an entry without the account's devices noticing. Neither list names anybody: a block carries a tag
 * (an HMAC of the blocked address under a key only the account's server holds) and a revocation an opaque grant id.
 *
 * @param address The account the list belongs to.
 * @param seq The position in the list, from 0.
 * @param prev The hash of the entry before, empty for the first.
 * @param type What the entry does.
 * @param tag The blinded address, for block and unblock; null for a revocation.
 * @param grantUuid The revoked grant, for a revocation; null otherwise.
 * @param time When it was signed (ms), never before the entry before it.
 * @param signer The signing key of the session that signed it.
 * @param signature The signature.
 */
public record RelationshipEntry(PeerAddress address, long seq, byte[] prev, RelationshipEntryType type, byte[] tag, UUID grantUuid, long time, TypedKey signer, byte[] signature) implements SignedInterface
{
    public static final int TAG_LENGTH = Cryptography.HASH_LENGTH;

    /**
     * Signs an entry following a head.
     *
     * @param address The account.
     * @param head The list's head, null for an empty list.
     * @param type What the entry does.
     * @param tag The tag, for block and unblock.
     * @param grantUuid The grant, for a revocation.
     * @param sessionKeyPair The signing session's key pair.
     * @return The entry.
     */
    public static RelationshipEntry create(PeerAddress address, RelationshipHead head, RelationshipEntryType type, byte[] tag, UUID grantUuid, SigningKeyPair sessionKeyPair)
    {
        long seq = head == null ? 0 : head.seq() + 1;
        byte[] prev = head == null ? new byte[0] : head.hash();
        long time = Math.max(System.currentTimeMillis(), head == null ? 0 : head.time());
        RelationshipEntry unsigned = new RelationshipEntry(address, seq, prev, type, tag, grantUuid, time, sessionKeyPair.publicKey(), new byte[0]);
        return new RelationshipEntry(address, seq, prev, type, tag, grantUuid, time, sessionKeyPair.publicKey(), sessionKeyPair.sign(unsigned.tbs()));
    }

    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.RELATIONSHIP_ENTRY)
                .str(this.address)
                .integer(this.seq)
                .lp(this.prev)
                .str(this.type)
                .lp(this.tag == null ? new byte[0] : this.tag)
                .lp(this.grantUuid == null ? new byte[0] : Uuids.bytes(this.grantUuid))
                .integer(this.time)
                .key(this.signer)
                .toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        if(this.address == null || this.address.isHost() || this.type == null || this.seq < 0 || this.prev == null || this.time <= 0 ||
                (this.seq == 0) != (this.prev.length == 0) || (this.seq > 0 && this.prev.length != Cryptography.HASH_LENGTH) ||
                this.signer == null || !this.signer.isAlgorithm(Algorithm.ML_DSA_65) || this.signature == null)
        {
            return false;
        }

        return this.type.isBlockList() ? this.tag != null && this.tag.length == TAG_LENGTH && this.grantUuid == null :
                this.tag == null && this.grantUuid != null && Uuids.isValid(this.grantUuid);
    }

    /**
     * Returns the head this entry makes of its list.
     *
     * @return The head.
     */
    public RelationshipHead head()
    {
        return new RelationshipHead(this.seq, this.hash(), this.time);
    }
}
