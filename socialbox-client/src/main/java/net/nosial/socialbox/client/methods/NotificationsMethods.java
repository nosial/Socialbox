package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailFolder;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.MailboxState;
import net.nosial.socialbox.client.objects.inbox.MessageVerification;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.client.objects.notifications.NotificationStack;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.inbox.AliasRole;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.notifications.NotificationActionType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.MessageAlias;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.inbox.NotificationResponse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class NotificationsMethods extends AbstractMethods
{
    private final Map<UUID, NotificationContent> contents;
    private final Map<UUID, List<Alias>> participants = new ConcurrentHashMap<>();
    private final Map<String, Consumer<NotificationEntry>> commands;

    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public NotificationsMethods(SocialboxClient client)
    {
        super(client);
        this.contents = new ConcurrentHashMap<>();
        this.commands = new ConcurrentHashMap<>();
    }

    /**
     * Brings the mailbox up to date and returns the notification stacks.
     *
     * @return The stacks, newest first.
     */
    public List<NotificationStack> sync()
    {
        this.client.inbox().sync();
        return this.listStacks();
    }

    /**
     * Returns every notification of the mailbox, newest first, whichever folder holds it (the trash aside).
     *
     * @return The notifications.
     */
    public List<NotificationEntry> listEntries()
    {
        Map<String, MailboxState> states = this.client.inbox().getStates();
        List<NotificationEntry> entries = new ArrayList<>();
        for(MailboxEntry entry : this.client.inbox().listEntries())
        {
            if(entry.summary() == null || entry.stamp() == null || entry.summary().type() != InboxMessageType.NOTIFICATION ||
                    InboxMethods.categoryOf(entry) != InboxCategory.NOTIFICATION ||
                    entry.verification().status() == MessageVerification.Status.INVALID)
            {
                continue;
            }

            MailboxState state = states.getOrDefault(entry.stateName(), MailboxState.DEFAULT);
            if(MailFolder.TRASH.equals(state.folderUuid()))
            {
                continue;
            }

            NotificationContent content = this.content(entry);
            entries.add(new NotificationEntry(entry, content, state.hasFlag(MailFolder.FLAG_SEEN), content == null ? List.of() :
                    this.participants.getOrDefault(entry.item().itemUuid(), List.of())));
        }

        entries.sort(Comparator.comparingLong(NotificationEntry::time).reversed());
        return entries;
    }

    /**
     * Returns the notifications stacked by sender and thread, the stack with the newest notification first.
     *
     * @return The stacks.
     */
    public List<NotificationStack> listStacks()
    {
        Map<String, List<NotificationEntry>> grouped = new LinkedHashMap<>();
        for(NotificationEntry entry : this.listEntries())
        {
            grouped.computeIfAbsent(entry.sender() + "/" + entry.threadUuid(), key -> new ArrayList<>()).add(entry);
        }

        List<NotificationStack> stacks = new ArrayList<>();
        for(List<NotificationEntry> entries : grouped.values())
        {
            NotificationEntry latest = entries.getFirst();
            stacks.add(new NotificationStack(latest.threadUuid(), latest.sender(), List.copyOf(entries),
                    this.client.inbox().isThreadMuted(latest.threadUuid(), latest.sender())));
        }

        return stacks;
    }

    /**
     * Returns how many notifications are unread.
     *
     * @return The count.
     */
    public long unread()
    {
        return this.listEntries().stream().filter(entry -> !entry.read()).count();
    }

    /**
     * Marks notifications read or unread, on every session.
     *
     * @param entries The notifications.
     * @param read Whether read.
     */
    public void setRead(List<NotificationEntry> entries, boolean read)
    {
        for(NotificationEntry entry : entries)
        {
            if(entry.read() != read)
            {
                this.client.inbox().setFlag(entry.entry(), MailFolder.FLAG_SEEN, read);
            }
        }
    }

    /**
     * Dismisses notifications, deleting them for good on every session.
     *
     * @param entries The notifications.
     */
    public void delete(List<NotificationEntry> entries)
    {
        this.client.inbox().deleteForGood(entries.stream().map(NotificationEntry::entry).toList());
        entries.forEach(entry -> this.contents.remove(entry.entry().item().itemUuid()));
    }

    /**
     * Unsubscribes from a notification's thread, or subscribes again. Every session drops the thread's new
     * notifications from now on, whatever the sender does; the sender is also asked to stop (or resume) when the
     * notification says it honors that, which a host does on its own server and a bot with a response message.
     *
     * @param entry A notification of the thread.
     * @param muted Whether to unsubscribe.
     */
    public void setMuted(NotificationEntry entry, boolean muted)
    {
        this.client.inbox().setThreadMuted(entry.threadUuid(), entry.sender(), muted);
        if(entry.content() == null || !entry.content().unsubscribable())
        {
            return;
        }

        if(entry.sender().isHost())
        {
            this.mute(entry.sender().domain(), List.of(entry.threadUuid()), muted);
        }
        else if(muted)
        {
            this.respondToBot(entry, NotificationResponse.UNSUBSCRIBE);
        }
    }

    /**
     * Unsubscribes from notification threads a server's host sends (or subscribes again), on that server.
     *
     * @param domain The server's domain.
     * @param threadUuids The thread ids.
     * @param muted Whether to unsubscribe.
     */
    public void mute(String domain, List<UUID> threadUuids, boolean muted)
    {
        this.client.forDomain(domain).call(StandardMethod.NOTIFICATIONS_MUTE, parameters("thread_uuids", threadUuids, "muted", muted), Boolean.class);
    }

    /**
     * Returns which of the given threads of a server's host this account unsubscribed from, on that server.
     *
     * @param domain The server's domain.
     * @param threadUuids The thread ids.
     * @return The muted ones.
     */
    public List<UUID> listMuted(String domain, List<UUID> threadUuids)
    {
        return List.of(this.client.forDomain(domain).call(StandardMethod.NOTIFICATIONS_LIST_MUTED, parameters("thread_uuids", threadUuids), UUID[].class));
    }

    /**
     * Returns the thread id a server's host sends notifications of a topic under.
     *
     * @param domain The server's domain.
     * @param topic The server's name of the topic, such as {@code board:!tech@example.com#<post>}.
     * @return The thread id.
     */
    public static UUID threadUuid(String domain, String topic)
    {
        return NotificationContent.threadUuid(PeerAddress.host(domain), topic);
    }

    /**
     * Registers the handler of a client command notifications may carry as an action (such as {@code boards.join}).
     *
     * @param command The command.
     * @param handler What it does with the notification it came from.
     */
    public void registerCommand(String command, Consumer<NotificationEntry> handler)
    {
        this.commands.put(command, handler);
    }

    /**
     * Runs one of a notification's actions, chosen by the user. Opening a link is the caller's; client commands run
     * their registered handler (unknown commands are refused); responses are sent to the sender. Every action is
     * taken by this account's own client, with its own keys, so a sender can offer choices but never act for the
     * account.
     *
     * @param entry The notification.
     * @param action The action.
     * @throws IllegalArgumentException If the notification is not verified, or the action unknown.
     */
    public void act(NotificationEntry entry, NotificationAction action)
    {
        if(!entry.isVerified() || entry.content().getAction(action.id()) == null)
        {
            throw new IllegalArgumentException("Not an action of this notification");
        }

        boolean answers = action.type() == NotificationActionType.CLIENT || action.type() == NotificationActionType.RESPOND;
        String answered = answers ? this.answerOf(entry) : null;
        if(answered != null)
        {
            throw new SocialboxException(StandardError.CONFLICT, "This notification was already answered (" + answered + ")");
        }

        if(action.type() == NotificationActionType.CLIENT)
        {
            Consumer<NotificationEntry> handler = this.commands.get(action.command());
            if(handler == null)
            {
                throw new IllegalArgumentException("Unknown command: " + action.command());
            }

            handler.accept(entry);
        }
        else if(action.type() == NotificationActionType.RESPOND)
        {
            // Responses are mail to the bot that asked; hosts take none (their actions open or run client commands)
            if(entry.sender().isHost())
            {
                throw new IllegalArgumentException("Hosts take no responses");
            }

            this.respondToBot(entry, action.id());
        }

        if(answers)
        {
            this.client.inbox().setAnswer(entry.entry(), "action:" + action.id());
        }
        else
        {
            this.setRead(List.of(entry), true);
        }
    }

    /**
     * Returns which action answered a notification, on any of this account's devices.
     *
     * @param entry The notification.
     * @return The action's id, or null if none was taken.
     */
    public String answerOf(NotificationEntry entry)
    {
        String answer = this.client.inbox().getAnswer(entry.entry());
        return answer != null && answer.startsWith("action:") ? answer.substring("action:".length()) : answer;
    }

    /**
     * Returns the parsed notification content for a verified mailbox entry, using the cached content when available.
     * Opens the message when needed, converts its payload to notification content, validates that the content is
     * well formed and belongs to the entry's thread, and caches the content and participant aliases. Returns null when
     * the entry is unverified, the content is missing or invalid, the thread does not match, or the message cannot be
     * opened or converted.
     *
     * @param entry The mailbox entry whose notification content is requested.
     * @return The notification content, or null if no valid content is available.
     */
    private NotificationContent content(MailboxEntry entry)
    {
        NotificationContent cached = this.contents.get(entry.item().itemUuid());
        if(cached != null || !entry.verification().isVerified())
        {
            return cached;
        }

        try
        {
            OpenedMessage opened = this.client.inbox().open(entry);
            NotificationContent content = Codec.convert(opened.message().content(), NotificationContent.class);
            if(content == null || !content.isWellFormed() || !Objects.equals(opened.message().threadUuid(), entry.summary().threadUuid()))
            {
                return null;
            }

            this.participants.put(entry.item().itemUuid(), opened.message().aliases().stream().filter(alias -> alias.role() == AliasRole.PARTICIPANT)
                    .map(MessageAlias::alias).toList());
            this.contents.put(entry.item().itemUuid(), content);
            return content;
        }
        catch(SocialboxException | IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Sends a response message to the bot that sent the notification, identifying the notification, its thread, and the
     * chosen action.
     *
     * @param entry The notification being answered.
     * @param action The chosen action's identifier.
     */
    private void respondToBot(NotificationEntry entry, String action)
    {
        NotificationResponse response = new NotificationResponse(entry.entry().summary().messageUuid(), entry.threadUuid(), action);
        this.client.inbox().send(new MailDraft(InboxMessageType.RESPONSE, List.of(entry.sender()), null, null, null, null, null,
                Codec.toMap(response), null, entry.entry().summary().messageUuid(), null, entry.threadUuid(), null));
    }
}
