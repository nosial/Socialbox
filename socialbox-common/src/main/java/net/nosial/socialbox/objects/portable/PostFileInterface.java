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
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardItem;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * A board post saved as a portable file ({@code socialbox-post}): the post and the comments chosen with it, each as the
 * exact bytes its author signed, with its newest edit, the authors' account logs, and optionally the files.
 *
 * @param board The board.
 * @param secret Whether it came from a private board (its content was end-to-end encrypted).
 * @param items The post first, then comments.
 * @param authors The authors' account logs.
 * @param files The files, empty when not embedded.
 * @param exported When the file was made (ms).
 */
public record PostFileInterface(BoardAddress board, boolean secret, List<Signed> items, List<AuthorProof> authors, List<EmbeddedFile> files, long exported) implements PortableFileInterface
{
    public static final String MIME = "socialbox/x-post";

    /**
     * One item and its newest edit, as signed.
     *
     * @param item The encoded {@link BoardItem}.
     * @param content The encoded {@link BoardContent} it signed (empty for none); may be left out (null) when the item
     *                carries its edit, whose content replaced it.
     * @param edit The encoded edit item, null if never edited.
     * @param editContent The encoded content the edit signed, null if never edited.
     */
    public record Signed(byte[] item, byte[] content, byte[] edit, byte[] editContent)
    {
    }

    /**
     * Normalizes the lists.
     */
    public PostFileInterface
    {
        items = items == null ? List.of() : List.copyOf(items);
        authors = authors == null ? List.of() : List.copyOf(authors);
        files = files == null ? List.of() : List.copyOf(files);
    }

    @Override
    public String mime()
    {
        return MIME;
    }

    /**
     * Returns an item's shown content: its newest edit's, or its own.
     *
     * @param signed The item.
     * @return The content, null if none.
     */
    public static BoardContent contentOf(Signed signed)
    {
        byte[] bytes = signed.editContent() != null ? signed.editContent() : signed.content();
        return bytes == null || bytes.length == 0 ? null : Capnp.decode(bytes, BoardContent.class, Capnp.MAX_UNPACKED);
    }

    @Override
    public boolean check()
    {
        if(this.board == null || this.items.isEmpty())
        {
            return false;
        }

        try
        {
            for(Signed signed : this.items)
            {
                BoardItem item = Codec.decode(Encoding.MSGPACK, signed.item(), BoardItem.class);
                if(item == null || !item.isWellFormed() || !this.board.equals(item.board()) || !item.verifySignature() ||
                        (signed.content() == null ? signed.edit() == null : !Arrays.equals(Cryptography.hash(signed.content()), item.contentSha256())) ||
                        !AuthorProof.vouches(this.authors, item.author(), item.signer(), item.time()))
                {
                    return false;
                }

                if(signed.edit() != null)
                {
                    BoardItem edit = Codec.decode(Encoding.MSGPACK, signed.edit(), BoardItem.class);
                    if(edit == null || edit.type() != BoardItemType.EDIT || !Objects.equals(edit.parentUuid(), item.itemUuid()) ||
                            !item.author().equals(edit.author()) || !edit.verifySignature() || signed.editContent() == null ||
                            !Arrays.equals(Cryptography.hash(signed.editContent()), edit.contentSha256()) ||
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
    public PostFileInterface withFiles(List<EmbeddedFile> files)
    {
        return new PostFileInterface(this.board, this.secret, this.items, this.authors, files, this.exported);
    }

    @Override
    public PostFileInterface withAuthors(List<AuthorProof> authors)
    {
        return new PostFileInterface(this.board, this.secret, this.items, authors, this.files, this.exported);
    }
}
