package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.ChatTyping;
import net.nosial.socialbox.objects.chats.DirectEvent;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;

public final class ChatCryptography
{
    private static final int MAX_PLAINTEXT = (int) net.nosial.socialbox.enums.ServerProperty.MAX_FRAME_SIZE.getMaximum();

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
