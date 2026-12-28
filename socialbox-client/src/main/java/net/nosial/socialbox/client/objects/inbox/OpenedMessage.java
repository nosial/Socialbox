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

package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.Shareable;
import net.nosial.socialbox.objects.inbox.MailContent;
import net.nosial.socialbox.objects.inbox.Message;

import java.util.List;

/**
 * An opened message, with the entry, the verified message, and its attachments that may be fetched.
 *
 * @param entry The mailbox entry.
 * @param message The message.
 * @param mail The mail content for {@code inbox.mail}, null for other types.
 * @param attachments The files of {@code items}.
 * @param items What the message shares, checked to be well formed, with every file on the sender's own server (others
 *              are dropped, since a client fetches files only from the sender's domain).
 */
public record OpenedMessage(MailboxEntry entry, Message message, MailContent mail, List<FileReference> attachments, List<Shareable> items)
{
}
