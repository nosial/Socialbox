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

package net.nosial.socialbox.objects.shareables;

import net.nosial.socialbox.enums.shareables.MediaType;
import net.nosial.socialbox.enums.shareables.ShareableType;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.files.FileReference;

import java.util.ArrayList;
import java.util.List;

/**
 * Something shared inside signed content: mail, chat messages and board posts carry a list of them.
 * Shareables are inert: they describe, and never act. A client renders them from what they declare after checking it,
 * fetches files only from the hosts the carrying function set allows and only when shown, and does anything else (join
 * a space, add a contact) only when the user chooses to, with the user's own keys, at the thing's own origin.
 *
 * @param type The type; exactly the field of that type is present.
 * @param file For {@code file}: the file.
 * @param media For {@code file}: how to render it as media, null for a plain file.
 * @param contact For {@code contact}: the account.
 * @param link For {@code link}: the hotlink.
 */
public record Shareable(ShareableType type, FileReference file, MediaInfo media, ContactCard contact, SharedLink link)
{
    /**
     * Shares a plain file.
     *
     * @param file The file.
     * @return The shareable.
     */
    public static Shareable file(FileReference file)
    {
        return new Shareable(ShareableType.FILE, file, null, null, null);
    }

    /**
     * Shares a file as media.
     *
     * @param file The file.
     * @param media How to render it.
     * @return The shareable.
     */
    public static Shareable media(FileReference file, MediaInfo media)
    {
        return new Shareable(ShareableType.FILE, file, media, null, null);
    }

    /**
     * Shares an account as a contact.
     *
     * @param contact The card.
     * @return The shareable.
     */
    public static Shareable contact(ContactCard contact)
    {
        return new Shareable(ShareableType.CONTACT, null, null, contact, null);
    }

    /**
     * Shares a hotlink as a card.
     *
     * @param link The link.
     * @return The shareable.
     */
    public static Shareable link(SharedLink link)
    {
        return new Shareable(ShareableType.LINK, null, null, null, link);
    }

    /**
     * Shares a hotlink as a card.
     *
     * @param hotlink The hotlink.
     * @param title The sharer's name for it, null if none.
     * @return The shareable.
     */
    public static Shareable link(Hotlink hotlink, String title)
    {
        return link(new SharedLink(hotlink, title));
    }

    /**
     * Shares plain files.
     *
     * @param files The files, may be null.
     * @return The shareables.
     */
    public static List<Shareable> files(List<FileReference> files)
    {
        return files == null ? List.of() : files.stream().map(Shareable::file).toList();
    }

    /**
     * Returns every file a shareable references (the file and its preview), which the carrying function set checks
     * against the hosts it allows.
     *
     * @return The references.
     */
    public List<FileReference> references()
    {
        List<FileReference> references = new ArrayList<>(2);
        if(this.file != null)
        {
            references.add(this.file);
        }

        if(this.media != null && this.media.preview() != null)
        {
            references.add(this.media.preview());
        }

        return references;
    }

    /**
     * Returns every file of a list of shareables, previews included.
     *
     * @param items The shareables.
     * @return The references.
     */
    public static List<FileReference> references(List<Shareable> items)
    {
        return items == null ? List.of() : items.stream().flatMap(item -> item.references().stream()).toList();
    }

    /**
     * Returns the files of a list of shareables, without previews.
     *
     * @param items The shareables.
     * @return The files.
     */
    public static List<FileReference> filesOf(List<Shareable> items)
    {
        return items == null ? List.of() : items.stream().filter(item -> item.type == ShareableType.FILE && item.file != null)
                .map(Shareable::file).toList();
    }

    /**
     * Returns what kind of media the shareable is, which tells a client how to render or stream it.
     *
     * @return The media type, null for anything that is not a file shared as media.
     */
    public MediaType mediaType()
    {
        return this.type == ShareableType.FILE && this.media != null ? this.media.type() : null;
    }

    /**
     * Returns whether the shareable has the shape of its type. Unknown types are well formed (shown as unsupported).
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        if(this.type == null)
        {
            return false;
        }

        return switch(this.type)
        {
            case FILE -> this.file != null && this.contact == null && this.link == null && (this.media == null || this.media.isWellFormed());
            case CONTACT -> this.contact != null && this.file == null && this.media == null && this.link == null && this.contact.isWellFormed();
            case LINK -> this.link != null && this.file == null && this.media == null && this.contact == null && this.link.isWellFormed();
            case UNKNOWN -> true;
        };
    }
}
