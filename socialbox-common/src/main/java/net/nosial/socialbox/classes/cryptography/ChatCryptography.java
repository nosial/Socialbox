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
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.ChatRekeySeal;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.chats.ChatTyping;
import net.nosial.socialbox.objects.chats.DirectEvent;

import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.UUID;

public final class ChatCryptography
{
    private static final int MAX_PLAINTEXT = Capnp.MAX_UNPACKED;

    /**
     * Generates a direct chat key.
     *
     * @return The key.
     */
    public static byte[] generateKey()
    {
        return Cryptography.randomBytes(Cryptography.KEY_LENGTH);
    }

    /**
     * Seals a rekey's secret to one account of a direct chat, under that account's encryption key of a generation
     * (hybrid key encapsulation):
     * <pre>
     *     seal  = SealedKey(account's encryption key, purpose "chat-rekey", context = uuid(chat) || int(epoch) || int(generation), secret)
     *     check = H(str("SB chat-rekey") || uuid(chat) || int(epoch) || lp(secret))
     * </pre>
     *
     * @param chatUuid The chat.
     * @param epoch The epoch the rekey starts.
     * @param account The account the seal is for.
     * @param generation The account's current encryption generation.
     * @param secret The rekey's secret.
     * @return The seal.
     * @throws CryptographyException If the generation has no encryption key.
     */
    public static ChatRekeySeal sealRekey(UUID chatUuid, long epoch, PeerAddress account, Generation generation, byte[] secret)
    {
        return new ChatRekeySeal(generation.number(), SealCryptography.seal(DomainLabel.CHAT_REKEY, rekeyContext(chatUuid, epoch, generation.number()), account, generation.encryptionKey(), secret),
                rekeyCheck(chatUuid, epoch, secret));
    }

    /**
     * Opens a rekey's secret sealed to this account, and checks it against the commitment both seals carry.
     *
     * @param chatUuid The chat.
     * @param epoch The epoch the rekey starts.
     * @param seal The seal addressed to this account.
     * @param encryptionKeyPair This account's encryption key pair of the seal's generation.
     * @return The secret.
     * @throws CryptographyException If it does not open or does not match its commitment.
     */
    public static byte[] openRekey(UUID chatUuid, long epoch, ChatRekeySeal seal, KeyExchangeKeyPair encryptionKeyPair)
    {
        byte[] secret = SealCryptography.unseal(DomainLabel.CHAT_REKEY, rekeyContext(chatUuid, epoch, seal.generation()), seal.seal(), encryptionKeyPair);
        if(secret.length != Cryptography.KEY_LENGTH || !MessageDigest.isEqual(rekeyCheck(chatUuid, epoch, secret), seal.check()))
        {
            throw new CryptographyException("Malformed rekey secret");
        }

        return secret;
    }

    /**
     * Derives a direct chat's next key from its current key and a rekey's secret, so neither alone gives it:
     * <pre>
     *     key[epoch] = DeriveKey("chat-rekey", uuid(chat) || int(epoch), key[epoch - 1] || secret)
     * </pre>
     *
     * @param currentKey The key of the epoch before.
     * @param chatUuid The chat.
     * @param epoch The epoch the rekey starts.
     * @param secret The rekey's secret.
     * @return The next key.
     */
    public static byte[] rekey(byte[] currentKey, UUID chatUuid, long epoch, byte[] secret)
    {
        byte[] ikm = ByteBuffer.allocate(currentKey.length + secret.length).put(currentKey).put(secret).array();
        return Cryptography.deriveKey(DomainLabel.CHAT_REKEY, new LpWriter().uuid(chatUuid).integer(epoch).toByteArray(), ikm);
    }

    /**
     * Seals a direct chat event into an envelope.
     *
     * @param chatKey The chat key of the epoch.
     * @param chatUuid The chat.
     * @param epoch The epoch.
     * @param event The event.
     * @return The envelope.
     */
    public static ChatEnvelope seal(byte[] chatKey, UUID chatUuid, long epoch, DirectEvent event)
    {
        UUID eventUuid = Uuids.generate();
        byte[] sealed = Cryptography.seal(chatKey, SyncCryptography.pad(Capnp.encode(event)), aad(chatUuid, eventUuid, epoch));
        return new ChatEnvelope(chatUuid, eventUuid, epoch, sealed, 0);
    }

