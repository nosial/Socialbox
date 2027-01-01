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

package net.nosial.socialbox.client.methods;

import java.util.function.Function;
import net.nosial.socialbox.objects.contacts.SharedPass;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.classes.FolderTree;
import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.InboxCryptography;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.classes.AccountVerifier;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.classes.Retries;
import net.nosial.socialbox.client.objects.inbox.ContactRule;
import net.nosial.socialbox.client.objects.inbox.InboxPreferences;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailFolder;
import net.nosial.socialbox.client.objects.inbox.MailLabel;
import net.nosial.socialbox.client.objects.inbox.MailRule;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.MailboxState;
import net.nosial.socialbox.client.objects.inbox.MessageVerification;
import net.nosial.socialbox.client.objects.inbox.MutedThread;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.client.objects.inbox.SendResult;
import net.nosial.socialbox.client.objects.inbox.SentReceipts;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.enums.inbox.AliasRole;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.inbox.SharedCategory;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.Folder;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.InboxBody;
import net.nosial.socialbox.objects.inbox.InboxChange;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.inbox.InboxReceipt;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import net.nosial.socialbox.objects.inbox.InboxStamp;
import net.nosial.socialbox.objects.inbox.MailContent;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageAlias;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.inbox.ReadReceipt;
import net.nosial.socialbox.objects.portable.EmbeddedFile;
import net.nosial.socialbox.objects.portable.MailFileInterface;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class InboxMethods extends AbstractMethods
{
    private static final long DELIVERY_KEYS_KEPT = 30L * 24 * 60 * 60 * 1000;
    public static final String STATE = FunctionSet.INBOX.collection("state");
    public static final String FOLDERS = FunctionSet.INBOX.collection("folders");
    public static final String DRAFTS = FunctionSet.INBOX.collection("drafts");
    public static final String DELIVERIES = FunctionSet.INBOX.collection("deliveries");
    public static final String PREFERENCES = FunctionSet.INBOX.collection("preferences");
    public static final String MUTES = FunctionSet.INBOX.collection("mutes");
    public static final String ARRIVALS = FunctionSet.INBOX.collection("arrivals");
    public static final String LABELS = FunctionSet.INBOX.collection("labels");
    public static final String RULES = FunctionSet.INBOX.collection("rules");
    public static final String RECEIPTS = FunctionSet.INBOX.collection("receipts");
    private static final int MAX_ARRIVALS_PER_DAY = 100_000;
    private static final String ROUTING = "routing";
    private static final String CONTACT = "contact:";
    private static final int STANDING_ROOM = 16 * 1024;
    private static final int SNIPPET_LENGTH = 160;
    private static final int SUBJECT_LENGTH = 500;
    private static final int ALERT_RETRIES = 2;
    private static final long ALERT_SPREAD = 4_000;
    private static final long RECEIPT_RETRY = 7L * 86_400_000;

    private final Object lock;
    private final Map<UUID, MailboxEntry> entries;
    private final Object rulesLock = new Object();
    private List<MailRule> rules = List.of();
    private long rulesHead = Long.MIN_VALUE;
    private long cursor;
    private long settled;
    private long archived;

    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public InboxMethods(SocialboxClient client)
    {
        super(client);
        this.lock = new Object();
        this.entries = new LinkedHashMap<>();
    }

    /**
     * Sends sealed deliveries.
     *
     * @param deliveries The deliveries.
     * @return Their outcomes. A delivery the server calls delivered without a valid receipt from the recipient's
     *         domain is answered as failed.
     */
    public List<DeliveryResult> send(List<Delivery> deliveries)
    {
        return this.checkReceipts(List.of(this.client.outbox().call(this.client, StandardMethod.INBOX_SEND, parameters("deliveries", deliveries), DeliveryResult[].class)));
    }

    /**
     * Lists mailbox items changed after a cursor.
     *
     * @param after The cursor, 0 for everything.
     * @param limit The page size, null for the server's.
     * @return The page.
     */
    public CursorPage<InboxItem> list(long after, Integer limit)
    {
        return this.call(StandardMethod.INBOX_LIST, parameters("after", after, "limit", limit), new TypeReference<>() {});
    }

    /**
     * Returns sealed bodies.
     *
     * @param itemUuids The items.
     * @return The bodies.
     */
    public List<InboxBody> get(List<UUID> itemUuids)
    {
        return List.of(this.call(StandardMethod.INBOX_GET, parameters("item_uuids", itemUuids), InboxBody[].class));
    }

    /**
     * Deletes mailbox items for good.
     *
     * @param itemUuids The items.
     * @return The changes.
     */
    public List<InboxChange> delete(List<UUID> itemUuids)
    {
        return List.of(this.call(StandardMethod.INBOX_DELETE, parameters("item_uuids", itemUuids), InboxChange[].class));
    }

    /**
     * Returns the outcomes of queued deliveries to other domains.
     *
     * @param deliveryUuids The deliveries.
     * @return The outcomes, checked like those of {@link #send}.
     */
    public List<DeliveryResult> listDeliveries(List<UUID> deliveryUuids)
    {
        return this.checkReceipts(List.of(this.call(StandardMethod.INBOX_LIST_DELIVERIES, parameters("delivery_uuids", deliveryUuids), DeliveryResult[].class)));
    }

    /**
     * Checks the receipts of delivered outcomes. A receipt must name the outcome's recipient and
     * delivery, be in the tree it claims, and its root must be signed by a host key trusted for the recipient's domain.
     * Each root is checked once. An outcome that fails is answered as failed, so a sender's own server cannot claim a
     * delivery that never happened.
     */
    private List<DeliveryResult> checkReceipts(List<DeliveryResult> results)
    {
        Map<String, Boolean> roots = new HashMap<>();
        List<DeliveryResult> checked = new ArrayList<>(results.size());
        for(DeliveryResult result : results)
        {
            InboxReceipt receipt = result.receipt();
            boolean valid = result.status() != DeliveryStatus.DELIVERED || (receipt != null && result.recipient() != null &&
                    result.recipient().equals(receipt.recipient()) && Objects.equals(result.deliveryUuid(), receipt.deliveryUuid()) &&
                    receipt.isWellFormed() && receipt.signature() != null &&
                    roots.computeIfAbsent(Base64Url.encode(receipt.hash()) + "|" + Base64Url.encode(receipt.signature()), key -> this.trustedRoot(receipt)));
            checked.add(valid ? result : new DeliveryResult(result.deliveryUuid(), result.recipient(), DeliveryStatus.FAILED,
                    StandardError.INVALID_SIGNATURE.getCode(), "The delivery has no valid receipt from its recipient's domain", null, result.updated()));
        }

        return checked;
    }

    /**
     * Whether a receipt root is signed by a host key trusted for the recipient's domain.
     */
    private boolean trustedRoot(InboxReceipt receipt)
    {
        try
        {
            return receipt.verifySignature() && this.client.getResolver().isTrustedKey(receipt.recipient().domain(), receipt.hostKey());
        }
        catch(SocialboxException | IllegalArgumentException e)
        {
            return false;
        }
    }

    /**
     * Returns which categories of messages the account accepts; the server refuses the others.
     *
     * @return The settings.
     */
    public InboxSettings getSettings()
    {
        return this.call(StandardMethod.INBOX_GET_SETTINGS, Map.of(), InboxSettings.class);
    }

    /**
     * Changes which categories of messages the account accepts. Every session learns of it from an
     * {@code inbox.settings} event.
     *
     * @param settings The settings.
     * @return The settings now in force.
     */
    public InboxSettings setSettings(InboxSettings settings)
    {
        return this.call(StandardMethod.INBOX_SET_SETTINGS, parameters("message", settings.message(), "share", settings.share(), "invitation",
                settings.invitation(), "notification", settings.notification(), "retention", settings.retention(), "bots", settings.bots()), InboxSettings.class);
    }

    /**
     * Sends a message to its recipients and files the account's own copy in Sent. A recipient whose account is gone or
     * cannot be reached is listed as failed in the outcome, and the others get the message.
     *
     * @param draft The message.
     * @return The outcome.
     * @throws SocialboxException If no other account could be reached.
     * @throws VerificationException If a recipient's keys no longer match the contact pin.
     * @throws IllegalArgumentException If the draft has no recipient, too many or attachments hosted elsewhere.
     */
    public SendResult send(MailDraft draft)
    {
        PeerAddress self = this.client.requireAddress();
        TextFormat format = draft.type() == InboxMessageType.MAIL ? TextFormat.RICH : TextFormat.BASIC;
        Set<PeerAddress> recipients = new LinkedHashSet<>();
        recipients.addAll(draft.to());
        recipients.addAll(draft.cc());
        recipients.addAll(draft.bcc());
        if(recipients.isEmpty() || recipients.stream().anyMatch(PeerAddress::isHost))
        {
            throw new IllegalArgumentException("A message needs recipients, and hosts are not recipients");
        }

        int max = ProtocolConstant.MAX_RECIPIENTS.getInt();
        if(recipients.size() + 1 > max)
        {
            throw new IllegalArgumentException("A message may have at most " + (max - 1) + " recipients on this server");
        }

        if(draft.replyTo().size() > MailContent.MAX_REPLY_TO || draft.replyTo().stream().anyMatch(PeerAddress::isHost))
        {
            throw new IllegalArgumentException("Replies go to at most " + MailContent.MAX_REPLY_TO + " accounts, and never to hosts");
        }

        // Attachments are the sender's own files, so recipients never contact a third party
        for(FileReference attachment : draft.attachments())
        {
            if(!attachment.isAt(this.client.getAddress()))
            {
                throw new IllegalArgumentException("Attachments must be the sender's own files: " + attachment.name());
            }
        }

        Map<PeerAddress, ReachPass> shared = new HashMap<>();
        draft.passes().stream().filter(pass -> pass.isFor(draft.threadUuid())).forEach(pass -> shared.put(pass.account(), pass.pass()));
        shared.forEach(this.client.contacts()::lend);
        Map<PeerAddress, AccountState> reached = new LinkedHashMap<>();
        List<DeliveryResult> missed = new ArrayList<>();
        RuntimeException failure = null;
        for(PeerAddress recipient : recipients)
        {
            try
            {
                reached.put(recipient, this.resolveRecipient(self, recipient));
            }
            catch(SocialboxException | VerificationException e)
            {
                if(e instanceof VerificationException changed && !changed.is(VerificationException.Reason.ACCOUNT_REPLACED))
                {
                    throw e;
                }

                // An account that is gone or cannot be reached keeps nobody else from the message
                failure = failure == null ? e : failure;
                missed.add(new DeliveryResult(Uuids.generate(), recipient, DeliveryStatus.FAILED, (e instanceof SocialboxException error ? error.getError() :
                        StandardError.RECIPIENT_NOT_FOUND).getCode(), e.getMessage(), null, System.currentTimeMillis()));
            }
        }

        List<PeerAddress> others = reached.keySet().stream().filter(recipient -> !recipient.equals(self)).toList();
        if(failure != null && others.isEmpty())
        {
            throw failure;
        }

        for(FileReference attachment : draft.attachments())
        {
            if(!others.isEmpty())
            {
                this.client.files().grant(attachment.fileUuid(), others);
            }
        }

        long now = System.currentTimeMillis();
        UUID messageUuid = Uuids.generate();
        UUID threadUuid = draft.threadUuid() == null ? messageUuid : draft.threadUuid();
        Map<String, Object> content = draft.type() == InboxMessageType.MAIL ? Codec.toMap(new MailContent(draft.text(), draft.replyTo(), draft.readReceipt())) : draft.content();
        String subject = draft.subject() == null || draft.subject().length() <= SUBJECT_LENGTH ? draft.subject() : draft.subject().substring(0, SUBJECT_LENGTH);
        MessageSummary summary = new MessageSummary(draft.type(), self, subject, now, snippet(Markup.plainText(draft.text(), format)), draft.items().size(), threadUuid, messageUuid,
                SharedCategory.of(draft.items()), null, draft.importance());
        // Whoever answers everyone reaches the hidden ones among them with these. Blind copied recipients are never named
        List<SharedPass> passes = draft.type() != InboxMessageType.MAIL || others.size() < 2 ? List.of() :
                Stream.of(draft.to(), draft.cc(), draft.replyTo()).flatMap(List::stream).distinct().filter(recipient -> !recipient.equals(self))
                        .map(recipient -> this.sharedPass(recipient, threadUuid, shared.get(recipient))).filter(Objects::nonNull).toList();
        boolean fits = Codec.encode(Encoding.MSGPACK, new Message(draft.type(), messageUuid, threadUuid, self, draft.to(), draft.cc(), draft.bcc(), draft.subject(), now,
                draft.inReplyTo(), draft.references(), content, draft.items(), draft.aliases(), null, passes)).length + STANDING_ROOM <=
                ProtocolConstant.MAX_CONTENT_SIZE.getValue();
        Standing standing = others.isEmpty() || !fits ? null : this.client.getOwnStanding();
        List<Delivery> deliveries = new ArrayList<>();
        for(PeerAddress recipient : reached.keySet())
        {
            List<PeerAddress> bcc = draft.bcc().contains(recipient) && !recipient.equals(self) ? List.of(recipient) :
                    recipient.equals(self) ? draft.bcc() : List.of();
            Message message = new Message(draft.type(), messageUuid, threadUuid, self, draft.to(), draft.cc(), bcc,
                    draft.subject(), now, draft.inReplyTo(), draft.references(), content, draft.items(), draft.aliases(), standing, fits ? passes : null);
            deliveries.add(this.seal(self, recipient, summary.withPass(this.passFor(draft, recipient)), message, reached.get(recipient), shared.get(recipient)));
        }

        Delivery own = null;
        if(!recipients.contains(self))
        {
            Message sent = new Message(draft.type(), messageUuid, threadUuid, self, draft.to(), draft.cc(), draft.bcc(),
                    draft.subject(), now, draft.inReplyTo(), draft.references(), content, draft.items(), draft.aliases());
            own = this.seal(self, self, summary, sent);
            deliveries.add(own);
        }
        else
        {
            own = deliveries.stream().filter(delivery -> delivery.recipient().equals(self)).findFirst().orElseThrow();
        }

        // Written before sending, so no receipt reaches another device of this account before it
        boolean receipts = draft.type() == InboxMessageType.MAIL && draft.readReceipt() && !others.isEmpty();
        if(receipts)
        {
            this.client.sync().put(RECEIPTS, messageUuid.toString(), Codec.encode(Encoding.MSGPACK, new SentReceipts(messageUuid, now, others, null)));
        }

        List<Delivery> sealed = List.copyOf(deliveries);
        List<DeliveryResult> results;
        try
        {
            results = Retries.idempotent(() -> this.send(sealed));
        }
        catch(RuntimeException e)
        {
            if(receipts)
            {
                this.client.sync().delete(RECEIPTS, messageUuid.toString());
            }

            throw e;
        }

        UUID ownUuid = own.deliveryUuid();
        List<DeliveryResult> toOthers = Stream.concat(results.stream().filter(result -> result.deliveryUuid() == null || !result.deliveryUuid().equals(ownUuid)), missed.stream()).toList();
        try
        {
            this.setState(String.valueOf(ownUuid), new MailboxState(MailFolder.SENT, List.of(MailFolder.FLAG_SEEN), List.of()));
            if(!toOthers.isEmpty())
            {
                this.client.sync().put(DELIVERIES, ownUuid.toString(), Codec.encode(Encoding.MSGPACK, toOthers));
            }
        }
        catch(SocialboxException e)
        {
            Logger.getLogger(InboxMethods.class.getName()).log(Level.WARNING, "The message was sent, but its state could not be recorded", e);
        }

        return new SendResult(messageUuid, ownUuid, toOthers);
    }

    /**
     * Returns the scoped pass of a recipient to hand the others, made from the one this account holds, or else the one the
     * thread brought.
     */
    private SharedPass sharedPass(PeerAddress recipient, UUID threadUuid, ReachPass brought)
    {
        ReachPass own = this.client.contacts().reachPass(recipient);
        ReachPass pass = own == null ? brought : own.scoped(threadUuid);
        return pass == null ? null : new SharedPass(recipient, pass);
    }

    /**
     * Retrieves the reach pass for the specified recipient when the draft type requires one.
     *
     * @param draft the mail draft whose message type determines whether a reach pass is needed
     * @param recipient the peer address of the intended recipient
     * @return the reach pass for the recipient, or null if the draft is a contact grant or the pass cannot be retrieved
     */
    private ReachPass passFor(MailDraft draft, PeerAddress recipient)
    {
        if(draft.type() == InboxMessageType.CONTACT_GRANT)
        {
            return null;
        }

        try
        {
            return this.client.contacts().passFor(recipient);
        }
        catch(SocialboxException e)
        {
            Logger.getLogger(InboxMethods.class.getName()).log(Level.WARNING, recipient + " was not handed a reach pass", e);
            return null;
        }
    }

    /**
     * Returns the deliveries of a sent message, with their newest outcomes. Those to this server's accounts are as
     * recorded when sending, and those to other domains as the server reports them now.
     *
     * @param sent The sender's copy of the message.
     * @return The deliveries, empty if the entry is not a sent copy of this account.
     */
    public List<DeliveryResult> listSentDeliveries(MailboxEntry sent)
    {
        byte[] value = this.client.sync().get(DELIVERIES, sent.stateName());
        if(value == null)
        {
            return List.of();
        }

        List<DeliveryResult> recorded = List.of(Codec.decode(Encoding.MSGPACK, value, DeliveryResult[].class));
        List<UUID> queued = recorded.stream().filter(result -> result.status() == DeliveryStatus.QUEUED)
                .map(DeliveryResult::deliveryUuid).toList();
        if(queued.isEmpty())
        {
            return recorded;
        }

        Map<String, DeliveryResult> current = new LinkedHashMap<>();
        for(DeliveryResult result : this.listDeliveries(queued))
        {
            current.put(String.valueOf(result.deliveryUuid()), result);
        }

        return recorded.stream().map(result -> current.getOrDefault(String.valueOf(result.deliveryUuid()), result)).toList();
    }

    /**
     * Returns the state of every message that has one, by state record name.
     *
     * @return The states.
     */
    public Map<String, MailboxState> getStates()
    {
        Map<String, MailboxState> states = new LinkedHashMap<>();
        this.client.sync().getAll(STATE).forEach((name, value) -> states.put(name, decodeState(value)));
        return states;
    }

    /**
     * Shares things with peers as an {@code inbox.share} message, with an optional note. It can share files (granted to
     * them, hosted on this account's server), media, contacts, boards and chats. Recipients file it under Shared.
     *
     * @param recipients The peers.
     * @param items The shareables.
     * @param note A note, may be null.
     * @return The outcome.
     */
    public SendResult share(List<PeerAddress> recipients, List<Shareable> items, String note)
    {
        if(items == null || items.isEmpty() || items.stream().anyMatch(item -> item == null || !item.isWellFormed()))
        {
            throw new IllegalArgumentException("Share at least one well formed item");
        }

        Map<String, Object> content = new LinkedHashMap<>();
        if(note != null)
        {
            content.put("note", note);
        }

        return this.send(new MailDraft(InboxMessageType.SHARE, recipients, null, null, null, note, content, items, null, null, null, null));
    }

    /**
     * Shares files with peers as an {@code inbox.share} message. The files are granted to them and travel as the
     * message's items, with an optional note.
     *
     * @param recipients The peers.
     * @param files The files, hosted on this account's server.
     * @param note A note, may be null.
     * @return The outcome.
     */
    public SendResult shareFiles(List<PeerAddress> recipients, List<FileReference> files, String note)
    {
        return this.share(recipients, Shareable.files(files), note);
    }

    /**
     * Seals a message for delivery to the specified recipient using the recipient's
     * current encryption generation.
     *
     * @param self the address of the local sender
     * @param recipient the address of the message recipient
     * @param summary the summary metadata to include in the sealed delivery
     * @param message the message content to seal
     * @return the encrypted delivery prepared for the recipient
     * @throws SocialboxException if the recipient has no current encryption generation or cannot receive mail
     */
    private Delivery seal(PeerAddress self, PeerAddress recipient, MessageSummary summary, Message message)
    {
        // Writing to someone is a direct interaction, so they join the address book
        return this.seal(self, recipient, summary, message, this.resolveRecipient(self, recipient), null);
    }

    /**
     * Returns the verified state of an account a message goes to, which joins the address book.
     *
     * @throws SocialboxException If the account is gone, cannot be reached or has no encryption key yet.
     */
    private AccountState resolveRecipient(PeerAddress self, PeerAddress recipient)
    {
        AccountState state = recipient.equals(self) ? this.client.resolveOwnState() : this.client.contacts().remember(recipient);
        if(state.getCurrentGeneration() == null || state.getCurrentGeneration().encryptionKey() == null)
        {
            throw new SocialboxException(StandardError.RECIPIENT_NOT_FOUND, recipient + " cannot receive mail yet");
        }

        return state;
    }

    /**
     * Seals a message to the newest generation of a resolved recipient, with the pass this account holds of it or else the
     * scoped one its thread or space brought.
     */
    private Delivery seal(PeerAddress self, PeerAddress recipient, MessageSummary summary, Message message, AccountState state, ReachPass shared)
    {
        Generation generation = state.getCurrentGeneration();
        if(generation == null || generation.encryptionKey() == null)
        {
            throw new SocialboxException(StandardError.RECIPIENT_NOT_FOUND, recipient + " cannot receive mail yet");
        }

        Delivery delivery = InboxCryptography.seal(self, this.client.getIdentityKeyPair(), recipient, generation.encryptionKey(), generation.number(), summary,
                message, this.client.transparency().witness(recipient, state));
        ReachPass own = recipient.equals(self) ? null : this.client.contacts().reachPass(recipient);
        return recipient.equals(self) ? delivery : delivery.withPass(own != null ? own : shared);
    }


    /**
     * Sends device alerts about a private chat's message, whose origin cannot read whom it is for. They go to each member's own
     * server from an anonymous session, so no server learns who alerts whom, and spread over a few seconds, so the origin cannot
     * match them to the message. Unlike mail they leave no copy in Sent and add nobody to the address book. A member that cannot
     * be reached goes without.
     *
     * @param alerts What each member is told.
     * @param threadUuid The chat's alert thread.
     * @param passes Returns the scoped pass a member put in the chat, null for none.
     */
    void sendAlerts(Map<PeerAddress, NotificationContent> alerts, UUID threadUuid, Function<PeerAddress, ReachPass> passes)
    {
        PeerAddress self = this.client.requireAddress();
        Map<String, List<Delivery>> deliveries = new HashMap<>();
        for(Map.Entry<PeerAddress, NotificationContent> alert : alerts.entrySet())
        {
            PeerAddress recipient = alert.getKey();
            NotificationContent content = alert.getValue();
            long now = System.currentTimeMillis();
            UUID messageUuid = Uuids.generate();
            MessageSummary summary = new MessageSummary(InboxMessageType.ALERT, self, content.title(), now, null, 0, threadUuid, messageUuid, null, null);
            Message message = new Message(InboxMessageType.ALERT, messageUuid, threadUuid, self, List.of(recipient), List.of(), List.of(), content.title(), now, null,
                    List.of(), Codec.toMap(content), List.of(), List.of());
            try
            {
                ReachPass pass = passes.apply(recipient);
                if(pass == null)
                {
                    // Its server takes an anonymous alert with a pass only
                    continue;
                }

                this.client.contacts().lend(recipient, pass);
                // The contact pass would tell the server who is alerting, so only the chat's own goes along
                deliveries.computeIfAbsent(recipient.domain(), ignored -> new ArrayList<>()).add(this.seal(self, recipient, summary, message,
                        this.client.contacts().resolve(recipient), pass).withPass(pass));
            }
            catch(SocialboxException | CryptographyException | VerificationException e)
            {
                Logger.getLogger(InboxMethods.class.getName()).log(Level.FINE, "Could not alert " + recipient, e);
            }
        }

        deliveries.forEach((domain, batch) -> Thread.ofVirtual().name("socialbox-alerts").start(() -> this.sendAnonymously(domain, batch)));
    }

    /**
     * Sends a batch of deliveries to a domain from an anonymous session, spread over a few seconds. Each delivery is retried a few times.
     *
     * @param domain The domain.
     * @param deliveries The deliveries.
     */
    private void sendAnonymously(String domain, List<Delivery> deliveries)
    {
        Collections.shuffle(deliveries);
        SocialboxClient session = null;
        try
        {
            for(Delivery delivery : deliveries)
            {
                for(int attempt = 0; attempt <= ALERT_RETRIES; attempt++)
                {
                    Thread.sleep(ThreadLocalRandom.current().nextLong(ALERT_SPREAD / deliveries.size() + 1));
                    try
                    {
                        if(session == null || !session.isConnected())
                        {
                            if(session != null)
                            {
                                session.close();
                            }

                            session = SocialboxClient.builder().server(domain).resolver(this.client.getResolver())
                                    .via(this.client.proxies(domain) ? this.client : null).connect();
                        }

                        session.call(StandardMethod.INBOX_SEND_ALERT, Map.of("delivery", delivery), Boolean.class);
                        break;
                    }
                    catch(SocialboxException | CryptographyException | VerificationException e)
                    {
                        Logger.getLogger(InboxMethods.class.getName()).log(Level.FINE, "Could not hand an alert to " + domain, e);
                    }
                }
            }
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
        finally
        {
            if(session != null)
            {
                session.close();
            }
        }
    }

    /**
     * Opens an item of the {@code alerts} stream and checks its stamp, exactly as an item of the mailbox.
     *
     * @param item The item.
     * @return The entry, null if this account blocked its sender or what it sends.
     */
    MailboxEntry openAlert(InboxItem item)
    {
        this.client.requireKeyRing();
        MailboxEntry entry = this.openEntry(this.client.requireAddress(), item);
        return this.unwanted(List.of(entry)).isEmpty() ? entry : null;
    }
    /**
     * Brings the local view of the mailbox up to date. It lists what changed since the last call, opens new summaries
     * and verifies their stamps, and drops deleted items. If a step fails, the next call lists the same changes again.
     *
     * @return The entries that arrived or changed in this call.
     */
    public List<MailboxEntry> sync()
    {
        synchronized(this.lock)
        {
            try
            {
                List<MailboxEntry> changed = this.takeChanges();
                this.settled = this.cursor;
                return changed;
            }
            catch(RuntimeException e)
            {
                this.cursor = this.settled;
                throw e;
            }
        }
    }

    /**
     * Lists what changed since the cursor and moves it, opens what is new, and processes grants, moves, file requests and
     * receipts. The caller holds the lock.
     *
     * @return The entries that arrived or changed.
     */
    private List<MailboxEntry> takeChanges()
    {
        this.client.requireKeyRing();
        PeerAddress self = this.client.requireAddress();
        List<MailboxEntry> changed = new ArrayList<>();
        while(true)
        {
            CursorPage<InboxItem> page = this.list(this.cursor, null);
            if(page.reset())
            {
                this.entries.clear();
                this.cursor = 0;
                this.settled = 0;
                continue;
            }

            var history = this.client.getHistory();
            List<UUID> missing = new ArrayList<>();
            for(InboxItem item : page.items())
            {
                if(item.deleted())
                {
                    this.entries.remove(item.itemUuid());
                    if(history != null && item.deliveryUuid() != null)
                    {
                        if(!item.forgotten())
                        {
                            history.forgetMail(item.deliveryUuid());
                        }
                        else if(history.mail(item.deliveryUuid()) == null)
                        {
                            missing.add(item.deliveryUuid());
                        }
                    }

                    continue;
                }

                if(this.isReplay(item))
                {
                    continue;
                }

                MailboxEntry entry = this.openEntry(self, item);
                // Newest last, so a changed entry moves to the end, and the oldest beyond the window leave memory
                this.entries.remove(item.itemUuid());
                this.entries.put(item.itemUuid(), entry);
                changed.add(entry);
                int window = this.client.getInboxWindow();
                var oldest = this.entries.keySet().iterator();
                while(this.entries.size() > window && oldest.hasNext())
                {
                    oldest.next();
                    oldest.remove();
                }
            }

            if(!missing.isEmpty())
            {
                history.requestMail(missing);
            }

            this.cursor = page.cursor();
            if(!page.more())
            {
                break;
            }
        }

        List<MailboxEntry> dropped = changed.isEmpty() ? List.of() : this.unwanted(changed);
        if(!dropped.isEmpty())
        {
            this.deleteForGood(dropped);
            changed.removeAll(dropped);
        }

        List<MailboxEntry> grants = changed.stream().filter(entry -> entry.summary() != null && (entry.summary().type() ==
                InboxMessageType.CONTACT_GRANT || entry.summary().pass() != null) && entry.stamp() != null && !self.equals(entry.stamp().sender())).toList();
        if(!grants.isEmpty())
        {
            this.client.contacts().receiveGrants(grants);
            changed.removeIf(entry -> !this.entries.containsKey(entry.item().itemUuid()));
        }

        List<MailboxEntry> moves = changed.stream().filter(entry -> entry.summary() != null && entry.summary().type() ==
                InboxMessageType.ACCOUNT_MOVED && entry.stamp() != null && !self.equals(entry.stamp().sender())).toList();
        if(!moves.isEmpty())
        {
            this.client.contacts().receiveMoves(moves);
            changed.removeIf(entry -> !this.entries.containsKey(entry.item().itemUuid()));
        }

        List<MailboxEntry> requests = changed.stream().filter(entry -> entry.summary() != null && entry.summary().type() ==
                InboxMessageType.FILE_REQUEST && entry.stamp() != null && !self.equals(entry.stamp().sender())).toList();
        if(!requests.isEmpty())
        {
            this.client.files().answerRequests(requests);
            changed.removeIf(entry -> !this.entries.containsKey(entry.item().itemUuid()));
        }

        List<MailboxEntry> receipts = new ArrayList<>(changed.stream().filter(InboxMethods::isReceipt).toList());
        changed.removeAll(receipts);
        this.entries.values().stream().filter(entry -> isReceipt(entry) && !receipts.contains(entry) && entry.verification() != null &&
                entry.verification().status() == MessageVerification.Status.UNAVAILABLE).toList()
                .forEach(entry -> receipts.add(this.openEntry(self, entry.item())));
        if(!receipts.isEmpty())
        {
            this.receiveReceipts(receipts);
        }

        return changed;
    }

    /**
     * Identifies mailbox entries that should be treated as unwanted because they are blocked by contact rules,
     * sent by a blocked sender, came with a pass made for another thread, or belong to a muted notification thread.
     *
     * @param entries the mailbox entries to inspect
     * @return the subset of entries considered unwanted
     */
    private List<MailboxEntry> unwanted(List<MailboxEntry> entries)
    {
        Map<PeerAddress, ContactRule> rules = this.listContactRules();
        Set<String> muted = this.client.sync().getAll(MUTES).keySet();
        PeerAddress self = this.client.requireAddress();
        Set<UUID> warnings = Stream.of(NotificationCategory.values()).filter(category -> !category.isUnsubscribable())
                .map(category -> NotificationContent.threadUuid(PeerAddress.host(self.domain()), category.getName())).collect(Collectors.toSet());
        List<MailboxEntry> unwanted = new ArrayList<>();
        for(MailboxEntry entry : entries)
        {
            if(entry.summary() == null || entry.stamp() == null || entry.summary().threadUuid() != null && warnings.contains(entry.summary().threadUuid()) &&
                    entry.stamp().sender().equals(PeerAddress.host(self.domain())) && entry.verification().isVerified())
            {
                continue;
            }

            if(!entry.stamp().sender().equals(self) && this.client.contacts().isOutOfScope(entry.item(), entry.summary()))
            {
                unwanted.add(entry);
                continue;
            }

            ContactRule rule = rules.get(entry.stamp().sender());
            InboxCategory category = categoryOf(entry);
            boolean mutedThread = category == InboxCategory.NOTIFICATION && entry.summary().threadUuid() != null &&
                    muted.contains(muteName(entry.stamp().sender(), entry.summary().threadUuid()));
            boolean blocked = !entry.stamp().sender().equals(self) && this.client.contacts().isBlocked(entry.stamp().sender());
            if(blocked || (rule != null && rule.blocks(category)) || mutedThread)
            {
                unwanted.add(entry);
            }
        }

        return unwanted;
    }

    /**
     * Returns the entries of the local view, newest first, which are at most the client's inbox window of the newest
     * ones ({@link SocialboxClient#getInboxWindow()}). Older mail stays reachable through {@link #listKeptEntries()},
     * the device's history ({@code LocalHistory.before}) or listing the mailbox again.
     *
     * @return The entries.
     */
    public List<MailboxEntry> listEntries()
    {
        synchronized(this.lock)
        {
            return this.entries.values().stream().filter(entry -> !isReceipt(entry)).sorted(Comparator.comparingLong((MailboxEntry entry) -> entry.item().received())
                    .reversed()).toList();
        }
    }

    /**
     * Returns the entries of a thread (a conversation), oldest first. These are every message whose summary carries the
     * thread's {@code thread_uuid}, kept ones included.
     *
     * @param threadUuid The thread.
     * @return The entries.
     */
    public List<MailboxEntry> thread(UUID threadUuid)
    {
        List<MailboxEntry> thread = new ArrayList<>();
        for(MailboxEntry entry : this.listEntries())
        {
            if(entry.summary() != null && threadUuid.equals(entry.summary().threadUuid()))
            {
                thread.add(entry);
            }
        }

        for(MailboxEntry entry : this.listKeptEntries())
        {
            if(entry.summary() != null && threadUuid.equals(entry.summary().threadUuid()))
            {
                thread.add(entry);
            }
        }

        thread.sort(Comparator.comparingLong(entry -> entry.summary().time()));
        return thread;
    }

    /**
     * Returns the entries of one folder, newest first.
     *
     * @param folderUuid The folder.
     * @return The entries.
     */
    public List<MailboxEntry> listEntries(UUID folderUuid)
    {
        Map<String, byte[]> states = this.client.sync().getAll(STATE);
        InboxPreferences preferences = this.getPreferences();
        Map<PeerAddress, ContactRule> rules = this.listContactRules();
        List<MailRule> filters = this.listRules();
        Set<UUID> folders = this.existingFolders();
        return this.listEntries().stream().filter(entry -> folderUuid.equals(folderOf(entry, decodeState(states.get(entry.stateName())), preferences, rules, filters,
                folders))).toList();
    }

    /**
     * Returns whether an item names a delivery this device already holds under another item, a replay by the server
     *
     * @param item The item.
     * @return Whether it is a replay.
     */
    private boolean isReplay(InboxItem item)
    {
        return item.deliveryUuid() != null && this.entries.values().stream().anyMatch(held -> item.deliveryUuid().equals(held.item().deliveryUuid()) &&
                !item.itemUuid().equals(held.item().itemUuid()));
    }

    /**
     * Returns the folders that exist, the standard ones and the account's own.
     *
     * @return The folder ids.
     */
    public Set<UUID> existingFolders()
    {
        Set<UUID> folders = new HashSet<>();
        MailFolder.STANDARD.forEach(folder -> folders.add(folder.folderUuid()));
        this.listFolders().forEach(folder -> folders.add(folder.folderUuid()));
        return folders;
    }

    /**
     * Returns the folder an entry is in, which is the one its state records, or else where routing files it (its
     * sender's rule, then its category's folder).
     *
     * @param entry The entry.
     * @param state Its state.
     * @param preferences The account's filing preferences.
     * @param rules The account's per-sender rules.
     * @return The folder.
     */
    public static UUID folderOf(MailboxEntry entry, MailboxState state, InboxPreferences preferences, Map<PeerAddress, ContactRule> rules)
    {
        return folderOf(entry, state, preferences, rules, List.of(), null);
    }

    /**
     * Returns the folder an entry is in, which is the one its state records, or else where its sender's rule, then the
     * account's filter rules, then routing file it. A folder that does not exist never hides a message: a state's
     * missing folder counts as the archive, and a rule's or route's missing folder is skipped.
     *
     * @param entry The entry.
     * @param state Its state.
     * @param preferences The account's filing preferences.
     * @param rules The account's per-sender rules.
     * @param filters The account's filter rules, as {@link MailRule#order} returns them.
     * @param folders The folders that exist ({@link #existingFolders()}), null to take every folder as existing.
     * @return The folder.
     */
    public static UUID folderOf(MailboxEntry entry, MailboxState state, InboxPreferences preferences, Map<PeerAddress, ContactRule> rules, List<MailRule> filters,
                                Set<UUID> folders)
    {
        if(state != null && state.folderUuid() != null)
        {
            return exists(state.folderUuid(), folders) ? state.folderUuid() : MailFolder.ARCHIVE;
        }

        PeerAddress sender = entry.stamp() == null ? null : entry.stamp().sender();
        ContactRule rule = sender == null || rules == null ? null : rules.get(sender);
        if(rule != null && rule.folderUuid() != null && exists(rule.folderUuid(), folders))
        {
            return rule.folderUuid();
        }

        UUID filtered = filters == null || filters.isEmpty() ? null : MailRule.apply(filters, entry, folders).folderUuid();
        if(filtered != null)
        {
            return filtered;
        }

        InboxCategory category = categoryOf(entry);
        UUID routed = (preferences == null ? InboxPreferences.DEFAULT : preferences).folderFor(category);
        if(MailFolder.SHARED.equals(routed) && entry.summary() != null && entry.summary().shared() != null)
        {
            // Shared things are filed under Shared, unless the account routes their category to a folder of its own
            routed = (preferences == null ? InboxPreferences.DEFAULT : preferences).folderForShared(entry.summary().shared());
        }

        return exists(routed, folders) ? routed : InboxPreferences.defaultFolder(category);
    }

    /**
     * Returns whether a folder exists, which is always true for standard folders, and for the account's own folders only
     * if {@link #existingFolders()} lists them.
     *
     * @param folderUuid The folder.
     * @param folders The existing folders, null to take every folder as existing.
     * @return Whether it exists.
     */
    private static boolean exists(UUID folderUuid, Set<UUID> folders)
    {
        return folders == null || MailFolder.isStandard(folderUuid) || folders.contains(folderUuid);
    }

    /**
     * Returns the category of an entry, which is its type's category once its summary opened, otherwise the category it
     * was delivered as.
     *
     * @param entry The entry.
     * @return The category.
     */
    public static InboxCategory categoryOf(MailboxEntry entry)
    {
        if(entry.summary() != null && entry.summary().type() != null && entry.summary().type() != InboxMessageType.UNKNOWN &&
                entry.summary().type().getCategory() == entry.item().category())
        {
            return entry.summary().type().getCategory();
        }

        return entry.item().category() == null ? InboxCategory.UNKNOWN : entry.item().category();
    }

    /**
     * Opens an entry's summary and checks its sender again, for one whose sender could not be checked when it arrived.
     *
     * @param entry The entry.
     * @return The entry as it checks now.
     */
    public MailboxEntry recheck(MailboxEntry entry)
    {
        return this.openEntry(this.client.requireAddress(), entry.item());
    }

    /**
     * Opens and verifies a message's body.
     *
     * @param entry The entry.
     * @return The opened message.
     * @throws SocialboxException If the body does not open or does not match the signed stamp.
     */
    public OpenedMessage open(MailboxEntry entry)
    {
        MailFileInterface kept = this.keptFile(entry);
        if(isKept(entry))
        {
            if(kept == null)
            {
                throw new SocialboxException(StandardError.NOT_FOUND, "The message is no longer kept on this device");
            }

            return this.openFile(entry, kept);
        }

        if(entry.messageKey() == null || entry.stamp() == null)
        {
            throw new CryptographyException("The message did not open");
        }

        List<InboxBody> bodies = entry.item().body() != null ? List.of(new InboxBody(entry.item().itemUuid(), entry.item().body())) : this.get(List.of(entry.item().itemUuid()));
        if(bodies.isEmpty())
        {
            // The server let it go, but this device may have kept it
            if(kept != null)
            {
                return this.openFile(entry, kept);
            }

            throw new SocialboxException(StandardError.NOT_FOUND, "The message was deleted");
        }

        InboxCryptography.OpenedBody opened = InboxCryptography.openBody(entry.messageKey(), entry.item().deliveryUuid(), bodies.getFirst().body());
        if(!Arrays.equals(Cryptography.hash(opened.encoded()), entry.stamp().bodySha256()))
        {
            throw new CryptographyException("The message does not match what its sender signed");
        }

        return this.finish(entry, opened.message());
    }

    /**
     * Opens and decodes the specified mail file after verifying that it is valid
     * and matches the delivery UUID recorded in the mailbox entry.
     *
     * @param entry the mailbox entry containing the expected delivery information
     * @param file the mail file to verify and decode
     * @return the opened message produced from the verified mailbox entry and decoded file contents
     * @throws CryptographyException if the file is invalid or does not match the signed delivery UUID
     */
    private OpenedMessage openFile(MailboxEntry entry, MailFileInterface file)
    {
        if(!file.check() || !Objects.equals(file.stamp().deliveryUuid(), entry.item().deliveryUuid()))
        {
            throw new CryptographyException("The kept message does not match what its sender signed");
        }

        return this.finish(entry, file.decodeMessage());
    }

    /**
     * Completes validation and opening of a mailbox message.
     * <p>
     * Verifies that the supplied message matches the signed mailbox entry, confirms that the current client is an addressed
     * participant, validates aliases, removes aliases that the sender may not use, filters malformed or externally hosted
     * shareable items, converts mail content when applicable, records verified senders in the contact list when appropriate,
     * and returns the resulting opened message.
     *
     * @param entry the mailbox entry containing the signed stamp, summary, and verification state for the message
     * @param message the message to validate, sanitize, and open
     * @return the opened message containing the original entry, the validated message, converted mail content when applicable,
     * attachments, and accepted shareable items
     */
    private OpenedMessage finish(MailboxEntry entry, Message message)
    {
        PeerAddress self = this.client.requireAddress();
        PeerAddress sender = entry.stamp().sender();
        boolean addressed = sender.equals(self) || message.to().contains(self) || message.cc().contains(self) || message.bcc().contains(self);
        if(!Objects.equals(message.messageUuid(), entry.stamp().messageUuid()) || !sender.equals(message.from()) || message.type() != entry.summary().type() || !addressed)
        {
            throw new CryptographyException("The message does not match what its sender signed");
        }

        if(entry.item().passUuid() != null && entry.item().passScope() == null && !sender.equals(self) && this.client.contacts().takeMisusedPass(entry.item().passUuid(), sender))
        {
            throw new CryptographyException("The message came with a contact pass given to someone else");
        }

        long maxAliases = ProtocolConstant.MAX_ALIASES.getValue();
        if(message.aliases().size() > maxAliases || message.aliases().stream().anyMatch(alias -> alias == null || !alias.isWellFormed()))
        {
            throw new CryptographyException("The message's aliases are malformed");
        }

        if(!message.aliases().isEmpty() && !Alias.mayUse(sender))
        {
            List<MessageAlias> kept = self.isBot() ? message.aliases().stream().filter(alias -> alias.role() == AliasRole.TO || alias.role() == AliasRole.CC).toList() : List.of();
            message = new Message(message.type(), message.messageUuid(), message.threadUuid(), message.from(), message.to(), message.cc(), message.bcc(),
                    message.subject(), message.time(), message.inReplyToUuid(), message.referenceUuids(), message.content(), message.items(), kept, message.standing(), message.passes());
        }

        List<Shareable> items = message.items().stream().filter(item -> item != null && item.isWellFormed() && item.references().stream()
                .allMatch(reference -> reference.isAt(sender))).toList();
        List<FileReference> attachments = Shareable.filesOf(items);
        MailContent mail = message.type() == InboxMessageType.MAIL ? Codec.convert(message.content(), MailContent.class) : null;
        if(message.type() == InboxMessageType.MAIL && !sender.equals(self) && !sender.isHost() && entry.verification().isVerified() && !isKept(entry))
        {
            this.client.contacts().remember(sender);
        }

        return new OpenedMessage(this.attest(entry, message.standing()), message, mail, attachments, items);
    }

    /**
     * Updates the verification of an entry if its sender's account is gone and its server vouched for the key while it existed.
     *
     * @param entry The entry.
     * @param standing The sender's standing, null if unknown.
     * @return The entry with updated verification, or the original entry if no update was needed.
     */
    private MailboxEntry attest(MailboxEntry entry, Standing standing)
    {
        InboxStamp stamp = entry.stamp();
        MessageVerification verification = entry.verification();
        // Only a key missing from the log of a newer account leaves an invalid message with the seq it was checked against
        boolean createdSince = verification.status() == MessageVerification.Status.INVALID && verification.logSeq() >= 0;
        if(standing == null || !(verification.status() == MessageVerification.Status.ACCOUNT_GONE || createdSince))
        {
            return entry;
        }

        try
        {
            return !AccountVerifier.wasSession(List.of(standing), stamp.sender(), stamp.signer(), stamp.time(), issuedBy -> this.client.getResolver().wasTrustedKey(stamp.sender().domain(),
                    issuedBy.hostKey(), issuedBy.issued())) ?
                    entry : new MailboxEntry(entry.item(), entry.summary(), stamp, entry.messageKey(), new MessageVerification(MessageVerification.Status.DELETED,
                    "The sender's account is gone, and its server vouched for the key while it existed", stamp.signer(), verification.logSeq()));
        }
        catch(SocialboxException e)
        {
            // The domain is gone as well, so nothing tells its host keys any more
            return entry;
        }
    }

    /**
     * Returns whether an entry is one this device kept and the server no longer lists (made by {@link #entryOf}).
     *
     * @param entry The entry.
     * @return True for a kept-only entry.
     */
    public static boolean isKept(MailboxEntry entry)
    {
        return entry.item().key() == null && entry.item().summary() == null && entry.stamp() != null;
    }

    /**
     * Makes a mailbox entry of a kept message, so it lists, files and opens like the others. Its item carries the
     * delivery UUID as its item UUID and no sealed parts; its verification is what the file proves offline.
     *
     * @param file The kept file.
     * @return The entry.
     */
    public static MailboxEntry entryOf(MailFileInterface file)
    {
        InboxStamp stamp = file.stamp();
        InboxItem item = new InboxItem(stamp.deliveryUuid(), stamp.deliveryUuid(), 0, null, null, file.message().length, file.origin(), file.received(),
                0, false, stamp.category(), stamp.sender().isBot());
        MessageVerification verification = file.check() && file.verified() ? new MessageVerification(MessageVerification.Status.VERIFIED, null,
                stamp.signer(), 0) : new MessageVerification(MessageVerification.Status.UNAVAILABLE, "Kept on this device; it could not be rechecked",
                stamp.signer(), 0);
        return new MailboxEntry(item, file.decodeSummary(), stamp, null, verification);
    }

    /**
     * Returns the messages this device kept that the server no longer lists, newest first. Empty without a local
     * history.
     *
     * @return The entries.
     */
    public List<MailboxEntry> listKeptEntries()
    {
        var history = this.client.getHistory();
        if(history == null)
        {
            return List.of();
        }

        Set<UUID> listed;
        synchronized(this.lock)
        {
            listed = new HashSet<>();
            this.entries.values().forEach(entry -> listed.add(entry.item().deliveryUuid()));
        }

        List<MailboxEntry> kept = new ArrayList<>();
        for(MailFileInterface file : history.mail())
        {
            if(file.stamp() != null && !listed.contains(file.stamp().deliveryUuid()))
            {
                kept.add(entryOf(file));
            }
        }

        kept.sort(Comparator.comparingLong((MailboxEntry entry) -> entry.item().received()).reversed());
        return kept;
    }

    /**
     * Retrieves the mail file kept in the client history for the delivery UUID associated with the specified mailbox entry.
     *
     * @param entry the mailbox entry whose item delivery UUID is used to locate the kept mail file
     * @return the kept mail file associated with the entry delivery UUID, or {@code null} if history is unavailable,
     *         the delivery UUID is unavailable, or no matching mail file exists
     */
    private MailFileInterface keptFile(MailboxEntry entry)
    {
        var history = this.client.getHistory();
        return history == null || entry.item().deliveryUuid() == null ? null : history.mail(entry.item().deliveryUuid());
    }

    /**
     * Saves a message as a self-contained {@code socialbox-mail} file holding the exact bytes its sender signed, so any
     * client opens and checks it without a server, optionally with the attachments' plaintext and sealed under a
     * passphrase.
     *
     * @param entry The message.
     * @param attachments Whether to embed the attachments.
     * @param passphrase A passphrase to seal the file under, null to keep it in the clear.
     * @return The file's bytes.
     * @throws SocialboxException If the message does not open or does not match what its sender signed.
     */
    public byte[] exportMessage(MailboxEntry entry, boolean attachments, String passphrase)
    {
        return this.toMailFile(entry, attachments).toBytes(passphrase);
    }

    /**
     * Makes the portable {@code socialbox-mail} file of a message, holding the exact bytes its sender signed, so any
     * client opens and checks it without a server.
     *
     * @param entry The message.
     * @param attachments Whether to embed the attachments.
     * @return The file.
     * @throws SocialboxException If the message does not open or does not match what its sender signed.
     */
    public MailFileInterface toMailFile(MailboxEntry entry, boolean attachments)
    {
        MailFileInterface kept = this.keptFile(entry);
        if(isKept(entry) && kept != null && kept.check() && (!attachments || !kept.files().isEmpty() || kept.decodeMessage().attachments().isEmpty()))
        {
            return kept;
        }

        OpenedMessage opened = this.open(entry);
        List<InboxBody> bodies = isKept(entry) ? List.of() : this.get(List.of(entry.item().itemUuid()));
        if(bodies.isEmpty() && kept != null)
        {
            return !attachments ? kept : kept.withFiles(this.embed(opened.attachments()));
        }

        if(bodies.isEmpty())
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "The message was deleted");
        }

        byte[] summary = InboxCryptography.openSummary(entry.messageKey(), entry.item().deliveryUuid(), entry.item().summary()).encoded();
        byte[] message = InboxCryptography.openBody(entry.messageKey(), entry.item().deliveryUuid(), bodies.getFirst().body()).encoded();
        List<EmbeddedFile> files = !attachments ? List.of() : this.embed(opened.attachments());
        return new MailFileInterface(this.client.requireAddress(), entry.item().origin(), entry.item().received(), summary, entry.stamp(), message,
                entry.verification().isVerified(), System.currentTimeMillis(), files, this.client.authorProofs(List.of(entry.stamp().sender())));
    }

    /**
     * Embeds the attachments' plaintext in portable files, skipping those that do not open.
     *
     * @param attachments The attachments.
     * @return The embedded files.
     */
    private List<EmbeddedFile> embed(List<FileReference> attachments)
    {
        List<EmbeddedFile> files = new ArrayList<>();
        for(FileReference reference : attachments)
        {
            try
            {
                files.add(new EmbeddedFile(reference, this.client.files().downloadBytes(reference)));
            }
            catch(SocialboxException e)
            {
                if(!e.is(StandardError.NOT_FOUND) && !e.is(StandardError.PEER_NOT_FOUND))
                {
                    throw e;
                }
            }
        }

        return files;
    }

    /**
     * Archives the mailbox on this device. Every message that arrived since the last call is handed over as a portable
     * file (to store, index or show), then the server is told this device has them, so it may let them go after the
     * account's retention. Messages that do not open are skipped (they stay on the server). Nothing is acknowledged
     * automatically elsewhere, so an application that stores nothing never causes mail to be lost.
     *
     * @param sink Receives each message's file; a message whose sink throws is not acknowledged.
     * @param attachments Whether to embed attachments.
     * @return The number of messages archived.
     */
    public synchronized int archive(Consumer<MailFileInterface> sink, boolean attachments)
    {
        return this.archive(sink, attachments, () -> { });
    }

    /**
     * Archives the mailbox on this device, making what the sink stored durable before the server is told. The server
     * may let a message go once it is acknowledged, so nothing is acknowledged before it is safe on this device.
     *
     * @param sink Receives each message's file.
     * @param attachments Whether to embed attachments.
     * @param durable Makes what the sink stored durable (a flush and sync); runs before the acknowledgement.
     * @return The number of messages archived.
     */
    public synchronized int archive(Consumer<MailFileInterface> sink, boolean attachments, Runnable durable)
    {
        this.sync();
        this.client.requireKeyRing();
        PeerAddress self = this.client.requireAddress();
        long position = this.archived;
        int count = 0;
        List<InboxItem> kept = new ArrayList<>();
        boolean stopped = false;
        while(!stopped && position < this.cursor)
        {
            CursorPage<InboxItem> page = this.list(position, null);
            if(page.reset())
            {
                if(position == 0)
                {
                    break;
                }

                position = 0;
                continue;
            }

            for(InboxItem item : page.items())
            {
                if(item.modseq() > this.cursor)
                {
                    stopped = true;
                    break;
                }

                MailboxEntry entry = item.deleted() ? null : this.entries.get(item.itemUuid());
                entry = item.deleted() || entry != null ? entry : this.openEntry(self, item);
                // Messages that do not open stay on the server and are skipped, as a deleted one is
                if(entry != null && entry.messageKey() != null)
                {
                    try
                    {
                        sink.accept(this.toMailFile(entry, attachments));
                        kept.add(item);
                        count++;
                    }
                    catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
                    {
                        // Kept on the server; tried again on the next call
                        stopped = true;
                        break;
                    }
                }

                position = item.modseq();
            }

            if(!page.more())
            {
                position = stopped ? position : Math.max(position, Math.min(page.cursor(), this.cursor));
                break;
            }
        }

        this.archived = Math.max(this.archived, position);
        durable.run();
        this.recordArrivals(kept);
        this.ack(this.archived);
        return count;
    }

    /**
     * Adds what this device kept to the account's arrival ledger ({@link #ARRIVALS}), one record per UTC day of arrival,
     * so every other device can tell mail its server hid from it (inbox section 4.2). Devices merge their additions.
     *
     * @param items The items kept.
     */
    private void recordArrivals(List<InboxItem> items)
    {
        Map<String, List<String>> days = new LinkedHashMap<>();
        items.stream().filter(item -> item.deliveryUuid() != null).forEach(item ->
                days.computeIfAbsent(arrivalDay(item.received()), day -> new ArrayList<>()).add(item.deliveryUuid().toString()));
        days.forEach((day, added) -> this.addArrivals(ARRIVALS, day, added, MAX_ARRIVALS_PER_DAY));
    }

    /**
     * Adds ids to a day of an arrival ledger, merging with what other devices wrote.
     *
     * @param collection The ledger.
     * @param day The day.
     * @param added The ids.
     * @param limit The most ids a day holds; more are left out.
     */
    void addArrivals(String collection, String day, List<String> added, int limit)
    {
        this.client.sync().update(collection, day, current ->
        {
            Set<String> merged = new LinkedHashSet<>(decodeArrivals(current));
            return merged.addAll(added) ? Codec.encode(Encoding.MSGPACK, merged.stream().limit(limit).toList()) : current;
        });
    }

    /**
     * Takes deliveries out of the arrival ledger, before they are deleted, so another device that sees the deletion
     * never takes them for hidden mail.
     *
     * @param entries The entries about to be deleted.
     */
    private void forgetArrivals(List<MailboxEntry> entries)
    {
        Map<String, Set<String>> days = new LinkedHashMap<>();
        entries.stream().filter(entry -> entry.item().deliveryUuid() != null).forEach(entry ->
                days.computeIfAbsent(arrivalDay(entry.item().received()), day -> new HashSet<>()).add(entry.item().deliveryUuid().toString()));
        days.forEach((day, removed) -> this.client.sync().update(ARRIVALS, day, current ->
        {
            if(current == null)
            {
                return null;
            }

            List<String> left = decodeArrivals(current).stream().filter(uuid -> !removed.contains(uuid)).toList();
            return left.isEmpty() ? null : Codec.encode(Encoding.MSGPACK, left);
        }));
    }

    /**
     * Returns the arrival ledger, by UTC day number, as the deliveries any device of the account kept that day.
     *
     * @return The ledger.
     */
    public Map<Long, List<UUID>> listArrivals()
    {
        Map<Long, List<UUID>> ledger = new HashMap<>();
        this.client.sync().getAll(ARRIVALS).forEach((day, value) ->
        {
            try
            {
                ledger.put(Long.parseLong(day), decodeArrivals(value).stream().map(UUID::fromString).toList());
            }
            catch(IllegalArgumentException e)
            {
                // Any session writes the collection; a record that is not a ledger day is ignored
                Logger.getLogger(InboxMethods.class.getName()).log(Level.FINE, "Ignoring a malformed arrival ledger record", e);
            }
        });
        return ledger;
    }

    /**
     * Deletes the account's older delivery keys, 30 days after a new generation replaced them and once the mailbox holds no
     * mail sealed to them, so mail a server recorded and the user deleted stays shut even for whoever steals a device later.
     * {@link SocialboxClient#maintainSessions()} calls it.
     */
    public void expireDeliveryKeys()
    {
        AccountState state = this.client.resolveOwnState();
        long now = System.currentTimeMillis();
        Set<Long> replaced = new HashSet<>();
        for(String name : this.client.sync().list(SyncMethods.KEYS))
        {
            if(name.matches("[0-9]{1,9}") && now - state.getReplaced(Long.parseLong(name)) > DELIVERY_KEYS_KEPT)
            {
                replaced.add(Long.parseLong(name));
            }
        }

        // Mail the server still holds must open on every device, however old it is
        Set<Long> unused = new HashSet<>(replaced);
        long position = 0;
        while(!unused.isEmpty())
        {
            CursorPage<InboxItem> page = this.list(position, null);
            page.items().forEach(item -> unused.remove((long) item.generation()));
            if(!page.more() || page.cursor() <= position)
            {
                break;
            }

            position = page.cursor();
        }

        unused.forEach(generation -> this.client.sync().delete(SyncMethods.KEYS, String.valueOf(generation)));
    }

    /**
     * Drops ledger days older than a time, since mail that old is past the account's retention.
     *
     * @param before The time (ms).
     */
    public void expireArrivals(long before)
    {
        this.expireArrivals(ARRIVALS, before);
    }

    /**
     * Drops ledger days older than a time, since mail that old is past the account's retention.
     *
     * @param collection The ledger.
     * @param before The time (ms).
     */
    void expireArrivals(String collection, long before)
    {
        long cutoff = Long.parseLong(arrivalDay(before));
        for(String day : this.client.sync().getAll(collection).keySet())
        {
            try
            {
                if(Long.parseLong(day) < cutoff)
                {
                    this.client.sync().delete(collection, day);
                }
            }
            catch(NumberFormatException e)
            {
                this.client.sync().delete(collection, day);
            }
        }
    }

    /**
     * Returns the ledger day of an arrival time, its UTC day number.
     *
     * @param received The time (ms).
     * @return The day, as the record name.
     */
    public static String arrivalDay(long received)
    {
        return Long.toString(Math.floorDiv(received, 86_400_000L));
    }

    /**
     * Decodes a day's ledger record, which is a list of delivery UUIDs.
     *
     * @param value The record's bytes.
     * @return The UUIDs, at most {@link #MAX_ARRIVALS_PER_DAY} of them.
     */
    static List<String> decodeArrivals(byte[] value)
    {
        if(value == null)
        {
            return List.of();
        }

        try
        {
            List<String> uuids = Codec.decode(Encoding.MSGPACK, value, new TypeReference<List<String>>() {});
            return uuids == null ? List.of() : uuids.size() > MAX_ARRIVALS_PER_DAY ? uuids.subList(0, MAX_ARRIVALS_PER_DAY) : uuids;
        }
        catch(RuntimeException e)
        {
            // Any session writes the collection, so a record that does not decode counts as empty
            return List.of();
        }
    }

    /**
     * Tells the server this device stored the mailbox through a position, for applications that keep mail their own
     * way (or bots that keep none).
     *
     * @param position The mailbox position (modseq), at most the cursor of the last sync.
     */
    public void ack(long position)
    {
        if(position > 0)
        {
            this.call(StandardMethod.INBOX_ACK, parameters("position", Math.min(position, this.cursor)), Boolean.class);
        }
    }

    /**
     * Returns the mailbox position the last sync reached.
     *
     * @return The cursor.
     */
    public long getCursor()
    {
        return this.cursor;
    }

    /**
     * Sets how far an earlier run of the application archived the mailbox (it stores this along with its archive).
     *
     * @param position The position.
     */
    public synchronized void setArchived(long position)
    {
        this.archived = Math.max(this.archived, position);
    }

    /**
     * Returns how far the mailbox was archived on this device (the position the last {@link #archive} reached).
     *
     * @return The position.
     */
    public synchronized long getArchived()
    {
        return this.archived;
    }

    /**
     * Opens a {@code socialbox-mail} file and checks it offline.
     *
     * @param bytes The file's bytes.
     * @param passphrase The passphrase, needed if it is sealed.
     * @return The file.
     * @throws SocialboxException If it is not a mail file, the passphrase is wrong, or its bytes are not what the sender signed.
     */
    public static MailFileInterface importMessage(byte[] bytes, String passphrase)
    {
        MailFileInterface file = MailFileInterface.fromBytes(bytes, passphrase);
        if(!file.check())
        {
            throw new CryptographyException("The mail file does not match what its sender signed");
        }

        return file;
    }

    /**
     * Opens an inbox item with the account's delivery key of the item's generation.
     * <p>
     * Decrypts the message key for the item's delivery UUID and generation, opens the
     * encrypted summary, and verifies the opened entry. If the item cannot be opened
     * because decryption, verification, key lookup, or argument validation fails, a
     * mailbox entry is returned with no opened summary, stamp, or message key and with
     * an invalid verification result describing the failure.
     *
     * @param self the peer address of the mailbox owner opening the item
     * @param item the inbox item to open
     * @return a mailbox entry containing the opened summary, stamp, message key, and verification result, or an invalid mailbox entry when opening fails
     */
    private MailboxEntry openEntry(PeerAddress self, InboxItem item)
    {
        byte[] messageKey;
        InboxCryptography.OpenedSummary opened;
        try
        {
            messageKey = InboxCryptography.openKey(self, item.deliveryUuid(), item.generation(), item.key(), this.client.encryptionKeyPair(item.generation()));
            opened = InboxCryptography.openSummary(messageKey, item.deliveryUuid(), item.summary());
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return new MailboxEntry(item, null, null, null, invalid("The message does not open: " + e.getMessage(), null));
        }

        return new MailboxEntry(item, opened.summary(), opened.stamp(), messageKey, this.verify(self, item, opened));
    }

    /**
     * Verifies that an opened inbox item was delivered with a valid signed stamp that matches the
     * recipient, delivery metadata, message summary, sender domain, bot flag, category, and signing key.
     * Returns a verification result indicating whether the message is verified, invalid, unavailable, or
     * affected by a sender key change.
     *
     * @param self the address of the local recipient account expected to match the stamp recipient
     * @param item the inbox delivery item whose metadata is checked against the signed stamp and summary
     * @param opened the opened message data containing the signed stamp, encoded summary, and decoded summary
     * @return the verification result, including status, failure reason when applicable, signer key, and resolved account sequence
     */
    private MessageVerification verify(PeerAddress self, InboxItem item, InboxCryptography.OpenedSummary opened)
    {
        InboxStamp stamp = opened.stamp();
        MessageSummary summary = opened.summary();
        if(stamp == null || !stamp.verifySignature())
        {
            return invalid("The stamp is not signed", null);
        }

        if(!self.equals(stamp.recipient()) || !Objects.equals(item.deliveryUuid(), stamp.deliveryUuid()) ||
                !Arrays.equals(Cryptography.hash(opened.encoded()), stamp.summarySha256()) || !stamp.sender().equals(summary.from()) ||
                !Objects.equals(stamp.messageUuid(), summary.messageUuid()) || stamp.time() != summary.time())
        {
            return invalid("The stamp does not cover this delivery", stamp.signer());
        }

        boolean anonymous = item.category() == InboxCategory.ALERT && (item.origin() == null || item.origin().isEmpty());
        if(!anonymous && !stamp.sender().domain().equals(item.origin()))
        {
            return invalid("Delivered by " + item.origin() + ", not by the sender's domain", stamp.signer());
        }

        if(item.bot() != stamp.sender().isBot())
        {
            return invalid(item.bot() ? "Delivered as from a bot, but the sender is not one" : "Delivered as from a person, but the sender is a bot", stamp.signer());
        }

        InboxCategory category = summary.type() == null ? InboxCategory.UNKNOWN : summary.type().getCategory();
        if(stamp.category() != item.category() || (summary.type() != InboxMessageType.UNKNOWN && stamp.category() != category))
        {
            return invalid("Delivered as " + (item.category() == null ? "unknown" : item.category().getName()) + " but its type is of another category", stamp.signer());
        }

        if(category == InboxCategory.NOTIFICATION && !stamp.isFromHost() && !stamp.sender().isBot())
        {
            return invalid("Only hosts and bots send notifications", stamp.signer());
        }

        if(stamp.isFromHost())
        {
            if(summary.type() != InboxMessageType.NOTIFICATION && summary.type() != InboxMessageType.ALERT && summary.type() != InboxMessageType.CONTACT_REQUEST)
            {
                return invalid("Hosts send notifications, alerts and contact requests only", stamp.signer());
            }

            try
            {
                return this.client.getResolver().isTrustedKey(stamp.sender().domain(), stamp.signer()) ?
                        new MessageVerification(MessageVerification.Status.VERIFIED, null, stamp.signer(), -1) :
                        invalid("Not signed by a host key of " + stamp.sender().domain(), stamp.signer());
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                return new MessageVerification(MessageVerification.Status.UNAVAILABLE, e.getMessage(), stamp.signer(), -1);
            }
        }

        AccountState state;

        try
        {
            state = stamp.sender().equals(self) ? this.client.resolveOwnState() : this.client.contacts().resolve(stamp.sender(), false, stamp.signer());
        }
        catch(VerificationException e)
        {
            return new MessageVerification(e.is(VerificationException.Reason.KEY_CHANGED) ? MessageVerification.Status.KEY_CHANGED :
                    e.is(VerificationException.Reason.ACCOUNT_REPLACED) ? MessageVerification.Status.ACCOUNT_REPLACED :
                    MessageVerification.Status.UNAVAILABLE, e.getMessage(), stamp.signer(), -1);
        }
        catch(SocialboxException | CryptographyException | IllegalArgumentException e)
        {
            return new MessageVerification(e instanceof SocialboxException error && error.is(StandardError.PEER_NOT_FOUND) ? MessageVerification.Status.ACCOUNT_GONE :
                    MessageVerification.Status.UNAVAILABLE, e.getMessage(), stamp.signer(), -1);
        }

        AccountSession session = state.getSession(stamp.signer());
        if(session == null)
        {
            if(state.getGenesisTime() > stamp.time() + ProtocolConstant.MAX_CLOCK_SKEW.getValue() && state.getGenesisTime() > item.received())
            {
                return new MessageVerification(MessageVerification.Status.ACCOUNT_GONE, "The sender's address belongs to an account created since", stamp.signer(),
                        state.getSeq());
            }

            return state.getGenesisTime() > stamp.time() + ProtocolConstant.MAX_CLOCK_SKEW.getValue() ? new MessageVerification(MessageVerification.Status.INVALID,
                    "The sender's address belongs to an account created since, which did not sign this", stamp.signer(), state.getSeq()) :
                    invalid("Not signed by a session of " + stamp.sender(), stamp.signer());
        }

        if(!session.vouchesFor(stamp.time(), System.currentTimeMillis()))
        {
            return invalid(session.added() > stamp.time() + ProtocolConstant.MAX_CLOCK_SKEW.getValue() ? "Dated before its session was added to the log" :
                    session.compromised() ? "Signed by a compromised session" : "Signed by a session revoked before the signed time", stamp.signer());
        }

        String disagreement;
        try
        {
            disagreement = this.client.transparency().disagreement(stamp.sender(), stamp.witness(), state);
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return new MessageVerification(MessageVerification.Status.UNAVAILABLE, e.getMessage(), stamp.signer(), state.getSeq());
        }

        TransparencyMethods transparency = this.client.transparency();
        boolean forked = transparency.conflict(stamp.sender().domain()) != null;
        if(disagreement != null)
        {
            // What other servers were shown tells a lying domain from a lying sender
            forked |= transparency.compareAgain(stamp.sender().domain()) != null || transparency.compareAgain(self.domain()) != null;
            if(!forked)
            {
                return new MessageVerification(MessageVerification.Status.WITNESS_INVALID, disagreement, stamp.signer(), state.getSeq());
            }
        }

        if(forked)
        {
            return new MessageVerification(MessageVerification.Status.FORKED, "A domain of this message signed two transparency histories that cannot both be true",
                    stamp.signer(), state.getSeq());
        }

        transparency.compareIfDue(stamp.sender().domain());

        if(!stamp.sender().equals(self) && this.client.contacts().isReplaced(stamp.sender()))
        {
            return new MessageVerification(MessageVerification.Status.ACCOUNT_REPLACED, "Another account holds the sender's address than the one seen before",
                    stamp.signer(), state.getSeq());
        }

        if(!stamp.sender().equals(self) && this.client.contacts().isKeyChanged(stamp.sender()))
        {
            return new MessageVerification(MessageVerification.Status.KEY_CHANGED, "The sender's account log changed since it was last seen", stamp.signer(), state.getSeq());
        }

        return new MessageVerification(MessageVerification.Status.VERIFIED, null, stamp.signer(), state.getSeq());
    }

    /**
     * Returns a message's state.
     *
     * @param entry The entry.
     * @return The state, the default if none was recorded.
     */
    public MailboxState getState(MailboxEntry entry)
    {
        byte[] value = this.client.sync().get(STATE, entry.stateName());
        return value == null ? this.ruled(entry) : decodeState(value);
    }

    /**
     * Returns the state the filter rules give a message without a state record: their labels and flags, while its folder
     * stays where filing puts it.
     */
    private MailboxState ruled(MailboxEntry entry)
    {
        List<MailRule> rules = this.listRules();
        if(rules.isEmpty())
        {
            return MailboxState.DEFAULT;
        }

        MailRule.Outcome outcome = MailRule.apply(rules, entry, null);
        return new MailboxState(null, outcome.flags(), outcome.labels());
    }

    /**
     * Records a message's state. The default state removes the record, unless the filter rules would then change it again.
     *
     * @param entry The entry.
     * @param state The state.
     */
    public void setState(MailboxEntry entry, MailboxState state)
    {
        this.changeState(entry, current -> state);
    }

    /**
     * Moves a message to a folder.
     *
     * @param entry The entry.
     * @param folderUuid The folder.
     */
    public void move(MailboxEntry entry, UUID folderUuid)
    {
        this.changeState(entry, state -> new MailboxState(folderUuid, state.flags(), state.labels()));
    }

    /**
     * Sets or clears a flag of a message.
     *
     * @param entry The entry.
     * @param flag The flag.
     * @param set Whether to set it.
     */
    public void setFlag(MailboxEntry entry, String flag, boolean set)
    {
        this.changeState(entry, state ->
        {
            List<String> flags = new ArrayList<>(state.flags());
            flags.remove(flag);
            if(set)
            {
                flags.add(flag);
            }

            return new MailboxState(state.folderUuid(), flags, state.labels());
        });
    }

    /**
     * Returns how this account answered a message (an invitation or a notification's action), as recorded in its synced
     * state.
     *
     * @param entry The entry.
     * @return The answer ({@code accept}, {@code decline}, {@code action:<id>}), or null if not answered.
     */
    public String getAnswer(MailboxEntry entry)
    {
        for(String flag : this.getState(entry).flags())
        {
            if(flag.startsWith(MailFolder.ANSWER_PREFIX))
            {
                return flag.substring(MailFolder.ANSWER_PREFIX.length());
            }
        }

        return null;
    }

    /**
     * Records how this account answered a message, marking it answered and read on every device.
     *
     * @param entry The entry.
     * @param answer The answer ({@code accept}, {@code decline}, {@code action:<id>}).
     */
    public void setAnswer(MailboxEntry entry, String answer)
    {
        this.changeState(entry, state -> withAnswer(state, answer));
    }

    /**
     * Answers a message once across every device of this account. The answer is claimed in the synced state first, so
     * of devices answering at once only one acts and the others get CONFLICT. The claim is taken back if the action
     * fails.
     *
     * @param entry The entry.
     * @param answer The answer ({@code accept}, {@code decline}).
     * @param action What answering does.
     * @param <T> The action's result.
     * @return The action's result.
     * @throws SocialboxException With CONFLICT if another device answered meanwhile.
     */
    public <T> T answerOnce(MailboxEntry entry, String answer, Supplier<T> action)
    {
        String before = this.getAnswer(entry);
        this.changeState(entry, state ->
        {
            String current = state.flags().stream().filter(flag -> flag.startsWith(MailFolder.ANSWER_PREFIX))
                    .map(flag -> flag.substring(MailFolder.ANSWER_PREFIX.length())).findFirst().orElse(null);
            if(!Objects.equals(before, current))
            {
                throw new SocialboxException(StandardError.CONFLICT, "The message was already answered on another device");
            }

            return withAnswer(state, answer);
        });

        try
        {
            return action.get();
        }
        catch(RuntimeException e)
        {
            this.changeState(entry, state -> withAnswer(state, before));
            throw e;
        }
    }

    /**
     * Creates a new mailbox state with the specified answer flag applied.
     *
     * @param state the mailbox state to update
     * @param answer the answer value to apply, or null to remove any existing answer flag
     * @return a new mailbox state containing the updated flags
     */
    private static MailboxState withAnswer(MailboxState state, String answer)
    {
        List<String> flags = new ArrayList<>(state.flags().stream().filter(flag -> !flag.startsWith(MailFolder.ANSWER_PREFIX)).toList());
        if(answer == null)
        {
            return new MailboxState(state.folderUuid(), flags, state.labels());
        }

        for(String flag : List.of(MailFolder.FLAG_ANSWERED, MailFolder.FLAG_SEEN))
        {
            if(!flags.contains(flag))
            {
                flags.add(flag);
            }
        }

        flags.add(MailFolder.ANSWER_PREFIX + answer);
        return new MailboxState(state.folderUuid(), flags, state.labels());
    }

    /**
     * Deletes messages for good, from the server and with their state.
     *
     * @param entries The entries.
     */
    public void deleteForGood(List<MailboxEntry> entries)
    {
        if(entries.isEmpty())
        {
            return;
        }

        // Out of the ledger before the server deletes, so no device that sees the deletion takes it for hidden mail
        this.forgetArrivals(entries);
        List<UUID> listed = entries.stream().filter(entry -> !isKept(entry)).map(entry -> entry.item().itemUuid()).toList();
        if(!listed.isEmpty())
        {
            this.delete(listed);
        }

        var history = this.client.getHistory();
        for(MailboxEntry entry : entries)
        {
            if(history != null && entry.item().deliveryUuid() != null)
            {
                history.forgetMail(entry.item().deliveryUuid());
            }

            this.client.sync().delete(STATE, entry.stateName());
            this.client.sync().delete(DELIVERIES, entry.stateName());
            if(entry.summary() != null && entry.stamp() != null && entry.stamp().sender().equals(this.client.requireAddress()) && entry.summary().messageUuid() != null)
            {
                // Who read a deleted message is not kept
                this.client.sync().delete(RECEIPTS, entry.summary().messageUuid().toString());
            }
        }

        synchronized(this.lock)
        {
            entries.forEach(entry -> this.entries.remove(entry.item().itemUuid()));
        }
    }

    /**
     * Lists the folders. The standard ones (Shared with its subfolders) come first, then the custom ones, which may
     * nest anywhere.
     *
     * @return The folders.
     */
    public List<Folder> listFolders()
    {
        List<Folder> folders = new ArrayList<>(MailFolder.STANDARD);
        for(byte[] value : this.client.sync().getAll(FOLDERS).values())
        {
            Folder folder = Codec.decode(Encoding.MSGPACK, value, Folder.class);
            if(folder.isWellFormed() && !MailFolder.isStandard(folder.folderUuid()))
            {
                folders.add(folder);
            }
        }

        return folders;
    }

    /**
     * Returns the folders as a tree, for paths, children and moves.
     *
     * @return The tree.
     */
    public FolderTree folderTree()
    {
        return new FolderTree(this.listFolders());
    }

    /**
     * Creates a custom folder, at the top or inside any folder (standard ones included).
     *
     * @param name The name.
     * @param parentUuid The parent, null for the top.
     * @return The folder.
     */
    public Folder createFolder(String name, UUID parentUuid)
    {
        long now = System.currentTimeMillis();
        Folder folder = new Folder(Uuids.generate(), name, parentUuid, now, now);
        if(!folder.isWellFormed() || (parentUuid != null && !this.folderTree().canMove(folder.folderUuid(), parentUuid)))
        {
            throw new IllegalArgumentException("Not a valid folder");
        }

        this.client.sync().put(FOLDERS, folder.folderUuid().toString(), Codec.encode(Encoding.MSGPACK, folder));
        return folder;
    }

    /**
     * Renames or moves a custom folder; a move never puts a folder inside itself or deeper than allowed.
     *
     * @param folder The folder.
     * @param name The new name.
     * @param parentUuid The new parent, null for the top.
     * @return The updated folder.
     */
    public Folder updateFolder(Folder folder, String name, UUID parentUuid)
    {
        if(MailFolder.isStandard(folder.folderUuid()))
        {
            throw new IllegalArgumentException("Standard folders cannot be changed");
        }

        if(!this.folderTree().canMove(folder.folderUuid(), parentUuid))
        {
            throw new IllegalArgumentException("A folder cannot move inside itself or deeper than " + FolderTree.MAX_DEPTH + " levels");
        }

        // Applied to the newest copy, so a change another device made meanwhile is not undone
        byte[] written = this.client.sync().update(FOLDERS, folder.folderUuid().toString(), current -> current == null ? null :
                Codec.encode(Encoding.MSGPACK, Codec.decode(Encoding.MSGPACK, current, Folder.class).with(name, parentUuid)));
        if(written == null)
        {
            throw new IllegalArgumentException("The folder was deleted");
        }

        return Codec.decode(Encoding.MSGPACK, written, Folder.class);
    }

    /**
     * Deletes a custom folder and every folder in it; their messages move to the archive.
     *
     * @param folder The folder.
     */
    public void deleteFolder(Folder folder)
    {
        if(MailFolder.isStandard(folder.folderUuid()))
        {
            throw new IllegalArgumentException("Standard folders cannot be deleted");
        }

        List<UUID> removed = new ArrayList<>(this.folderTree().descendants(folder.folderUuid()));
        removed.addFirst(folder.folderUuid());
        for(UUID folderUuid : removed.reversed())
        {
            for(MailboxEntry entry : this.listEntries(folderUuid))
            {
                this.move(entry, MailFolder.ARCHIVE);
            }

            this.client.sync().delete(FOLDERS, folderUuid.toString());
        }
    }

    /**
     * Saves a draft.
     *
     * @param draftUuid The draft's id, null for a new draft.
     * @param draft The draft.
     * @return The draft's id.
     */
    public String saveDraft(String draftUuid, MailDraft draft)
    {
        String id = draftUuid == null ? Uuids.generate().toString() : draftUuid;
        this.client.sync().put(DRAFTS, id, Codec.encode(Encoding.MSGPACK, draft));
        return id;
    }

    /**
     * Lists the drafts.
     *
     * @return The drafts by id.
     */
    public Map<String, MailDraft> listDrafts()
    {
        Map<String, MailDraft> drafts = new LinkedHashMap<>();
        this.client.sync().getAll(DRAFTS).forEach((id, value) -> drafts.put(id, Codec.decode(Encoding.MSGPACK, value, MailDraft.class)));
        return drafts;
    }

    /**
     * Deletes a draft.
     *
     * @param draftUuid The draft's id.
     * @return True if it existed.
     */
    public boolean deleteDraft(String draftUuid)
    {
        return this.client.sync().delete(DRAFTS, draftUuid);
    }

    /**
     * Returns where each category of message is filed.
     *
     * @return The preferences.
     */
    public InboxPreferences getPreferences()
    {
        byte[] value = this.client.sync().get(PREFERENCES, ROUTING);
        return value == null ? InboxPreferences.DEFAULT : Codec.decode(Encoding.MSGPACK, value, InboxPreferences.class);
    }

    /**
     * Files a category of message in another folder, on every session. Messages already moved by hand stay where they are.
     *
     * @param category The category.
     * @param folderUuid The folder, null for the category's default.
     */
    public void setRoute(InboxCategory category, UUID folderUuid)
    {
        this.changePreferences(preferences -> preferences.withRoute(category, folderUuid));
    }

    /**
     * Files a shared category (files, media, contacts, links) in a folder of the account's, on every session;
     * null files it in Shared again.
     *
     * @param category The shared category.
     * @param folderUuid The folder, null for Shared.
     */
    public void setSharedRoute(SharedCategory category, UUID folderUuid)
    {
        this.changePreferences(preferences -> preferences.withSharedRoute(category, folderUuid));
    }

    /**
     * Changes the filing preferences from their current value, so a route another device set meanwhile is kept; the
     * record is removed when they are the defaults.
     */
    private void changePreferences(UnaryOperator<InboxPreferences> change)
    {
        this.client.sync().update(PREFERENCES, ROUTING, current ->
        {
            InboxPreferences next = change.apply(current == null ? InboxPreferences.DEFAULT : Codec.decode(Encoding.MSGPACK, current, InboxPreferences.class));
            return next.routing().isEmpty() ? null : Codec.encode(Encoding.MSGPACK, next);
        });
    }

    /**
     * Returns the per-sender rules.
     *
     * @return The rules by sender.
     */
    public Map<PeerAddress, ContactRule> listContactRules()
    {
        Map<PeerAddress, ContactRule> rules = new LinkedHashMap<>();
        this.client.sync().getAll(PREFERENCES).forEach((name, value) ->
        {
            if(name.startsWith(CONTACT))
            {
                ContactRule rule = Codec.decode(Encoding.MSGPACK, value, ContactRule.class);
                rules.put(rule.address(), rule);
            }
        });

        return rules;
    }

    /**
     * Sets what the account does with one sender's messages. It sets which categories are blocked (deleted on arrival
     * by every session) and where the others are filed. An empty rule removes it.
     *
     * @param rule The rule.
     */
    public void setContactRule(ContactRule rule)
    {
        if(rule.isEmpty())
        {
            this.client.sync().delete(PREFERENCES, CONTACT + rule.address());
            return;
        }

        this.client.sync().put(PREFERENCES, CONTACT + rule.address(), Codec.encode(Encoding.MSGPACK, rule));
    }

    /**
     * Returns the notification threads the account unsubscribed from.
     *
     * @return The muted threads.
     */
    public List<MutedThread> listMutedThreads()
    {
        return this.client.sync().getAll(MUTES).values().stream().map(value -> Codec.decode(Encoding.MSGPACK, value, MutedThread.class)).toList();
    }

    /**
     * Records that the account unsubscribed from a notification thread, or subscribed again. Every session then drops
     * (or keeps) the thread's new notifications, whatever the sender does.
     *
     * @param threadUuid The thread.
     * @param sender Its sender.
     * @param muted Whether unsubscribed.
     */
    public void setThreadMuted(UUID threadUuid, PeerAddress sender, boolean muted)
    {
        if(muted)
        {
            this.client.sync().put(MUTES, muteName(sender, threadUuid), Codec.encode(Encoding.MSGPACK, new MutedThread(threadUuid, sender,
                    System.currentTimeMillis())));
        }
        else
        {
            this.client.sync().delete(MUTES, muteName(sender, threadUuid));
        }
    }

    /**
     * Returns whether the account unsubscribed from a sender's notification thread.
     *
     * @param threadUuid The thread.
     * @param sender Its sender.
     * @return True if muted.
     */
    public boolean isThreadMuted(UUID threadUuid, PeerAddress sender)
    {
        return threadUuid != null && sender != null && this.client.sync().get(MUTES, muteName(sender, threadUuid)) != null;
    }

    /**
     * Returns the account's labels.
     *
     * @return The labels, by name.
     */
    public List<MailLabel> listLabels()
    {
        return decodeAll(LABELS, MailLabel.class).stream().filter(MailLabel::isWellFormed).sorted(Comparator.comparing(MailLabel::name, String.CASE_INSENSITIVE_ORDER))
                .limit(MailLabel.MAX_LABELS).toList();
    }

    /**
     * Creates or changes a label, on every session.
     *
     * @param label The label.
     * @throws IllegalArgumentException If the label is malformed.
     */
    public void saveLabel(MailLabel label)
    {
        if(label == null || !label.isWellFormed())
        {
            throw new IllegalArgumentException("A label needs an id and a name of at most " + MailLabel.MAX_NAME + " characters");
        }

        if(this.client.sync().get(LABELS, label.labelUuid().toString()) == null && this.client.sync().list(LABELS).size() >= MailLabel.MAX_LABELS)
        {
            throw new IllegalArgumentException("An account has at most " + MailLabel.MAX_LABELS + " labels");
        }

        this.client.sync().put(LABELS, label.labelUuid().toString(), Codec.encode(Encoding.MSGPACK, label));
    }

    /**
     * Deletes a label. Messages keep its id, which is ignored from then on.
     *
     * @param labelUuid The label.
     * @return True if it existed.
     */
    public boolean deleteLabel(UUID labelUuid)
    {
        return this.client.sync().delete(LABELS, labelUuid.toString());
    }

    /**
     * Attaches a label to a message or takes it off.
     *
     * @param entry The message.
     * @param labelUuid The label.
     * @param set Whether to attach it.
     */
    public void setLabel(MailboxEntry entry, UUID labelUuid, boolean set)
    {
        String label = labelUuid.toString();
        this.changeState(entry, state ->
        {
            List<String> labels = new ArrayList<>(state.labels());
            labels.remove(label);
            if(set)
            {
                labels.add(label);
            }

            return new MailboxState(state.folderUuid(), state.flags(), labels);
        });
    }

    /**
     * Returns the account's filter rules in the order they apply.
     *
     * @return The rules.
     */
    public List<MailRule> listRules()
    {
        long head = this.client.sync().head(RULES);
        synchronized(this.rulesLock)
        {
            if(head != this.rulesHead)
            {
                this.rules = MailRule.order(decodeAll(RULES, MailRule.class));
                this.rulesHead = head;
            }

            return this.rules;
        }
    }

    /**
     * Creates or changes a filter rule, on every session. Messages not moved by hand are filed by it at once.
     *
     * @param rule The rule.
     * @throws IllegalArgumentException If the rule is malformed.
     */
    public void saveRule(MailRule rule)
    {
        if(rule == null || !rule.isWellFormed())
        {
            throw new IllegalArgumentException("A rule needs an id, a name, a match and 1 to " + MailRule.MAX_CONDITIONS + " conditions");
        }

        if(this.client.sync().get(RULES, rule.ruleUuid().toString()) == null && this.client.sync().list(RULES).size() >= MailRule.MAX_RULES)
        {
            throw new IllegalArgumentException("An account has at most " + MailRule.MAX_RULES + " rules");
        }

        this.client.sync().put(RULES, rule.ruleUuid().toString(), Codec.encode(Encoding.MSGPACK, rule));
    }

    /**
     * Deletes a filter rule. What earlier changes recorded in messages' states stays.
     *
     * @param ruleUuid The rule.
     * @return True if it existed.
     */
    public boolean deleteRule(UUID ruleUuid)
    {
        return this.client.sync().delete(RULES, ruleUuid.toString());
    }

    /**
     * Sends a read receipt for mail that asked for one. Call it only when the user agrees, for this message or by a
     * setting of the app; nothing sends one on its own. Every session of the account sends at most one per message.
     *
     * @param opened The message read.
     * @return True if a receipt was sent, false if the message asked for none, came from this account or a host, did
     *         not verify, or was answered already.
     * @throws SocialboxException With CONFLICT if another device sent one meanwhile.
     */
    public boolean sendReadReceipt(OpenedMessage opened)
    {
        PeerAddress self = this.client.requireAddress();
        PeerAddress sender = opened.message().from();
        MailboxEntry entry = opened.entry();
        if(opened.mail() == null || !opened.mail().readReceipt() || sender.equals(self) || sender.isHost() || entry.verification() == null ||
                !entry.verification().isVerified() || this.getState(entry).hasFlag(MailFolder.FLAG_RECEIPT))
        {
            return false;
        }

        this.changeState(entry, state ->
        {
            if(state.hasFlag(MailFolder.FLAG_RECEIPT))
            {
                throw new SocialboxException(StandardError.CONFLICT, "A read receipt was already sent from another device");
            }

            List<String> flags = new ArrayList<>(state.flags());
            flags.add(MailFolder.FLAG_RECEIPT);
            return new MailboxState(state.folderUuid(), flags, state.labels());
        });

        try
        {
            ReadReceipt receipt = new ReadReceipt(opened.message().messageUuid(), System.currentTimeMillis());
            this.send(new MailDraft(InboxMessageType.RECEIPT, List.of(sender), null, null, null, null, Codec.toMap(receipt), null, null, null,
                    opened.message().threadUuid(), null));
        }
        catch(RuntimeException e)
        {
            this.setFlag(entry, MailFolder.FLAG_RECEIPT, false);
            throw e;
        }

        return true;
    }

    /**
     * Returns the read receipts of a sent message that asked for them.
     *
     * @param sent The sender's copy of the message.
     * @return The receipts, null if the message asked for none.
     */
    public SentReceipts getReadReceipts(MailboxEntry sent)
    {
        if(sent.summary() == null || sent.summary().messageUuid() == null)
        {
            return null;
        }

        byte[] value = this.client.sync().get(RECEIPTS, sent.summary().messageUuid().toString());
        return value == null ? null : Codec.decode(Encoding.MSGPACK, value, SentReceipts.class);
    }

    /**
     * Takes arriving read receipts and deletes them. A receipt counts only if it verified, its sender is a recipient of
     * a message of this account that asked for receipts, no receipt of that recipient was taken before, and its time
     * lies between the message's sending and the receipt's stamp. One whose sender's log could not be fetched yet is
     * kept and checked again on later syncs, for at most {@link #RECEIPT_RETRY}.
     */
    private void receiveReceipts(List<MailboxEntry> receipts)
    {
        PeerAddress self = this.client.requireAddress();
        long now = System.currentTimeMillis();
        List<MailboxEntry> done = new ArrayList<>();
        for(MailboxEntry entry : receipts)
        {
            MessageVerification verification = entry.verification();
            if(verification != null && verification.status() == MessageVerification.Status.UNAVAILABLE && now - entry.item().received() < RECEIPT_RETRY)
            {
                continue;
            }

            done.add(entry);
            if(entry.stamp() == null || verification == null || !verification.isVerified() || self.equals(entry.stamp().sender()))
            {
                continue;
            }

            try
            {
                ReadReceipt receipt = Codec.convert(this.open(entry).message().content(), ReadReceipt.class);
                if(receipt != null && receipt.isWellFormed())
                {
                    this.takeReceipt(entry.stamp().sender(), receipt, entry.stamp().time());
                }
            }
            catch(RuntimeException e)
            {
                Logger.getLogger(InboxMethods.class.getName()).log(Level.FINE, "A read receipt did not open", e);
            }
        }

        this.deleteForGood(done);
    }

    /**
     * Records one recipient's receipt in the sent message's record, once.
     *
     * @param reader The receipt's verified sender.
     * @param receipt The receipt.
     * @param stamped When the receipt's sender signed it (ms).
     */
    private void takeReceipt(PeerAddress reader, ReadReceipt receipt, long stamped)
    {
        String name = receipt.messageUuid().toString();
        this.client.sync().update(RECEIPTS, name, current ->
        {
            if(current == null)
            {
                return null;
            }

            SentReceipts sent = Codec.decode(Encoding.MSGPACK, current, SentReceipts.class);
            boolean timely = receipt.read() >= sent.sent() && receipt.read() <= stamped + ProtocolConstant.MAX_CLOCK_SKEW.getValue();
            if(!receipt.messageUuid().equals(sent.messageUuid()) || !sent.recipients().contains(reader) || sent.read().containsKey(reader.toString()) || !timely)
            {
                return current;
            }

            Map<String, Long> read = new LinkedHashMap<>(sent.read());
            read.put(reader.toString(), receipt.read());
            return Codec.encode(Encoding.MSGPACK, new SentReceipts(sent.messageUuid(), sent.sent(), sent.recipients(), read));
        });
    }

    /**
     * Returns whether an entry is a read receipt.
     */
    private static boolean isReceipt(MailboxEntry entry)
    {
        return entry.summary() != null && entry.summary().type() == InboxMessageType.RECEIPT;
    }

    /**
     * Decodes every record of a collection, skipping those that do not decode, which a newer client may have written.
     */
    private <T> List<T> decodeAll(String collection, Class<T> type)
    {
        List<T> values = new ArrayList<>();
        for(byte[] value : this.client.sync().getAll(collection).values())
        {
            try
            {
                values.add(Codec.decode(Encoding.MSGPACK, value, type));
            }
            catch(RuntimeException e)
            {
                Logger.getLogger(InboxMethods.class.getName()).log(Level.FINE, "A record of " + collection + " did not decode", e);
            }
        }

        return values;
    }

    /**
     * Names a muted thread by its sender too, since anyone can send under any thread id and muting one sender's
     * thread must never drop another's.
     */
    private static String muteName(PeerAddress sender, UUID threadUuid)
    {
        return sender + "/" + threadUuid;
    }

    /**
     * Records a state by record name.
     */
    private void setState(String name, MailboxState state)
    {
        if(state.equals(MailboxState.DEFAULT))
        {
            this.client.sync().delete(STATE, name);
            return;
        }

        this.client.sync().put(STATE, name, Codec.encode(Encoding.MSGPACK, state));
    }

    /**
     * Changes a message's state from its current value. If another device changed it meanwhile, the change runs again
     * on that device's state, so flags and folders set on two devices at once are both kept.
     *
     * @param entry The entry.
     * @param change The change to apply.
     */
    private void changeState(MailboxEntry entry, UnaryOperator<MailboxState> change)
    {
        this.client.sync().update(STATE, entry.stateName(), current ->
        {
            // The first change records what the filter rules gave the message
            MailboxState next = change.apply(current == null ? this.ruled(entry) : decodeState(current));
            return next.equals(MailboxState.DEFAULT) && this.ruled(entry).equals(MailboxState.DEFAULT) ? null : Codec.encode(Encoding.MSGPACK, next);
        });
    }

    /**
     * Decodes a state record.
     *
     * @param value The record's value.
     * @return The state, the default if none was recorded.
     */
    private static MailboxState decodeState(byte[] value)
    {
        return value == null ? MailboxState.DEFAULT : Codec.decode(Encoding.MSGPACK, value, MailboxState.class);
    }

    /**
     * Builds a failed verification.
     *
     * @param reason Why it failed.
     * @param signer The signer of the message.
     * @return The verification.
     */
    private static MessageVerification invalid(String reason, TypedKey signer)
    {
        return new MessageVerification(MessageVerification.Status.INVALID, reason, signer, -1);
    }

    /**
     * Returns the start of a text for summaries.
     *
     * @param text The text.
     * @return The snippet.
     */
    private static String snippet(String text)
    {
        if(text == null)
        {
            return null;
        }

        String collapsed = text.strip().replaceAll("\\s+", " ");
        return collapsed.length() <= SNIPPET_LENGTH ? collapsed : collapsed.substring(0, SNIPPET_LENGTH);
    }
}
