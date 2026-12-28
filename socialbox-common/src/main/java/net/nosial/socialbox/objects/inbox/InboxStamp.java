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
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.accounts.Witness;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * What a sender signs for one delivery to one recipient, carried inside the sealed summary:
 * <pre>
 *     inbox-stamp(a session signing key of the sender, or the host key of host@domain) =
 *         {sender: str, recipient: str, delivery_uuid: bytes, message_uuid: bytes, category: str, summary_sha256: bytes,
 *          body_sha256: bytes, time: int}
 * </pre>
 * The recipient checks the signer against the sender's account log, or, for a host sender, against the host keys
 * pinned for the sender's domain. Naming the recipient and the delivery means a received message cannot be re-sealed to
 * someone else, or delivered again, as if it were original. Signing the category means no server on the way can move a
 * message into another category without the recipient noticing.
 * <p>
 * Hosts sign only notifications and contact requests, so a stamp from {@code host@domain} of any other category is malformed.
 *
 * @param sender The sender.
 * @param recipient The recipient of this delivery.
 * @param deliveryUuid The delivery.
 * @param messageUuid The message, shared by every delivery of it.
 * @param category The category the delivery is made as.
 * @param summarySha256 The hash of the encoded summary.
 * @param bodySha256 The hash of the encoded message.
 * @param time When it was sent (ms), chosen by the sender.
 * @param witness What the sender saw when it signed, null for a host's notification.
 * @param signer The sender session's signing key, or the sending host's key.
 * @param signature The signature.
 */
public record InboxStamp(PeerAddress sender, PeerAddress recipient, UUID deliveryUuid, UUID messageUuid, InboxCategory category, byte[] summarySha256,
                         byte[] bodySha256, long time, Witness witness, TypedKey signer, byte[] signature) implements SignedInterface
{
    /**
     * Creates a signed stamp.
     *
     * @param sender The sender.
     * @param recipient The recipient.
     * @param deliveryUuid The delivery.
     * @param messageUuid The message.
     * @param category The category of message.
     * @param summarySha256 The hash of the encoded summary.
     * @param bodySha256 The hash of the encoded message.
     * @param time When it was sent (ms).
     * @param keyPair The sender session's signing key pair, or the host key pair for a host sender.
     * @return The stamp.
     */
    public static InboxStamp create(PeerAddress sender, PeerAddress recipient, UUID deliveryUuid, UUID messageUuid, InboxCategory category, byte[] summarySha256,
                                    byte[] bodySha256, long time, Witness witness, SigningKeyPair keyPair)
    {
        return new InboxStamp(sender, recipient, deliveryUuid, messageUuid, category, summarySha256, bodySha256, time, witness, keyPair.publicKey(),
                keyPair.sign(new InboxStamp(sender, recipient, deliveryUuid, messageUuid, category, summarySha256, bodySha256, time, witness,
                        keyPair.publicKey(), new byte[0]).tbs())
        );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] tbs()
    {
        LpWriter writer = LpWriter.label(DomainLabel.INBOX_STAMP)
                .str(this.sender)
                .str(this.recipient)
                .uuid(this.deliveryUuid)
                .uuid(this.messageUuid)
                .str(this.category)
                .lp(this.summarySha256)
                .lp(this.bodySha256)
                .integer(this.time);
        return Witness.writeTo(writer, this.witness).key(this.signer).toByteArray();
    }

    /**
     * Returns whether the stamp comes from a host rather than an account.
     *
     * @return True for {@code host@domain}.
     */
    public boolean isFromHost()
    {
        return this.sender != null && this.sender.isHost();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isWellFormed()
    {
        return this.sender != null && (!this.sender.isHost() || this.category == InboxCategory.NOTIFICATION || this.category == InboxCategory.INVITATION || this.category == InboxCategory.ALERT) && this.recipient != null &&
                !this.recipient.isHost() && Uuids.isValid(this.deliveryUuid) && Uuids.isValid(this.messageUuid) && this.category != null && this.category != InboxCategory.UNKNOWN && this.summarySha256 != null &&
                this.summarySha256.length == Cryptography.HASH_LENGTH && this.bodySha256 != null && this.bodySha256.length == Cryptography.HASH_LENGTH && (this.witness == null || this.witness.isWellFormed()) &&
                (this.witness != null || this.isFromHost());
    }
}
