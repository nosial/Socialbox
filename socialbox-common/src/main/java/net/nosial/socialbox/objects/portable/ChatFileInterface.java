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

package net.nosial.socialbox.objects.portable;

import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.chats.ChatType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Chat messages saved as a portable file ({@code socialbox-chat}): one message or a stretch of a conversation, each as
 * the exact bytes its author signed with its newest edit, the authors' account logs, and optionally the files. For
 * direct and private chats this is the only copy outside the members' devices: their servers never had the plaintext.
 *
 * @param chat The chat: a group's address, or {@code direct:<chat id>}.
 * @param type What type of chat.
 * @param messages The messages, oldest first.
 * @param authors The authors' account logs.
 * @param files The files, empty when not embedded.
 * @param exported When the file was made (ms).
 */
public record ChatFileInterface(String chat, ChatType type, List<Signed> messages, List<AuthorProof> authors, List<EmbeddedFile> files, long exported) implements PortableFileInterface
{
    public static final String MIME = "socialbox/x-chat";

    /**
     * One message and its newest edit, as signed.
     *
     * @param message The encoded {@link ChatMessage}.
     * @param content The encoded {@link ChatContent} it signed; may be left out (null) when the message carries its edit,
     *                whose content replaced it.
     * @param edit The encoded edit, null if never edited.
     * @param editContent The encoded content the edit signed, null if never edited.
     */
    public record Signed(byte[] message, byte[] content, byte[] edit, byte[] editContent)
    {
    }

    /**
     * Normalizes the lists.
     */
    public ChatFileInterface
    {
        messages = messages == null ? List.of() : List.copyOf(messages);
        authors = authors == null ? List.of() : List.copyOf(authors);
        files = files == null ? List.of() : List.copyOf(files);
    }

    @Override
    public String mime()
    {
        return MIME;
    }

    /**
     * Returns a message's shown content: its newest edit's, or its own.
     *
     * @param signed The message.
     * @return The content, null if none.
     */
    public static ChatContent contentOf(Signed signed)
    {
        byte[] bytes = signed.editContent() != null ? signed.editContent() : signed.content();
        return bytes == null || bytes.length == 0 ? null : Capnp.decode(bytes, ChatContent.class, Capnp.MAX_UNPACKED);
    }

    @Override
    public boolean check()
    {
        if(this.chat == null || this.messages.isEmpty())
        {
            return false;
        }

        try
        {
            for(Signed signed : this.messages)
            {
                ChatMessage message = Codec.decode(Encoding.MSGPACK, signed.message(), ChatMessage.class);
                if(message == null || !message.isWellFormed() || !this.chat.equals(message.chat()) || message.type() != ChatMessageType.MESSAGE ||
                        !message.verifySignature() || (signed.content() == null ? signed.edit() == null : !Arrays.equals(Cryptography.hash(signed.content()),
                        message.contentSha256())) || !AuthorProof.vouches(this.authors, message.author(), message.signer(), message.time()))
                {
                    return false;
                }

                if(signed.edit() != null)
                {
                    ChatMessage edit = Codec.decode(Encoding.MSGPACK, signed.edit(), ChatMessage.class);
                    if(edit == null || edit.type() != ChatMessageType.EDIT || !Objects.equals(edit.targetUuid(), message.messageUuid()) ||
                            !message.author().equals(edit.author()) || !this.chat.equals(edit.chat()) || !edit.verifySignature() ||
                            signed.editContent() == null || !Arrays.equals(Cryptography.hash(signed.editContent()), edit.contentSha256()) ||
                            !AuthorProof.vouches(this.authors, edit.author(), edit.signer(), edit.time()))
                    {
                        return false;
                    }
                }
            }
        }
        catch(RuntimeException e)
        {
            return false;
        }

        return this.files.stream().allMatch(EmbeddedFile::isWellFormed);
    }

    @Override
    public ChatFileInterface withFiles(List<EmbeddedFile> files)
    {
        return new ChatFileInterface(this.chat, this.type, this.messages, this.authors, files, this.exported);
    }

    @Override
    public ChatFileInterface withAuthors(List<AuthorProof> authors)
    {
        return new ChatFileInterface(this.chat, this.type, this.messages, authors, this.files, this.exported);
    }
}
