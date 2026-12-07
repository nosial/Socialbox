package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageAlias;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.List;
import java.util.Map;

/**
 * A message being written. Drafts are kept in the sealed {@code inbox.drafts} collection; attachments are files
 * already uploaded to the account's own server.
 *
 * @param type The message type, {@code inbox.mail} for mail.
 * @param to The primary recipients.
 * @param cc The copied recipients.
 * @param bcc The blind copied recipients.
 * @param subject The subject, may be null.
 * @param text The plain text body, may be null.
 * @param html The HTML body, may be null.
 * @param content The type's content for types other than mail, null for mail.
 * @param items What the message shares (files, media, contacts, spaces).
 * @param inReplyTo The message id answered, null if none.
 * @param references The thread's message ids, oldest first.
 * @param threadUuid The thread, null to start one.
 * @param aliases Identities of other networks the message speaks for or names.
 */
public record MailDraft(InboxMessageType type, List<PeerAddress> to, List<PeerAddress> cc, List<PeerAddress> bcc, String subject, String text,
                        String html, Map<String, Object> content, List<Shareable> items, UUID inReplyTo, List<UUID> references,
                        UUID threadUuid, List<MessageAlias> aliases)
{
    /**
     * Normalizes the lists.
     */
    public MailDraft
    {
        type = type == null ? InboxMessageType.MAIL : type;
        to = to == null ? List.of() : List.copyOf(to);
        cc = cc == null ? List.of() : List.copyOf(cc);
        bcc = bcc == null ? List.of() : List.copyOf(bcc);
        items = items == null ? List.of() : List.copyOf(items);
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        references = references == null ? List.of() : List.copyOf(references);
    }

    /**
     * Creates a plain mail.
     *
     * @param to The recipients.
     * @param subject The subject.
     * @param text The text.
     * @return The draft.
     */
    public static MailDraft mail(List<PeerAddress> to, String subject, String text)
    {
        return new MailDraft(InboxMessageType.MAIL, to, null, null, subject, text, null, null, null, null, null, null, null);
    }

    /**
     * Creates a notification, as hosts and bots send them; recipients stack notifications of the same thread.
     *
     * @param to The recipients.
     * @param content What it says, and the actions it offers.
     * @param threadUuid The thread it stacks in (see {@code NotificationsMethods.threadUuid}), may be null.
     * @return The draft.
     */
    public static MailDraft notification(List<PeerAddress> to, NotificationContent content, UUID threadUuid)
    {
        return new MailDraft(InboxMessageType.NOTIFICATION, to, null, null, content.title(), content.text(), null,
                Codec.toMap(content), null, null, null, threadUuid, null);
    }

    /**
     * Returns a copy with other recipients.
     *
     * @param to The primary recipients.
     * @param cc The copied recipients.
     * @param bcc The blind copied recipients.
     * @return The copy.
     */
    public MailDraft withRecipients(List<PeerAddress> to, List<PeerAddress> cc, List<PeerAddress> bcc)
    {
        return new MailDraft(this.type, to, cc, bcc, this.subject, this.text, this.html, this.content, this.items, this.inReplyTo, this.references, this.threadUuid, this.aliases);
    }

    /**
     * Returns a copy with attachments.
     *
     * @param attachments The files the message shares.
     * @return The copy.
     */
    public MailDraft withAttachments(List<FileReference> attachments)
    {
        return this.withItems(Shareable.files(attachments));
    }

    /**
     * Returns a copy sharing other things.
     *
     * @param items The shareables.
     * @return The copy.
     */
    public MailDraft withItems(List<Shareable> items)
    {
        return new MailDraft(this.type, this.to, this.cc, this.bcc, this.subject, this.text, this.html, this.content, items, this.inReplyTo,
                this.references, this.threadUuid, this.aliases);
    }

    /**
     * Returns a copy speaking for identities of other networks (a bridge's {@code from}).
     *
     * @param aliases The aliases.
     * @return The copy.
     */
    public MailDraft withAliases(List<MessageAlias> aliases)
    {
        return new MailDraft(this.type, this.to, this.cc, this.bcc, this.subject, this.text, this.html, this.content, this.items, this.inReplyTo,
                this.references, this.threadUuid, aliases);
    }

    /**
     * Returns every file the draft references (shared files and their previews).
     *
     * @return The references.
     */
    public List<FileReference> attachments()
    {
        return Shareable.references(this.items);
    }

    /**
     * Starts a reply in the same thread (inbox section 1). It answers the message, lists the thread's references and
     * keeps its {@code thread_uuid}, so every client groups the conversation the same way. Any message type may be
     * answered; the reply is ordinary mail.
     *
     * @param original The message answered.
     * @param self The replying account.
     * @param all Whether to answer everyone the message went to (not only its sender).
     * @param subjectPrefix The prefix of the subject, for example {@code "RE: "}; null keeps the subject.
     * @param text The reply's text, may be null.
     * @return The draft.
     */
    public static MailDraft replyTo(Message original, PeerAddress self, boolean all, String subjectPrefix, String text)
    {
        List<PeerAddress> to = new ArrayList<>();
        List<PeerAddress> cc = new ArrayList<>();
        if(original.from().equals(self))
        {
            to.addAll(original.to());
        }
        else
        {
            to.add(original.from());
        }

        if(all)
        {
            Set<PeerAddress> others = new LinkedHashSet<>(original.to());
            others.addAll(original.cc());
            others.remove(self);
            to.forEach(others::remove);
            cc.addAll(others);
        }

        List<UUID> references = new ArrayList<>(original.referenceUuids());
        references.add(original.messageUuid());
        return new MailDraft(InboxMessageType.MAIL, to, cc, null, prefixed(subjectPrefix, original.subject()), text, null, null, null,
                original.messageUuid(), references, original.threadUuid() == null ? original.messageUuid() : original.threadUuid(), null);
    }

    /**
     * Starts a forward, which is a new conversation (a thread of its own) to new recipients, referencing the forwarded
     * message.
     *
     * @param original The message forwarded.
     * @param subjectPrefix The prefix of the subject, for example {@code "FW: "}; null keeps the subject.
     * @param text The forward's text, may be null.
     * @param files The attachments to carry on (hosted on the forwarding account's server).
     * @return The draft, without recipients.
     */
    public static MailDraft forwardOf(Message original, String subjectPrefix, String text, List<FileReference> files)
    {
        return new MailDraft(InboxMessageType.MAIL, null, null, null, prefixed(subjectPrefix, original.subject()), text, null, null,
                Shareable.files(files == null ? List.of() : files), null, List.of(original.messageUuid()), null, null);
    }

    /**
     * Returns the subject with the given prefix, adding it only when the subject does not already start with it,
     * ignoring case. A null subject is treated as an empty string, and a null prefix leaves the subject unchanged.
     *
     * @param prefix The prefix to add, or null to leave the subject unchanged.
     * @param subject The subject to prefix, may be null.
     * @return The subject with the prefix applied when needed.
     */
    private static String prefixed(String prefix, String subject)
    {
        String base = subject == null ? "" : subject;
        return prefix == null || base.regionMatches(true, 0, prefix, 0, prefix.length()) ? base : prefix + base;
    }
}
