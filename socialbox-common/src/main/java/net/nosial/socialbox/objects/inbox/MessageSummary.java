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

import net.nosial.socialbox.enums.inbox.Importance;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.inbox.SharedCategory;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;

import java.util.UUID;

/**
 * The small part of a message a mailbox lists without loading bodies, sealed with the stamp in every delivery.
 *
 * @param type The message type.
 * @param from The sender.
 * @param subject The subject, may be null.
 * @param time When it was sent (ms), equal to the stamp's time.
 * @param snippet The start of the text, may be null.
 * @param attachments The number of attachments.
 * @param threadUuid The thread the message belongs to (16 bytes), the message id of its first message.
 * @param messageUuid The message (16 bytes).
 * @param shared What the message mainly shares (its first shareable), so clients file it under Shared before
 *               opening the body; null if it shares nothing.
 * @param pass The sender's contact pass for this recipient, with its grant, on the first message the sender writes to
 *             it, so the recipient can resolve the sender and reply; null otherwise.
 * @param importance How much the message matters in the sender's word, null for normal.
 */
public record MessageSummary(InboxMessageType type, PeerAddress from, String subject, long time, String snippet, int attachments, UUID threadUuid,
                             UUID messageUuid, SharedCategory shared, ReachPass pass, Importance importance)
{
    /**
     * Creates a message summary with normal importance.
     *
     * @param type The message type.
     * @param from The sender.
     * @param subject The subject, may be null.
     * @param time When the message was sent, in milliseconds.
     * @param snippet The start of the message text, may be null.
     * @param attachments The number of attachments.
     * @param threadUuid The thread the message belongs to.
     * @param messageUuid The message identifier.
     * @param shared What the message mainly shares, or null if it shares nothing.
     * @param pass The sender's contact pass for this recipient, or null if none.
     */
    public MessageSummary(InboxMessageType type, PeerAddress from, String subject, long time, String snippet, int attachments, UUID threadUuid,
                          UUID messageUuid, SharedCategory shared, ReachPass pass)
    {
        this(type, from, subject, time, snippet, attachments, threadUuid, messageUuid, shared, pass, null);
    }

    /**
     * Returns a copy of this message summary with the specified sender contact pass.
     *
     * @param pass The sender's contact pass for this recipient, or null if none.
     * @return A message summary with the specified pass and the same remaining values as this summary.
     */
    public MessageSummary withPass(ReachPass pass)
    {
        return new MessageSummary(this.type, this.from, this.subject, this.time, this.snippet, this.attachments, this.threadUuid, this.messageUuid,
                this.shared, pass, this.importance);
    }
}
