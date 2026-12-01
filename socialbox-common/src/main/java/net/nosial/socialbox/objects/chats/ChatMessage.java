package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.chats.ChatMessageKind;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.Arrays;
import java.util.UUID;

/**
 * A chat message, the same signed object in every kind of chat:
 * <pre>
 *     chat-message(a session key of author) = {chat: str, message_uuid: bytes, author: str, kind: str, target: bytes,
 *                                              reply_to: bytes, content_sha256: bytes, time: int}
 * </pre>
 * {@code chat} is a group chat's address, or {@code direct:<hex chat id>}. Edits, deletions, reactions and read
 * markers are messages too, naming their {@code target}; a reply names the message it answers. Only the author signs
 * a message, so no server can forge or alter one; readers check the signer against the author's account log.
 *
 * @param chat The chat.
 * @param messageUuid 16 random bytes.
 * @param author The author.
 * @param kind What it does.
 * @param targetUuid The message an edit, deletion, reaction or read marker acts on, null otherwise.
 * @param replyToUuid The message it answers, null if none.
 * @param contentSha256 The hash of the encoded content (of empty bytes when there is none).
 * @param time When it was signed (ms).
 * @param signer The author's session key.
 * @param signature The signature.
 */
public record ChatMessage(String chat, UUID messageUuid, PeerAddress author, ChatMessageKind kind, UUID targetUuid, UUID replyToUuid, byte[] contentSha256,
                          long time, TypedKey signer, byte[] signature) implements SignedInterface
{

    /**
     * The longest chat name a message names.
     */
    public static final int MAX_CHAT = 320;

    /**
     * Creates a signed message.
     *
     * @param chat The chat.
     * @param author The author.
     * @param kind What it does.
     * @param targetUuid The message acted on, may be null.
     * @param replyToUuid The message answered, may be null.
     * @param content The content, may be null.
     * @param session The author's session key pair.
     * @return The message.
     */
    public static ChatMessage create(String chat, PeerAddress author, ChatMessageKind kind, UUID targetUuid, UUID replyToUuid, ChatContent content,
                                     SigningKeyPair session)
    {
        UUID messageUuid = Uuids.generate();
        byte[] hash = Cryptography.hash(encode(content));
        long time = System.currentTimeMillis();
        ChatMessage unsigned = new ChatMessage(chat, messageUuid, author, kind, targetUuid, replyToUuid, hash, time, session.publicKey(), new byte[0]);
        return new ChatMessage(chat, messageUuid, author, kind, targetUuid, replyToUuid, hash, time, session.publicKey(), session.sign(unsigned.tbs()));
    }

    /**
     * Returns the chat name of a direct chat.
     *
     * @param chatUuid The direct chat's id.
     * @return {@code direct:<hex chat id>}.
     */
    public static String direct(UUID chatUuid)
    {
        return "direct:" + chatUuid;
    }

    /**
     * Encodes content exactly as the hash covers it.
     *
     * @param content The content, may be null.
     * @return The bytes, empty for none.
     */
    public static byte[] encode(ChatContent content)
    {
        return content == null ? new byte[0] : Codec.encode(Encoding.MSGPACK, content);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.CHAT_MESSAGE)
                .str(this.chat)
                .uuid(this.messageUuid)
                .str(this.author == null ? null : this.author.toString())
                .str(this.kind == null ? null : this.kind.getName())
                .uuid(this.targetUuid)
                .uuid(this.replyToUuid)
                .lp(this.contentSha256)
                .integer(this.time)
                .key(this.signer)
                .toByteArray();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isWellFormed()
    {
        if(this.chat == null || this.chat.isEmpty() || this.chat.length() > MAX_CHAT || !Uuids.isValid(this.messageUuid) ||
                this.kind == null || this.author == null || this.author.isHost() || this.contentSha256 == null ||
                this.contentSha256.length != Cryptography.HASH_LENGTH || (this.replyToUuid != null && !Uuids.isValid(this.replyToUuid)) ||
                (this.targetUuid != null && !Uuids.isValid(this.targetUuid)))
        {
            return false;
        }

        return switch(this.kind)
        {
            case MESSAGE -> this.targetUuid == null;
            case EDIT, DELETE, REACTION, READ -> this.targetUuid != null;
            case JOIN, REKEY -> this.targetUuid == null && this.replyToUuid == null;
            default -> false;
        };
    }

    /**
     * Returns whether content bytes are the ones the message covers.
     *
     * @param encoded The encoded content.
     * @return True if they match.
     */
    public boolean matches(byte[] encoded)
    {
        return Arrays.equals(this.contentSha256, Cryptography.hash(encoded == null ? new byte[0] : encoded));
    }
}
