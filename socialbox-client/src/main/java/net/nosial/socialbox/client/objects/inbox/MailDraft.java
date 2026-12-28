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

import net.nosial.socialbox.objects.contacts.SharedPass;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.inbox.AliasRole;
import net.nosial.socialbox.enums.inbox.Importance;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.inbox.MailContent;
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
 * @param text The body, Rich markup for mail; for other types the summary's snippet source. May be null.
 * @param content The type's content for types other than mail, null for mail.
 * @param items What the message shares (files, media, contacts, spaces).
 * @param inReplyTo The message id answered, null if none.
 * @param references The thread's message ids, oldest first.
 * @param threadUuid The thread, null to start one.
 * @param aliases Identities of other networks the message speaks for or names.
 * @param replyTo For mail, the accounts replies go to in place of the sender; empty for the sender.
 * @param readReceipt For mail, whether to ask the recipients for a read receipt.
 * @param importance How much the message matters, null for normal.
 * @param passes Scoped passes for the thread, which reach recipients who are hidden from this account.
 */
public record MailDraft(InboxMessageType type, List<PeerAddress> to, List<PeerAddress> cc, List<PeerAddress> bcc, String subject, String text,
                        Map<String, Object> content, List<Shareable> items, UUID inReplyTo, List<UUID> references,
                        UUID threadUuid, List<MessageAlias> aliases, List<PeerAddress> replyTo, boolean readReceipt, Importance importance,
                        List<SharedPass> passes)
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
        replyTo = replyTo == null ? List.of() : List.copyOf(replyTo);
        passes = passes == null ? List.of() : List.copyOf(passes);
    }

    /**
     * Creates a mail draft with the specified message type, recipients, content, shared items,
     * threading information, and aliases. Reply-to recipients, read receipt request, importance,
     * and passes are left unset or at their default values.
     *
     * @param type The message type.
     * @param to The primary recipients.
     * @param cc The copied recipients.
     * @param bcc The blind copied recipients.
     * @param subject The message subject.
     * @param text The plain text message body.
     * @param content Additional structured content for the message.
     * @param items The shareable items included with the message.
     * @param inReplyTo The message this draft replies to, or null if it is not a reply.
     * @param references The referenced message identifiers for the conversation.
     * @param threadUuid The thread identifier used to group related messages.
     * @param aliases The aliases used to represent identities from other networks.
     */
    public MailDraft(InboxMessageType type, List<PeerAddress> to, List<PeerAddress> cc, List<PeerAddress> bcc, String subject, String text,
                     Map<String, Object> content, List<Shareable> items, UUID inReplyTo, List<UUID> references, UUID threadUuid, List<MessageAlias> aliases)
    {
        this(type, to, cc, bcc, subject, text, content, items, inReplyTo, references, threadUuid, aliases, null, false, null, null);
    }

    /**
     * Returns a copy with scoped passes for the draft's thread.
     *
     * @param passes The passes.
     * @return The copy.
     */
    public MailDraft withPasses(List<SharedPass> passes)
    {
        return new MailDraft(this.type, this.to, this.cc, this.bcc, this.subject, this.text, this.content, this.items, this.inReplyTo, this.references,
                this.threadUuid, this.aliases, this.replyTo, this.readReceipt, this.importance, passes);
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
        return new MailDraft(InboxMessageType.MAIL, to, null, null, subject, text, null, null, null, null, null, null);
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
        return new MailDraft(InboxMessageType.NOTIFICATION, to, null, null, content.title(), content.text(),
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
        return new MailDraft(this.type, to, cc, bcc, this.subject, this.text, this.content, this.items, this.inReplyTo, this.references, this.threadUuid, this.aliases,
                this.replyTo, this.readReceipt, this.importance, this.passes);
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
        return new MailDraft(this.type, this.to, this.cc, this.bcc, this.subject, this.text, this.content, items, this.inReplyTo,
                this.references, this.threadUuid, this.aliases, this.replyTo, this.readReceipt, this.importance, this.passes);
    }

    /**
     * Returns a copy speaking for identities of other networks (a bridge's {@code from}).
     *
     * @param aliases The aliases.
     * @return The copy.
     */
    public MailDraft withAliases(List<MessageAlias> aliases)
    {
        return new MailDraft(this.type, this.to, this.cc, this.bcc, this.subject, this.text, this.content, this.items, this.inReplyTo,
                this.references, this.threadUuid, aliases, this.replyTo, this.readReceipt, this.importance, this.passes);
    }

    /**
     * Returns a copy whose replies go to other accounts.
     *
     * @param replyTo The accounts, empty for the sender.
     * @return The copy.
     */
    public MailDraft withReplyTo(List<PeerAddress> replyTo)
    {
        return new MailDraft(this.type, this.to, this.cc, this.bcc, this.subject, this.text, this.content, this.items, this.inReplyTo,
                this.references, this.threadUuid, this.aliases, replyTo, this.readReceipt, this.importance, this.passes);
    }

    /**
     * Returns a copy that asks for read receipts, or does not.
     *
     * @param readReceipt Whether to ask.
     * @return The copy.
     */
    public MailDraft withReadReceipt(boolean readReceipt)
    {
        return new MailDraft(this.type, this.to, this.cc, this.bcc, this.subject, this.text, this.content, this.items, this.inReplyTo,
                this.references, this.threadUuid, this.aliases, this.replyTo, readReceipt, this.importance, this.passes);
    }

    /**
     * Returns a copy of another importance.
     *
     * @param importance The importance, null for normal.
     * @return The copy.
     */
    public MailDraft withImportance(Importance importance)
    {
        return new MailDraft(this.type, this.to, this.cc, this.bcc, this.subject, this.text, this.content, this.items, this.inReplyTo,
                this.references, this.threadUuid, this.aliases, this.replyTo, this.readReceipt, importance, this.passes);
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
     * Starts a reply in the same thread. It answers the message, lists the thread's references and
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
        List<MessageAlias> aliases = new ArrayList<>();
        if(original.from().equals(self))
        {
            to.addAll(original.to());
            original.aliases().stream().filter(alias -> alias.role() == AliasRole.TO || (all && alias.role() == AliasRole.CC)).forEach(aliases::add);
        }
        else
        {
            // Reply-To never sends the reply back to the replier, and names each account once
            List<PeerAddress> replyTo = original.type() == InboxMessageType.MAIL ? Codec.convert(original.content(), MailContent.class).replyTargets().stream()
                    .filter(address -> !address.equals(self)).distinct().toList() : List.of();
            to.addAll(replyTo.isEmpty() ? List.of(original.from()) : replyTo);
            if(replyTo.isEmpty())
            {
                // A bridge reads the from alias of a reply to learn where to relay it; only the bridge itself gets it
                original.aliases().stream().filter(alias -> alias.role() == AliasRole.FROM).forEach(alias -> aliases.add(new MessageAlias(AliasRole.TO, alias.alias())));
            }
            if(all)
            {
                original.aliases().stream().filter(alias -> alias.role() == AliasRole.TO || alias.role() == AliasRole.CC)
                        .forEach(alias -> aliases.add(new MessageAlias(AliasRole.CC, alias.alias())));
            }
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
        return new MailDraft(InboxMessageType.MAIL, to, cc, null, prefixed(subjectPrefix, original.subject()), text, null, null,
                original.messageUuid(), references, original.threadUuid() == null ? original.messageUuid() : original.threadUuid(), aliases).withPasses(original.passes());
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
        return new MailDraft(InboxMessageType.MAIL, null, null, null, prefixed(subjectPrefix, original.subject()), text, null,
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
