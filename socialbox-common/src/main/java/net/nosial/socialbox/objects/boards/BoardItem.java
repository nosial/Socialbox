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

package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.Arrays;
import java.util.UUID;

/**
 * A post, comment, edit or deletion on a board, signed by a session of its author:
 * <p>
 * {@code parent} is the item a comment answers (or an edit or deletion acts on); {@code root} is the post of the
 * thread. The content travels next to the item and must hash to {@code content_sha256}, so whoever stores or relays it
 * cannot change a word.
 *
 * @param board The board.
 * @param itemUuid 16 random bytes chosen by the author.
 * @param type The type.
 * @param parentUuid The item answered or acted on, null for posts.
 * @param rootUuid The thread's post, null for posts.
 * @param author The author.
 * @param contentSha256 The hash of the encoded content (of nothing, for deletions).
 * @param time When it was signed (ms).
 * @param signer The author's session key.
 * @param signature The signature.
 */
public record BoardItem(BoardAddress board, UUID itemUuid, BoardItemType type, UUID parentUuid, UUID rootUuid, PeerAddress author, byte[] contentSha256,
                        long time, TypedKey signer, byte[] signature) implements SignedInterface
{
    /**
     * Encodes a post's or comment's content as the bytes its item signs the hash of, the packed Cap'n Proto
     * {@code BoardContent}.
     *
     * @param content The content, may be null.
     * @return The encoded content, empty for none.
     */
    public static byte[] encode(BoardContent content)
    {
        return content == null ? new byte[0] : Capnp.encode(content);
    }

    /**
     * Creates a signed item.
     *
     * @param board The board.
     * @param type The type.
     * @param parentUuid The item answered or acted on, null for posts.
     * @param rootUuid The thread's post, null for posts.
     * @param author The author.
     * @param content The content, null for deletions.
     * @param session The author's session key pair.
     * @return The item.
     */
    public static BoardItem create(BoardAddress board, BoardItemType type, UUID parentUuid, UUID rootUuid, PeerAddress author, BoardContent content, SigningKeyPair session)
    {
        UUID itemUuid = Uuids.generate();
        byte[] hash = Cryptography.hash(encode(content));
        long time = System.currentTimeMillis();
        BoardItem unsigned = new BoardItem(board, itemUuid, type, parentUuid, rootUuid, author, hash, time, session.publicKey(), new byte[0]);
        return new BoardItem(board, itemUuid, type, parentUuid, rootUuid, author, hash, time, session.publicKey(), session.sign(unsigned.tbs()));
    }

    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.BOARD_ITEM)
                .str(this.board)
                .uuid(this.itemUuid)
                .str(this.type)
                .uuid(this.parentUuid)
                .uuid(this.rootUuid)
                .str(this.author)
                .lp(this.contentSha256)
                .integer(this.time)
                .key(this.signer)
                .toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        if(this.board == null || !Uuids.isValid(this.itemUuid) || this.type == null || this.author == null ||
                this.author.isHost() || this.contentSha256 == null || this.contentSha256.length != Cryptography.HASH_LENGTH)
        {
            return false;
        }

        boolean posts = this.type == BoardItemType.POST;
        boolean hasParent = Uuids.isValid(this.parentUuid);
        boolean hasRoot = Uuids.isValid(this.rootUuid);
        return switch(this.type)
        {
            case POST -> this.parentUuid == null && this.rootUuid == null;
            case COMMENT, EDIT, DELETE -> hasParent && hasRoot && !posts;
            default -> false;
        };
    }

    /**
     * Returns whether content matches the signed hash.
     *
     * @param encoded The encoded content, empty for deletions.
     * @return True if it matches.
     */
    public boolean matches(byte[] encoded)
    {
        return Arrays.equals(this.contentSha256, Cryptography.hash(encoded == null ? new byte[0] : encoded));
    }
}
