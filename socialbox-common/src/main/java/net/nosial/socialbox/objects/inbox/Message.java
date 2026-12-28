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

import net.nosial.socialbox.objects.contacts.SharedPass;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A message, sealed as the body of every delivery of it. Its fields are those of mail; {@code content} holds what its
 * type defines ({@code text} for {@code inbox.mail}, an invitation for a chat invite, ...), so new
 * types need no new envelope. Bcc recipients are never listed in {@code to} or {@code cc}: each Bcc recipient's own
 * copy lists only that recipient in {@code bcc}, and the sender's own copy lists all of them.
 *
 * @param type The message type.
 * @param messageUuid The message (16 random bytes), shared by all of its deliveries.
 * @param threadUuid The thread (16 bytes): the message id of the thread's first message.
 * @param from The sender.
 * @param to The primary recipients.
 * @param cc The copied recipients.
 * @param bcc The blind copied recipients this copy may know of.
 * @param subject The subject, may be null.
 * @param time When it was sent (ms).
 * @param inReplyToUuid The message id it answers, may be null.
 * @param referenceUuids The message ids of the thread it answers, oldest first.
 * @param content The type's content.
 * @param items What the message shares (files, media, contacts, spaces); its files are hosted on the sender's server.
 * @param aliases Identities of other networks the message speaks for or names (a bridge's {@code from}); they never
 *                replace {@code from}.
 * @param standing The sender's standing as its home server signed it, which shows whose key signed the message once the
 *                 account is gone, may be null.
 * @param passes Scoped passes of the other recipients in {@code to} and {@code cc} and of those replies go to, for this thread. They
 *               never name a blind copied recipient.
 */
public record Message(InboxMessageType type, UUID messageUuid, UUID threadUuid, PeerAddress from, List<PeerAddress> to,
                      List<PeerAddress> cc, List<PeerAddress> bcc, String subject, long time, UUID inReplyToUuid, List<UUID> referenceUuids,
                      Map<String, Object> content, List<Shareable> items,
                      List<MessageAlias> aliases, Standing standing, List<SharedPass> passes)
{
    /**
     * Normalizes the lists.
     */
    public Message
    {
        to = to == null ? List.of() : List.copyOf(to);
        cc = cc == null ? List.of() : List.copyOf(cc);
        bcc = bcc == null ? List.of() : List.copyOf(bcc);
        referenceUuids = referenceUuids == null ? List.of() : List.copyOf(referenceUuids);
        content = content == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(content));
        items = items == null ? List.of() : List.copyOf(items);
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        passes = passes == null ? List.of() : List.copyOf(passes);
    }

    /**
     * Creates a message with the specified type, identifiers, participants, content, shared items, and aliases.
     *
     * @param type the message type
     * @param messageUuid the unique identifier of the message
     * @param threadUuid the unique identifier of the thread containing the message
     * @param from the sender address
     * @param to the primary recipient addresses
     * @param cc the carbon-copy recipient addresses
     * @param bcc the blind-carbon-copy recipient addresses
     * @param subject the message subject
     * @param time the message timestamp
     * @param inReplyToUuid the identifier of the message this message replies to
     * @param referenceUuids the identifiers of messages referenced by this message
     * @param content the message content
     * @param items the shareable items carried by the message
     * @param aliases the aliases associated with the message
     */
    public Message(InboxMessageType type, UUID messageUuid, UUID threadUuid, PeerAddress from, List<PeerAddress> to, List<PeerAddress> cc, List<PeerAddress> bcc,
                   String subject, long time, UUID inReplyToUuid, List<UUID> referenceUuids, Map<String, Object> content, List<Shareable> items, List<MessageAlias> aliases)
    {
        this(type, messageUuid, threadUuid, from, to, cc, bcc, subject, time, inReplyToUuid, referenceUuids, content, items, aliases, null, null);
    }

    /**
     * Returns every file the message references (shared files and their previews), which must all be hosted on the
     * sender's server.
     *
     * @return The references.
     */
    public List<FileReference> attachments()
    {
        return Shareable.references(this.items);
    }
}
