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

package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.Arrays;
import java.util.UUID;

/**
 * A chat message, the same signed object in every type of chat:
 * <pre>
 *     chat-message(a session key of author) = {chat: str, message_uuid: bytes, author: str, type: str, target: bytes,
 *                                              reply_to: bytes, content_sha256: bytes, time: int}
 * </pre>
 * {@code chat} is a group chat's address, or {@code direct:<chat id>}. Edits, deletions, reactions and read
 * markers are messages too, naming their {@code target}; a reply names the message it answers. Only the author signs
 * a message, so no server can forge or alter one; readers check the signer against the author's account log.
 *
 * @param chat The chat.
 * @param messageUuid 16 random bytes.
 * @param author The author.
 * @param type What it does.
 * @param targetUuid The message an edit, deletion, reaction or read marker acts on, null otherwise.
 * @param replyToUuid The message it answers, null if none.
 * @param contentSha256 The hash of the encoded content (of empty bytes when there is none).
 * @param time When it was signed (ms).
 * @param signer The author's session key.
 * @param signature The signature.
 */
public record ChatMessage(String chat, UUID messageUuid, PeerAddress author, ChatMessageType type, UUID targetUuid, UUID replyToUuid, byte[] contentSha256, long time, TypedKey signer, byte[] signature) implements SignedInterface
{
    public static final String DIRECT_PREFIX = "direct:";

    /**
     * Creates a signed message.
     *
     * @param chat The chat.
     * @param author The author.
     * @param type What it does.
     * @param targetUuid The message acted on, may be null.
     * @param replyToUuid The message answered, may be null.
     * @param content The content, may be null.
     * @param session The author's session key pair.
     * @return The message.
     */
    public static ChatMessage create(String chat, PeerAddress author, ChatMessageType type, UUID targetUuid, UUID replyToUuid, ChatContent content,
                                     SigningKeyPair session)
    {
        UUID messageUuid = Uuids.generate();
        byte[] hash = Cryptography.hash(encode(content));
        long time = System.currentTimeMillis();
        ChatMessage unsigned = new ChatMessage(chat, messageUuid, author, type, targetUuid, replyToUuid, hash, time, session.publicKey(), new byte[0]);
        return new ChatMessage(chat, messageUuid, author, type, targetUuid, replyToUuid, hash, time, session.publicKey(), session.sign(unsigned.tbs()));
    }

    /**
     * Returns the chat name of a direct chat.
     *
     * @param chatUuid The direct chat's id.
     * @return {@code direct:<chat id>}.
     */
    public static String direct(UUID chatUuid)
    {
        return DIRECT_PREFIX + chatUuid;
    }

    /**
     * Returns whether a chat name names a direct chat.
     *
     * @param chat The chat name, may be null.
     * @return True for {@code direct:<chat id>}.
     */
    public static boolean isDirect(String chat)
    {
        return chat != null && chat.startsWith(DIRECT_PREFIX);
    }

    /**
     * Returns the id of the direct chat a chat name names.
     *
     * @param chat The chat name, may be null.
     * @return The direct chat's id, or null if the name is not a well formed direct chat name.
     */
    public static UUID parseDirect(String chat)
    {
        if(!isDirect(chat))
        {
            return null;
        }

        try
        {
            return UUID.fromString(chat.substring(DIRECT_PREFIX.length()));
        }
        catch(IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Returns the bytes the hash covers. Content that was received keeps the bytes it came in, so it is never encoded again.
     *
     * @param content The content, may be null.
     * @return The bytes, empty for none.
     */
    public static byte[] encode(ChatContent content)
    {
        return content == null ? new byte[0] : Capnp.encode(content);
    }

    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.CHAT_MESSAGE)
                .str(this.chat)
                .uuid(this.messageUuid)
                .str(this.author)
                .str(this.type)
                .uuid(this.targetUuid)
                .uuid(this.replyToUuid)
                .lp(this.contentSha256)
                .integer(this.time)
                .key(this.signer)
                .toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        if(this.chat == null || this.chat.isEmpty() || this.chat.length() > Validate.MAX_ADDRESS_LENGTH || !Uuids.isValid(this.messageUuid) ||
                this.type == null || this.author == null || this.author.isHost() || this.contentSha256 == null ||
                this.contentSha256.length != Cryptography.HASH_LENGTH || (this.replyToUuid != null && !Uuids.isValid(this.replyToUuid)) ||
                (this.targetUuid != null && !Uuids.isValid(this.targetUuid)))
        {
            return false;
        }

        return switch(this.type)
        {
            case MESSAGE -> this.targetUuid == null;
            case EDIT, DELETE, REACTION, READ -> this.targetUuid != null;
            case JOIN, REKEY, CALL -> this.targetUuid == null && this.replyToUuid == null;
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