    /**
     * Opens a direct chat envelope.
     *
     * @param chatKey The chat key of the envelope's epoch.
     * @param envelope The envelope.
     * @return The event.
     * @throws SocialboxException If it does not open or is malformed.
     */
    public static DirectEvent open(byte[] chatKey, ChatEnvelope envelope)
    {
        byte[] plaintext = SyncCryptography.unpad(Cryptography.unseal(chatKey, envelope.sealed(), aad(envelope.chatUuid(), envelope.eventUuid(), envelope.epoch())));
        try
        {
            return Capnp.decode(plaintext, DirectEvent.class, MAX_PLAINTEXT);
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed chat event", e);
        }
    }

    /**
     * Seals a typing signal of a private or direct chat under the chat's key of an epoch (a private chat's content
     * key, a direct chat's key), so only members read who types:
     * <pre>
     *     sealed = int(epoch) || Sealed(key, pad(ChatTyping), aad = str("SB chat-signal") || str(chat) || int(epoch))
     * </pre>
     *
     * @param key The chat's key of the epoch.
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @param epoch The epoch.
     * @param signal The signal.
     * @return The sealed signal.
     */
    public static byte[] sealSignal(byte[] key, String chat, long epoch, ChatTyping signal)
    {
        byte[] sealed = Cryptography.seal(key, SyncCryptography.pad(Capnp.encode(signal)), signalAad(chat, epoch));
        return ByteBuffer.allocate(Long.BYTES + sealed.length).putLong(epoch).put(sealed).array();
    }

    /**
     * Returns the epoch a sealed typing signal names, to pick its key.
     *
     * @param sealed The sealed signal.
     * @return The epoch.
     * @throws CryptographyException If it is too short to be one.
     */
    public static long signalEpoch(byte[] sealed)
    {
        if(sealed == null || sealed.length <= Long.BYTES)
        {
            throw new CryptographyException("Malformed chat signal");
        }

        return ByteBuffer.wrap(sealed).getLong();
    }

    /**
     * Opens a sealed typing signal.
     *
     * @param key The chat's key of the signal's epoch ({@link #signalEpoch}).
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @param sealed The sealed signal.
     * @return The signal.
     * @throws CryptographyException If it does not open or is malformed.
     */
    public static ChatTyping openSignal(byte[] key, String chat, byte[] sealed)
    {
        long epoch = signalEpoch(sealed);
        byte[] body = Arrays.copyOfRange(sealed, Long.BYTES, sealed.length);
        byte[] plaintext = SyncCryptography.unpad(Cryptography.unseal(key, body, signalAad(chat, epoch)));
        try
        {
            ChatTyping signal = Capnp.decode(plaintext, ChatTyping.class, MAX_PLAINTEXT);
            if(signal == null || signal.from() == null)
            {
                throw new CryptographyException("Malformed chat signal");
            }

            return signal;
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed chat signal", e);
        }
    }

    /**
     * Builds the additional authenticated data for a sealed chat typing signal.
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @param epoch The epoch.
     * @return The encoded additional authenticated data.
     */
    private static byte[] signalAad(String chat, long epoch)
    {
        return LpWriter.label(DomainLabel.CHAT_SIGNAL).str(chat).integer(epoch).toByteArray();
    }

    /**
     * Builds the commitment to a rekey's secret.
     *
     * @param chatUuid The chat.
     * @param epoch The epoch the rekey starts.
     * @param secret The secret.
     * @return The commitment.
     */
    private static byte[] rekeyCheck(UUID chatUuid, long epoch, byte[] secret)
    {
        return Cryptography.hash(LpWriter.label(DomainLabel.CHAT_REKEY).uuid(chatUuid).integer(epoch).lp(secret).toByteArray());
    }

    /**
     * Builds the context a rekey's seal is bound to.
     *
     * @param chatUuid The chat.
     * @param epoch The epoch the rekey starts.
     * @param generation The recipient account's generation.
     * @return The encoded context.
     */
    private static byte[] rekeyContext(UUID chatUuid, long epoch, int generation)
    {
        return new LpWriter().uuid(chatUuid).integer(epoch).integer(generation).toByteArray();
    }

    /**
     * Builds the additional authenticated data for a chat event.
     *
     * @param chatUuid The chat UUID.
     * @param eventUuid The event UUID.
     * @param epoch The epoch.
     * @return The encoded additional authenticated data.
     */
    private static byte[] aad(UUID chatUuid, UUID eventUuid, long epoch)
    {
        return LpWriter.label(DomainLabel.CHAT_EVENT).uuid(chatUuid).uuid(eventUuid).integer(epoch).toByteArray();
    }
}
