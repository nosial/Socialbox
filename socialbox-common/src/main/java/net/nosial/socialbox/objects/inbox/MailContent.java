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

package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The content of an {@code inbox.mail} message.
 *
 * @param text The body, {@link TextFormat#RICH} markup whose images are files of the message's items; may
 *             be null.
 * @param replyTo The accounts replies go to in place of the sender, at most {@link #MAX_REPLY_TO}; empty for the sender.
 * @param readReceipt Whether the sender asks for a read receipt, which each recipient chooses to send or not.
 */
public record MailContent(String text, List<PeerAddress> replyTo, boolean readReceipt)
{
    public static final int MAX_REPLY_TO = 16;

    /**
     * Normalizes the list, keeping what a sender sealed as it is (null entries included), since {@link #replyTargets()}
     * ignores a malformed list rather than refusing the mail.
     */
    public MailContent
    {
        replyTo = replyTo == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(replyTo));
    }

    /**
     * Creates mail content with only a body.
     *
     * @param text The body, may be null.
     */
    public MailContent(String text)
    {
        this(text, null, false);
    }

    /**
     * Returns where replies go, which is {@code replyTo} when it is well formed (at most {@link #MAX_REPLY_TO} accounts,
     * no hosts), otherwise empty, so a reply goes to the sender.
     *
     * @return The accounts, empty for the sender.
     */
    public List<PeerAddress> replyTargets()
    {
        boolean valid = this.replyTo.size() <= MAX_REPLY_TO && this.replyTo.stream().allMatch(address -> address != null && !address.isHost());
        return valid ? this.replyTo : List.of();
    }

    /**
     * Returns the body as a reader shows it, parsed as Rich markup. Its buttons are live only when a bot wrote it.
     *
     * @param items The message's items, which hold its images.
     * @param author The verified sender, never an alias.
     * @return The nodes.
     */
    public List<Markup.Node> body(List<Shareable> items, PeerAddress author)
    {
        return Markup.render(this.text, TextFormat.RICH, items, author);
    }

    /**
     * Returns the body without its markup.
     *
     * @return The plain text, or null.
     */
    public String plainText()
    {
        return Markup.plainText(this.text, TextFormat.RICH);
    }
}
