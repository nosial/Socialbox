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

package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.MerkleLog;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The receipt a recipient's server gives when it accepts a delivery. The server signs once for every
 * delivery it accepts in one call, over the root of a Merkle tree of their receipts, and each receipt carries its
 * inclusion proof.
 * <pre>
 *     leaf = H(0x00 || label("inbox-receipt") || str(recipient) || uuid(delivery_uuid) || int(received))
 *     inbox-receipts(a host key of the recipient's domain) = {root: bytes, size: int}
 * </pre>
 * The sender checks it against the recipient's domain, so its own server cannot claim a delivery that never happened.
 *
 * @param recipient The recipient.
 * @param deliveryUuid The delivery.
 * @param received When it was accepted (ms).
 * @param index The receipt's place among those signed together.
 * @param size How many receipts were signed together.
 * @param root The root of their tree.
 * @param path The receipt's inclusion proof under the root.
 * @param hostKey The host key that signed the root.
 * @param signature The signature.
 */
public record InboxReceipt(PeerAddress recipient, UUID deliveryUuid, long received, int index, int size, byte[] root, List<byte[]> path,
                           TypedKey hostKey, byte[] signature) implements SignedInterface
{
    public static final int MAX_SIZE = 16_384;

    /**
     * Normalizes the path.
     */
    public InboxReceipt
    {
        path = path == null ? List.of() : List.copyOf(path);
    }

    /**
     * What one receipt states before it is signed.
     *
     * @param recipient The recipient.
     * @param deliveryUuid The delivery.
     * @param received When it was accepted (ms).
     */
    public record Entry(PeerAddress recipient, UUID deliveryUuid, long received)
    {
    }

    /**
     * Creates the receipt of one delivery.
     *
     * @param recipient The recipient.
     * @param deliveryUuid The delivery.
     * @param received When it was accepted (ms).
     * @param hostKeyPair The host key pair.
     * @return The receipt.
     */
    public static InboxReceipt create(PeerAddress recipient, UUID deliveryUuid, long received, SigningKeyPair hostKeyPair)
    {
        return createAll(List.of(new Entry(recipient, deliveryUuid, received)), hostKeyPair).getFirst();
    }

    /**
     * Creates the receipts of deliveries accepted together, with one signature over their tree's root.
     *
     * @param entries The receipts' statements, 1 to {@link #MAX_SIZE}.
     * @param hostKeyPair The host key pair.
     * @return The receipts, in the order given.
     */
    public static List<InboxReceipt> createAll(List<Entry> entries, SigningKeyPair hostKeyPair)
    {
        if(entries.isEmpty() || entries.size() > MAX_SIZE)
        {
            throw new IllegalArgumentException("Between 1 and " + MAX_SIZE + " receipts are signed together");
        }

        MerkleLog tree = new MerkleLog();
        for(Entry entry : entries)
        {
            tree.append(leaf(entry.recipient(), entry.deliveryUuid(), entry.received()));
        }

        int size = entries.size();
        byte[] root = tree.root(size);
        byte[] signature = hostKeyPair.sign(signed(root, size, hostKeyPair.publicKey()));
        List<InboxReceipt> receipts = new ArrayList<>(size);
        for(int index = 0; index < size; index++)
        {
            Entry entry = entries.get(index);
            receipts.add(new InboxReceipt(entry.recipient(), entry.deliveryUuid(), entry.received(), index, size, root, tree.inclusion(index, size),
                    hostKeyPair.publicKey(), signature));
        }

        return receipts;
    }

    /**
     * Returns the leaf hash of a receipt's statement.
     *
     * @param recipient The recipient.
     * @param deliveryUuid The delivery.
     * @param received When it was accepted (ms).
     * @return The leaf hash.
     */
    public static byte[] leaf(PeerAddress recipient, UUID deliveryUuid, long received)
    {
        return MerkleLog.leafHash(LpWriter.label(DomainLabel.INBOX_RECEIPT).str(recipient).uuid(deliveryUuid).integer(received).toByteArray());
    }

    /**
     * The bytes signed for a tree of receipts.
     */
    private static byte[] signed(byte[] root, int size, TypedKey hostKey)
    {
        return LpWriter.label(DomainLabel.INBOX_RECEIPTS).lp(root).integer(size).key(hostKey).toByteArray();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] tbs()
    {
        return signed(this.root, this.size, this.hostKey);
    }

    /**
     * Returns whether the receipt is in the signed tree, before its signature is checked.
     *
     * @return True if its statement is a leaf of the tree at its index.
     */
    @Override
    public boolean isWellFormed()
    {
        return this.recipient != null && Uuids.isValid(this.deliveryUuid) && this.size >= 1 && this.size <= MAX_SIZE && this.index >= 0 &&
                this.index < this.size && this.root != null && this.root.length == Cryptography.HASH_LENGTH &&
                this.path.stream().allMatch(hash -> hash != null && hash.length == Cryptography.HASH_LENGTH) &&
                MerkleLog.verifyInclusion(leaf(this.recipient, this.deliveryUuid, this.received), this.index, this.size, this.root, this.path);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public TypedKey signer()
    {
        return this.hostKey;
    }
}
