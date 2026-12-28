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

import net.nosial.socialbox.annotations.ClientSide;
import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.interfaces.EncodedInterface;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.Shareable;
import net.nosial.socialbox.objects.spaces.SpaceLogHead;

import java.util.Arrays;
import java.util.List;

/**
 * The content of a post or comment (or of an edit). The item's signature covers the hash of its encoded
 * bytes. Files are hosted in the board's container on its origin server; on public boards their keys
 * are public, like the rest of the content.
 *
 * @param title The title of a post, null for comments; plain text ({@link TextFormat#NONE}).
 * @param text The text, {@link TextFormat#RICH} markup whose images are files of {@code items}; may be null.
 * @param items What the item shares (files, media, contacts, spaces); its files are in the board's container.
 * @param alias The identity of another network the item speaks for (a bridged author), shown with the author; null if none.
 * @param logHead How far the author had read the board's log, set when it is sent.
 * @param encoded The bytes it was read from, null for content made here.
 */
public record BoardContent(String title, String text, List<Shareable> items, Alias alias, SpaceLogHead logHead, @ClientSide byte[] encoded) implements EncodedInterface
{
    /**
     * Normalizes the files.
     */
    public BoardContent
    {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * Creates content made here.
     *
     * @param title The title of a post, null for comments.
     * @param text The text, Rich markup, may be null.
     * @param items What the item shares.
     * @param alias The identity of another network the item speaks for, null if none.
     */
    public BoardContent(String title, String text, List<Shareable> items, Alias alias)
    {
        this(title, text, items, alias, null, null);
    }

    /**
     * Content of a post or comment with plain files.
     *
     * @param title The title, null for comments.
     * @param text The text, Rich markup.
     * @param files The files, may be null.
     * @return The content.
     */
    public static BoardContent of(String title, String text, List<FileReference> files)
    {
        return new BoardContent(title, text, Shareable.files(files), null);
    }

    /**
     * Returns the same content speaking for an alias.
     *
     * @param alias The alias, null for none.
     * @return The content.
     */
    public BoardContent withAlias(Alias alias)
    {
        return new BoardContent(this.title, this.text, this.items, alias, this.logHead, null);
    }

    /**
     * Returns the same content naming how far its author had read the board's log.
     *
     * @param head The head.
     * @return The content.
     */
    public BoardContent withLogHead(SpaceLogHead head)
    {
        return new BoardContent(this.title, this.text, this.items, this.alias, head, null);
    }

    /**
     * Returns every file the content references (shared files and their previews), which must all be in the board's
     * container.
     *
     * @return The references.
     */
    public List<FileReference> media()
    {
        return Shareable.references(this.items);
    }

    /**
     * Returns the text as a reader shows it, parsed as Rich markup. Its buttons are live only when a bot wrote it.
     *
     * @param author The verified author, its signer and never an alias.
     * @return The nodes.
     */
    public List<Markup.Node> body(PeerAddress author)
    {
        return Markup.render(this.text, TextFormat.RICH, this.items, author);
    }

    /**
     * Returns the content as shown when nothing proves its author, which is its words alone. Nothing in it can be pressed,
     * opened or fetched, and it names nobody.
     *
     * @return The content.
     */
    public BoardContent inert()
    {
        return new BoardContent(this.title, Markup.escape(this.plainText()), null, null);
    }

    /**
     * Returns the text without its markup.
     *
     * @return The plain text, or null.
     */
    public String plainText()
    {
        return Markup.plainText(this.text, TextFormat.RICH);
    }

    /**
     * Returns whether the content has the shape of an item of a type, within the board limits: posts have a title,
     * comments a text, every shareable is well formed, and
     * the title, text and items stay within their limits. Origins check it before storing; members of a private
     * board check it as they replay.
     *
     * @param shape The item's type (an edit has its target's type).
     * @param maxTitle The longest title.
     * @param maxText The longest text.
     * @param maxMedia The most items.
     * @return True if it fits.
     */
    public boolean fits(BoardItemType shape, long maxTitle, long maxText, long maxMedia)
    {
        boolean post = shape == BoardItemType.POST;
        return !((post && (this.title == null || this.title.isBlank())) || (this.title != null && this.title.length() > maxTitle) ||
                (!post && (this.title != null || this.text == null || this.text.isBlank())) || !this.isWellFormed() || (this.text != null && this.text.length() > maxText) ||
                this.items.size() > maxMedia);
    }

    /**
     * Returns whether the shareables and the alias have a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.items.stream().allMatch(item -> item != null && item.isWellFormed()) && (this.alias == null || this.alias.isWellFormed());
    }

    @Override
    public BoardContent withEncoded(byte[] bytes)
    {
        return new BoardContent(this.title, this.text, this.items, this.alias, this.logHead, bytes);
    }

    @Override
    public boolean equals(Object other)
    {
        return other instanceof BoardContent content && Arrays.equals(Capnp.encode(this), Capnp.encode(content));
    }

    @Override
    public int hashCode()
    {
        return Arrays.hashCode(Capnp.encode(this));
    }
}
