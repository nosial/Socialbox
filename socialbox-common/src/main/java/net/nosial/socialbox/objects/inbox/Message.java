package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.enums.inbox.InboxMessageType;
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
 * type defines ({@code text} and {@code html} for {@code inbox.mail}, an invitation for a chat invite, ...), so new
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
 */
public record Message(InboxMessageType type, UUID messageUuid, UUID threadUuid, PeerAddress from, List<PeerAddress> to,
                      List<PeerAddress> cc, List<PeerAddress> bcc, String subject, long time, UUID inReplyToUuid, List<UUID> referenceUuids,
                      Map<String, Object> content, List<Shareable> items,
                      List<MessageAlias> aliases)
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
