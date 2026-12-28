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

package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.LpReader;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.accounts.Witness;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.InboxStamp;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageSummary;

import java.util.UUID;

public final class InboxCryptography
{
    private static final int MAX_PLAINTEXT = Capnp.MAX_UNPACKED;

    /**
     * Seals a message for one recipient. The delivery's category is the category of the summary's type, signed in the stamp.
     *
     * @param sender The sender.
     * @param senderSession The sender session's signing key pair, or the host key pair when a host sends a notification.
     * @param recipient The recipient.
     * @param encryptionKey The recipient's encryption key of the generation.
     * @param generation The generation of that key.
     * @param summary The summary.
     * @param message The message.
     * @param witness What the sender saw, null for a host's notification.
     * @return The delivery.
     */
    public static Delivery seal(PeerAddress sender, SigningKeyPair senderSession, PeerAddress recipient, TypedKey encryptionKey, long generation, MessageSummary summary, Message message, Witness witness)
    {
        UUID deliveryUuid = Uuids.generate();
        byte[] messageKey = Cryptography.randomBytes(Cryptography.KEY_LENGTH);
        byte[] summaryBytes = Capnp.encode(summary);
        byte[] bodyBytes = Capnp.encode(message);
        InboxCategory category = summary.type() == null ? InboxCategory.UNKNOWN : summary.type().getCategory();
        InboxStamp stamp = InboxStamp.create(sender, recipient, deliveryUuid, message.messageUuid(), category, Cryptography.hash(summaryBytes), Cryptography.hash(bodyBytes), message.time(), witness, senderSession);
        SealedKey key = SealCryptography.seal(DomainLabel.INBOX_KEY, keyContext(recipient, deliveryUuid, generation), recipient, encryptionKey, messageKey);
        byte[] sealedSummary = Cryptography.seal(messageKey, SyncCryptography.pad(new LpWriter().lp(summaryBytes).lp(Capnp.encode(stamp))
                .toByteArray()), LpWriter.label(DomainLabel.INBOX_SUMMARY).uuid(deliveryUuid).toByteArray());
        byte[] sealedBody = Cryptography.seal(messageKey, SyncCryptography.pad(bodyBytes), LpWriter.label(DomainLabel.INBOX_BODY).uuid(deliveryUuid).toByteArray());
        return new Delivery(deliveryUuid, recipient, generation, key, sealedSummary, sealedBody, category, sender.isBot());
    }

    /**
     * Opens the message key of a delivery.
     *
     * @param recipient The recipient (this account).
     * @param deliveryUuid The delivery.
     * @param generation The generation it is sealed to.
     * @param key The sealed key.
     * @param encryptionKeyPair The account's encryption key pair of that generation.
     * @return The message key.
     * @throws SocialboxException If it does not open.
     */
    public static byte[] openKey(PeerAddress recipient, UUID deliveryUuid, long generation, SealedKey key, KeyExchangeKeyPair encryptionKeyPair)
    {
        if(key == null || !key.isWellFormed() || !recipient.equals(key.recipient()))
        {
            throw new CryptographyException("The message key is not sealed to this account");
        }

        byte[] messageKey = SealCryptography.unseal(DomainLabel.INBOX_KEY, keyContext(recipient, deliveryUuid, generation), key, encryptionKeyPair);
        if(messageKey.length != Cryptography.KEY_LENGTH)
        {
            throw new CryptographyException("Malformed message key");
        }

        return messageKey;
    }

    /**
     * Opens a sealed summary.
     *
     * @param messageKey The message key.
     * @param deliveryUuid The delivery.
     * @param sealed The sealed summary.
     * @return The summary's encoded bytes and the stamp.
     * @throws SocialboxException If it does not open or is malformed.
     */
    public static OpenedSummary openSummary(byte[] messageKey, UUID deliveryUuid, byte[] sealed)
    {
        byte[] plaintext = SyncCryptography.unpad(Cryptography.unseal(messageKey, sealed, LpWriter.label(DomainLabel.INBOX_SUMMARY).uuid(deliveryUuid).toByteArray()));

        try
        {
            LpReader reader = new LpReader(plaintext);
            byte[] summaryBytes = reader.lp();
            byte[] stampBytes = reader.lp();
            if(reader.hasRemaining())
            {
                throw new CryptographyException("Malformed summary");
            }

            return new OpenedSummary(summaryBytes,
                    Capnp.decode(summaryBytes, MessageSummary.class, MAX_PLAINTEXT),
                    Capnp.decode(stampBytes, InboxStamp.class, MAX_PLAINTEXT)
            );
        }
        catch(IllegalArgumentException | SocialboxException e)
        {
            throw new CryptographyException("Malformed summary", e);
        }
    }

    /**
     * Opens a sealed message.
     *
     * @param messageKey The message key.
     * @param deliveryUuid The delivery.
     * @param sealed The sealed body.
     * @return The message's encoded bytes and the message.
     * @throws SocialboxException If it does not open or is malformed.
     */
    public static OpenedBody openBody(byte[] messageKey, UUID deliveryUuid, byte[] sealed)
    {
        byte[] bodyBytes = SyncCryptography.unpad(Cryptography.unseal(messageKey, sealed, LpWriter.label(DomainLabel.INBOX_BODY).uuid(deliveryUuid).toByteArray()));

        try
        {
            return new OpenedBody(bodyBytes, Capnp.decode(bodyBytes, Message.class, MAX_PLAINTEXT));
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed message", e);
        }
    }

    /**
     * Builds the encoded context used for sealing or opening a delivery key.
     *
     * @param recipient The delivery recipient.
     * @param deliveryUuid The delivery UUID.
     * @param generation The recipient encryption key generation.
     * @return The encoded key context bytes.
     */
    private static byte[] keyContext(PeerAddress recipient, UUID deliveryUuid, long generation)
    {
        return new LpWriter().str(recipient.toString()).uuid(deliveryUuid).integer(generation).toByteArray();
    }

    /**
     * An opened summary.
     *
     * @param encoded The summary exactly as sealed, which the stamp's hash covers.
     * @param summary The decoded summary.
     * @param stamp The sender's stamp.
     */
    public record OpenedSummary(byte[] encoded, MessageSummary summary, InboxStamp stamp)
    {
    }

    /**
     * An opened message.
     *
     * @param encoded The message exactly as sealed, which the stamp's hash covers.
     * @param message The decoded message.
     */
    public record OpenedBody(byte[] encoded, Message message)
    {
    }
}
