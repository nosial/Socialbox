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

import net.nosial.socialbox.classes.UpdateStreams;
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
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.notifications.NotificationActionType;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.inbox.NotificationResponse;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public final class NotificationsMethods extends AbstractMethods
{
    private static final int MAX_ALERTED = 1_000;
    private static final long ALERT_LIFETIME = 86_400_000L;
    private static final int DISMISS_BATCH = 256;

    private final Map<UUID, NotificationContent> contents;
    private final Map<String, Consumer<NotificationEntry>> commands;
    private final Map<UUID, NotificationEntry> alerts = new LinkedHashMap<>();
    private final Map<UUID, Boolean> alerted = new LinkedHashMap<>()
    {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest)
        {
            return this.size() > MAX_ALERTED;
        }
    };
    private long alertCursor;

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
            entries.add(new NotificationEntry(entry, content, state.hasFlag(MailFolder.FLAG_SEEN)));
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
     * Marks notifications read or unread, on every session. An alert that was read is dismissed.
     *
     * @param entries The notifications.
     * @param read Whether read.
     */
    public void setRead(List<NotificationEntry> entries, boolean read)
    {
        if(read)
        {
            this.dismissAlerts(entries.stream().filter(NotificationEntry::isAlert).toList());
        }

        for(NotificationEntry entry : entries)
        {
            if(!entry.isAlert() && entry.read() != read)
            {
                this.client.inbox().setFlag(entry.entry(), MailFolder.FLAG_SEEN, read);
            }
        }
    }

    /**
     * Dismisses notifications and alerts, deleting them for good on every session.
     *
     * @param entries The notifications.
     */
    public void delete(List<NotificationEntry> entries)
    {
        this.dismissAlerts(entries.stream().filter(NotificationEntry::isAlert).toList());
        this.client.inbox().deleteForGood(entries.stream().filter(entry -> !entry.isAlert()).map(NotificationEntry::entry).toList());
        entries.forEach(entry -> this.forget(entry.entry().item().itemUuid()));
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
        if(entry.isAlert())
        {
            this.setAlertsMuted((ChatAddress) entry.content().link().target(), muted);
            return;
        }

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
     * Reads the account's device alerts that came since the last call. An application that follows the {@code alerts}
     * stream hands its pages to {@link #openAlerts} instead. A device that wakes up reads its other streams first, so
     * that what the account read or muted elsewhere is known here before anything shows.
     *
     * @return The alerts to show now.
     */
    public List<NotificationEntry> syncAlerts()
    {
        List<NotificationEntry> opened = new ArrayList<>();
        while(true)
        {
            long after;
            synchronized(this.alerts)
            {
                after = this.alertCursor;
            }

            UpdatePage page = this.client.updates().poll(List.of(UpdateCursor.of(UpdateStreams.ALERTS, after)), null, null).streams().getFirst();
            opened.addAll(this.openAlerts(page));
            synchronized(this.alerts)
            {
                this.alertCursor = page.cursor();
            }

            if(!page.more() && !(page.reset() && after != 0))
            {
                break;
            }
        }

        Set<UUID> held = this.listAlerts().stream().map(alert -> alert.entry().item().itemUuid()).collect(Collectors.toSet());
        opened.removeIf(alert -> !held.contains(alert.entry().item().itemUuid()));
        return opened;
    }

    /**
     * Opens the alerts of a page of the {@code alerts} stream, and takes down those dismissed on another device. An alert
     * shows only if all of this holds.
     *
     * @param page The page.
     * @return The alerts to show now, in order.
     */
    public List<NotificationEntry> openAlerts(UpdatePage page)
    {
        List<NotificationEntry> opened = new ArrayList<>();
        if(page == null || !UpdateStreams.ALERTS.equals(page.stream()))
        {
            return opened;
        }

        for(Object value : page.items())
        {
            InboxItem item = value == null ? null : Codec.convert(value, InboxItem.class);
            if(item == null || item.itemUuid() == null)
            {
                continue;
            }

            if(item.deleted())
            {
                this.removeAlert(item.itemUuid());
                opened.removeIf(alert -> alert.entry().item().itemUuid().equals(item.itemUuid()));
                continue;
            }

            NotificationEntry alert = this.openAlert(item);
            if(alert != null)
            {
                synchronized(this.alerts)
                {
                    // Known by its message too, so neither the server nor a sender shows one message twice
                    boolean known = this.alerted.putIfAbsent(item.deliveryUuid(), Boolean.TRUE) != null;
                    if(this.alerted.putIfAbsent(alert.content().link().itemUuid(), Boolean.TRUE) != null || known)
                    {
                        continue;
                    }

                    this.alerts.put(item.itemUuid(), alert);
                }

                opened.add(alert);
            }
        }

        return opened;
    }

    /**
     * Opens one alert, null if it must not show.
     *
     * @param item The inbox item.
     * @return The alert, or null.
     */
    private NotificationEntry openAlert(InboxItem item)
    {
        try
        {
            MailboxEntry entry = this.client.inbox().openAlert(item);
            if(entry == null || !entry.verification().isVerified() || entry.summary().type() != InboxMessageType.ALERT || !isCurrent(entry))
            {
                return null;
            }

            NotificationContent content = this.content(entry);
            NotificationCategory category = content == null ? null : NotificationCategory.of(content.category());
            Hotlink link = content == null ? null : content.link();
            if(category == null || !category.isAlert() || link == null || link.itemUuid() == null || !(link.target() instanceof ChatAddress chat) ||
                    !chat.alertThread().equals(entry.summary().threadUuid()))
            {
                this.forget(item.itemUuid());
                return null;
            }

            List<PeerAddress> people = content.participants();
            this.forget(item.itemUuid());
            if(!people.isEmpty() && people.stream().allMatch(this.client.contacts()::isBlocked))
            {
                return null;
            }

            return !this.client.chats().mayAlert(chat, entry.stamp().sender()) || this.isAlertsMuted(chat) || this.isRead(chat, link.itemUuid(), null) ? null :
                    new NotificationEntry(entry, content, false);
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Returns whether the account read a message, or it is gone. A chat that cannot be reached tells neither.
     *
     * @param chat The chat.
     * @param messageUuid The message.
     * @param read The position read up to, null for what the account's devices recorded.
     */
    private boolean isRead(ChatAddress chat, UUID messageUuid, Long read)
    {
        try
        {
            return this.client.chats().positionOf(chat, messageUuid) <= (read == null ? this.client.chats().getRead(chat.toString()) : read);
        }
        catch(SocialboxException | CryptographyException | VerificationException e)
        {
            return false;
        }
    }

    /**
     * Returns whether an alert is current enough to show, and not too far in the future.
     *
     * @param entry The mailbox entry.
     * @return True if current.
     */
    private static boolean isCurrent(MailboxEntry entry)
    {
        long age = System.currentTimeMillis() - entry.stamp().time();
        return age >= -ProtocolConstant.MAX_CLOCK_SKEW.getValue() && age <= ALERT_LIFETIME + ProtocolConstant.MAX_CLOCK_SKEW.getValue();
    }

    /**
     * Returns the alerts nobody dismissed yet, newest first.
     *
     * @return The alerts.
     */
    public List<NotificationEntry> listAlerts()
    {
        synchronized(this.alerts)
        {
            this.alerts.values().removeIf(alert -> !isCurrent(alert.entry()));
            return this.alerts.values().stream().sorted(Comparator.comparingLong(NotificationEntry::time).reversed()).toList();
        }
    }

    /**
     * Dismisses alerts on every device of the account. Devices that are away never show them.
     *
     * @param entries The alerts.
     */
    public void dismissAlerts(List<NotificationEntry> entries)
    {
        List<UUID> itemUuids = entries.stream().map(alert -> alert.entry().item().itemUuid()).toList();
        for(int from = 0; from < itemUuids.size(); from += DISMISS_BATCH)
        {
            List<UUID> batch = itemUuids.subList(from, Math.min(itemUuids.size(), from + DISMISS_BATCH));
            this.call(StandardMethod.INBOX_DISMISS_ALERTS, parameters("item_uuids", batch), Boolean.class);
            batch.forEach(this::removeAlert);
        }
    }

    /**
     * Dismisses, in the background, the alerts of a chat about messages the account just read here.
     *
     * @param chat The chat's address.
     * @param position The position read up to.
     */
    void dismissRead(String chat, long position)
    {
        List<NotificationEntry> held = this.listAlerts().stream().filter(alert -> alert.content().link().target().toString().equals(chat)).toList();
        if(held.isEmpty())
        {
            return;
        }

        Thread.ofVirtual().name("socialbox-alerts-dismiss").start(() ->
        {
            try
            {
                this.dismissAlerts(held.stream().filter(alert -> this.isRead((ChatAddress) alert.content().link().target(), alert.content().link().itemUuid(),
                        position)).toList());
            }
            catch(SocialboxException ignored)
            {
                // The other devices compare the message with the read position themselves
            }
        });
    }

    /**
     * Stops a chat's mentions and replies from alerting any device of the account, or lets them again, whoever sends
     * them. What the chat's host notifies about otherwise (a ban, a change of role) still comes. The host of a public
     * chat is asked to stop too. That of a private chat is not, since asking would tell it who is a member.
     *
     * @param chat The chat.
     * @param muted Whether to mute it.
     */
    public void setAlertsMuted(ChatAddress chat, boolean muted)
    {
        this.client.inbox().setThreadMuted(chat.alertThread(), PeerAddress.host(chat.domain()), muted);
        if(!chat.isPrivate())
        {
            this.mute(chat.domain(), List.of(chat.alertThread()), muted);
        }
    }

    /**
     * Returns whether the account muted a chat's alerts.
     *
     * @param chat The chat.
     * @return True if muted.
     */
    public boolean isAlertsMuted(ChatAddress chat)
    {
        return this.client.inbox().isThreadMuted(chat.alertThread(), PeerAddress.host(chat.domain()));
    }

    /**
     * Mutes a direct chat on every device of the account, or lets it be heard again. No server is told. The mute covers
     * the whole conversation, so it holds in the new chat after the peer moved to another address.
     *
     * @param chatUuid The direct chat.
     * @param muted Whether to mute it.
     */
    public void setAlertsMuted(UUID chatUuid, boolean muted)
    {
        this.client.chats().listConversation(chatUuid).forEach(chat -> this.client.inbox().setThreadMuted(chat.chatUuid(), chat.peer(), muted));
    }

    /**
     * Returns whether the account muted a direct chat.
     *
     * @param chatUuid The direct chat.
     * @return True if muted.
     */
    public boolean isAlertsMuted(UUID chatUuid)
    {
        return this.client.chats().listConversation(chatUuid).stream().anyMatch(chat -> this.client.inbox().isThreadMuted(chat.chatUuid(), chat.peer()));
    }

    /**
     * Removes an alert from the list of those that show, on this device only.
     *
     * @param itemUuid The inbox item.
     */
    private void removeAlert(UUID itemUuid)
    {
        synchronized(this.alerts)
        {
            this.alerts.remove(itemUuid);
        }
    }

    /**
     * Forgets a notification's content, on this device only.
     *
     * @param itemUuid The inbox item.
     */
    private void forget(UUID itemUuid)
    {
        this.contents.remove(itemUuid);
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
     * the entry is unverified, the content is missing, invalid or not its sender's to send, the thread does not match, or the message cannot be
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
            if(content == null || !content.isWellFormed() || !Objects.equals(opened.message().threadUuid(), entry.summary().threadUuid()) ||
                    (entry.summary().type() == InboxMessageType.NOTIFICATION && !content.mayComeFrom(entry.stamp().sender(), this.client.requireAddress())))
            {
                return null;
            }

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
        this.client.inbox().send(new MailDraft(InboxMessageType.RESPONSE, List.of(entry.sender()), null, null, null, null,
                Codec.toMap(response), null, entry.entry().summary().messageUuid(), null, entry.threadUuid(), null));
    }
}
