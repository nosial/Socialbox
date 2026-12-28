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

package net.nosial.socialbox.server.classes;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.inbox.NotificationDetails;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.server.classes.stores.StoreQueue;
import net.nosial.socialbox.server.classes.stores.TransientStore;

import java.time.Duration;
import java.util.UUID;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

public final class Notifications
{
    private static final Object[] LOCKS = new Object[256];
    private static final int MAX_ALERTED = 10;
    private static final Cache<String, Boolean> MUTES = Caffeine.newBuilder().maximumSize(500_000).expireAfterAccess(Duration.ofMinutes(30)).build();
    static final StoreQueue<NotificationThread> THREADS = TransientStore.queue("notification_threads", NotificationThread.class);

    static
    {
        for(int i = 0; i < LOCKS.length; i++)
        {
            LOCKS[i] = new Object();
        }
    }

    /**
     * One recipient's notification thread.
     *
     * @param topic This server's name of the topic.
     * @param category What happened last.
     * @param count Events not yet sent.
     * @param participants The accounts the events are about, newest first.
     * @param title The latest title.
     * @param text The latest excerpt, may be null.
     * @param link What it is about, may be null.
     * @param actions The latest buttons.
     * @param details The latest values of what happened, may be null.
     * @param version Bumped by every event, so a send does not drop events that came during it.
     * @param firstAt When the oldest unsent event happened.
     * @param dueAt When to send, 0 when nothing is waiting.
     * @param lastSent When a notification of the thread was last sent.
     * @param attempts Failed attempts of what is waiting.
     */
    public record NotificationThread(String topic, String category, int count, List<String> participants, String title, String text,
                                     Hotlink link, List<NotificationAction> actions, NotificationDetails details, long version, long firstAt, long dueAt, long lastSent,
                                     int attempts)
    {
    }

    /**
     * Changes one thread atomically.
     *
     * @param recipient The recipient.
     * @param threadUuid The thread.
     * @param change Returns the new state from the current one (null when absent); null removes the thread.
     */
    static void update(PeerAddress recipient, UUID threadUuid, UnaryOperator<NotificationThread> change)
    {
        String owner = recipient.toString();
        String key = threadUuid.toString();
        synchronized(LOCKS[Math.floorMod((owner + key).hashCode(), LOCKS.length)])
        {
            StoreQueue.Item<NotificationThread> current = THREADS.get(owner, key);
            NotificationThread next = change.apply(current == null ? null : current.value());
            if(next == null)
            {
                if(current != null)
                {
                    THREADS.remove(owner, key);
                }

                return;
            }

            THREADS.put(owner, key, next, next.dueAt() == 0 ? Long.MAX_VALUE : next.dueAt());
        }
    }

    /**
     * Queues an event for an account.
     *
     * @param recipient The account to notify.
     * @param participants The accounts the event is about (the recipient itself is left out).
     * @param topic The calling function set's name of what the event is about.
     * @param type What happened. Something in real time ({@link NotificationCategory#isAlert()}) goes out at once as an alert to
     *             the account's devices, anything else after a delay as a notification for its mailbox.
     * @param title The name of what it is about, as people gave it. Nothing here is a sentence of this server.
     * @param text An excerpt of what someone wrote in plain text, escaped into the notification's Basic markup; may be null.
     * @param link What it is about, may be null.
     * @param actions The buttons, may be empty.
     * @param details The values of what happened, null if the category says it all.
     */
    public static void notify(PeerAddress recipient, List<PeerAddress> participants, String topic, NotificationCategory type, String title, String text, Hotlink link, List<NotificationAction> actions,
                              NotificationDetails details)
    {
        if(recipient == null || recipient.isHost() || topic == null || topic.isBlank() || topic.length() > NotificationContent.MAX_TOPIC ||
                type == null)
        {
            return;
        }

        UUID threadUuid = threadUuid(topic);
        if(type.isUnsubscribable() && isMuted(recipient, threadUuid))
        {
            return;
        }

        List<NotificationAction> buttons = actions == null ? List.of() : actions.stream().limit(NotificationContent.MAX_ACTIONS).toList();
        List<PeerAddress> others = participants == null ? List.of() : participants.stream().filter(participant -> participant != null &&
                !participant.isHost() && !participant.equals(recipient)).toList();
        String shortTitle = title == null ? null : NotificationContent.shorten(title, NotificationContent.MAX_TITLE);
        String shortText = text == null ? null : Markup.escape(NotificationContent.shorten(text, NotificationContent.MAX_TEXT / 6));
        long now = System.currentTimeMillis();
        String category = type.getName();
        long delay = type.isAlert() ? 0 : Configuration.getLimitsConfiguration().get(ServerLimit.NOTIFICATIONS_DELAY);
        long window = window(category);
        int maxParticipants = type.isAlert() ? MAX_ALERTED : NotificationContent.MAX_PARTICIPANTS;

        update(recipient, threadUuid, thread ->
        {
            if(thread == null)
            {
                // Versions start at the current time, so a thread that was dropped and begins again never takes the sealed
                // delivery of its earlier life for its own
                return new NotificationThread(topic, category, 1, merge(List.of(), others, maxParticipants), shortTitle, shortText, link, buttons, details, now, now,
                        now + delay, 0, 0);
            }

            boolean pending = thread.dueAt() != 0;
            long due = pending ? thread.dueAt() : Math.max(now + delay, thread.lastSent() + window);
            return new NotificationThread(topic, category, thread.count() + 1, merge(thread.participants(), others, maxParticipants), shortTitle,
                    shortText, link, buttons, details, thread.version() + 1, pending ? thread.firstAt() : now, due, thread.lastSent(),
                    pending ? thread.attempts() : 0);
        });
        if(type.isAlert())
        {
            Notifier.wake();
        }
    }

    /**
     * Returns the window of time after which a notification thread is sent, depending on whether it is an alert or not.
     *
     * @param category The category.
     * @return The window (ms).
     */
    static long window(String category)
    {
        return Configuration.getLimitsConfiguration().get(isAlert(category) ? ServerLimit.ALERTS_WINDOW : ServerLimit.NOTIFICATIONS_WINDOW);
    }

    /**
     * Returns whether a category is an alert, which goes out at once to the account's devices instead of after a delay to its mailbox.
     *
     * @param category The category.
     * @return True if it is an alert.
     */
    static boolean isAlert(String category)
    {
        NotificationCategory type = NotificationCategory.of(category);
        return type != null && type.isAlert();
    }

    /**
     * Returns whether a category is unsubscribable, which an account can mute to stop notifications of it.
     *
     * @param category The category.
     * @return True if it is unsubscribable.
     */
    static boolean isUnsubscribable(String category)
    {
        NotificationCategory type = NotificationCategory.of(category);
        return type == null || type.isUnsubscribable();
    }
    /**
     * Unsubscribes an account from notification threads of this server, or subscribes it again. Unsubscribing also
     * drops what was waiting to be sent.
     *
     * @param address The account (of any domain).
     * @param threadUuids The thread ids (16 bytes each).
     * @param muted Whether to unsubscribe.
     */
    public static void setMuted(PeerAddress address, List<UUID> threadUuids, boolean muted)
    {
        long now = System.currentTimeMillis();
        for(UUID threadUuid : threadUuids)
        {
            if(muted)
            {
                DatabaseConnection.update("INSERT IGNORE INTO notification_mutes (address, thread_uuid, created) VALUES (?, ?, ?)", address.toString(),
                        threadUuid, now);
                MUTES.put(address + "|" + threadUuid, Boolean.TRUE);
                update(address, threadUuid, thread -> thread != null && isUnsubscribable(thread.category()) ? null : thread);
            }
            else
            {
                DatabaseConnection.update("DELETE FROM notification_mutes WHERE address=? AND thread_uuid=?", address.toString(), threadUuid);
                MUTES.put(address + "|" + threadUuid, Boolean.FALSE);
            }
        }

        if(muted)
        {
            long max = Configuration.getLimitsConfiguration().get(ServerLimit.NOTIFICATIONS_MAX_MUTES);
            long excess = DatabaseConnection.count("SELECT COUNT(*) FROM notification_mutes WHERE address=?", address.toString()) - max;
            if(excess > 0)
            {
                DatabaseConnection.update("DELETE FROM notification_mutes WHERE address=? ORDER BY created, thread_uuid LIMIT ?", address.toString(), excess);
                String prefix = address + "|";
                MUTES.asMap().keySet().removeIf(key -> key.startsWith(prefix));
            }
        }
    }

    /**
     * Forgets unsubscriptions older than {@code notifications_mute_retention}.
     *
     * @return The number forgotten.
     */
    public static int purgeMutes()
    {
        long cutoff = System.currentTimeMillis() - Configuration.getLimitsConfiguration().get(ServerLimit.NOTIFICATIONS_MUTE_RETENTION);
        int purged = 0;
        for(int batch = 0, deleted = 1000; batch < 1000 && deleted == 1000; batch++)
        {
            deleted = DatabaseConnection.update("DELETE FROM notification_mutes WHERE created<? LIMIT 1000", cutoff);
            purged += deleted;
        }

        if(purged > 0)
        {
            MUTES.invalidateAll();
        }

        return purged;
    }

    /**
     * Returns which of the given threads an account unsubscribed from.
     *
     * @param address The account.
     * @param threadUuids The thread ids.
     * @return The muted ones.
     */
    public static List<UUID> getMuted(PeerAddress address, List<UUID> threadUuids)
    {
        List<UUID> muted = new ArrayList<>();
        for(UUID threadUuid : threadUuids)
        {
            if(isMuted(address, threadUuid))
            {
                muted.add(threadUuid);
            }
        }

        return muted;
    }

    /**
     * Returns whether an account unsubscribed from a thread.
     *
     * @param address The account.
     * @param threadUuid The thread id.
     * @return True if muted.
     */
    public static boolean isMuted(PeerAddress address, UUID threadUuid)
    {
        return MUTES.get(address + "|" + threadUuid, ignored -> DatabaseConnection.count("SELECT COUNT(*) FROM notification_mutes WHERE address=? AND " +
                "thread_uuid=?", address.toString(), threadUuid) > 0);
    }

    /**
     * Forgets the cached mutes of an address whose account is gone ({@code Federation}).
     *
     * @param address The address.
     */
    public static void forget(PeerAddress address)
    {
        String prefix = address + "|";
        MUTES.asMap().keySet().removeIf(key -> key.startsWith(prefix));
        THREADS.drop(address.toString());
    }

    /**
     * Loads in batches whether accounts unsubscribed from a topic's thread, so notifying every watcher of a busy post
     * costs a query per thousand watchers instead of one per watcher. Cached values are kept because they are newer.
     *
     * @param addresses The accounts.
     * @param topic The topic.
     */
    public static void preloadMutes(Collection<PeerAddress> addresses, String topic)
    {
        UUID threadUuid = threadUuid(topic);
        List<String> missing = addresses.stream().map(PeerAddress::toString).filter(address -> MUTES.getIfPresent(address + "|" + threadUuid) == null)
                .distinct().toList();
        for(int from = 0; from < missing.size(); from += 1000)
        {
            List<String> batch = missing.subList(from, Math.min(missing.size(), from + 1000));
            Set<String> muted = new HashSet<>(DatabaseConnection.query("SELECT address FROM notification_mutes WHERE thread_uuid=? AND address IN (" +
                    DatabaseConnection.placeholders(batch.size()) + ")", resultSet -> resultSet.getString("address"),
                    DatabaseConnection.parameters(List.of(threadUuid), batch)));
            batch.forEach(address -> MUTES.asMap().putIfAbsent(address + "|" + threadUuid, muted.contains(address)));
        }
    }

    /**
     * Returns the thread id this server's notifications of a topic are sent under.
     *
     * @param topic The topic.
     * @return The 16 byte thread id.
     */
    public static UUID threadUuid(String topic)
    {
        return NotificationContent.threadUuid(PeerAddress.host(ServerIdentity.getDomain()), topic);
    }

    /**
     * Forgets threads nothing is waiting in once their window is over, and sent notifications past their lifetime.
     *
     * @return The number of rows removed.
     */
    public static int purge()
    {
        long now = System.currentTimeMillis();
        int purged = 0;
        for(String owner : THREADS.owners())
        {
            for(StoreQueue.Item<NotificationThread> item : THREADS.list(owner))
            {
                if(item.value().dueAt() == 0 && item.value().lastSent() < now - window(item.value().category()))
                {
                    PeerAddress recipient = PeerAddress.parse(owner);
                    UUID threadUuid = UUID.fromString(item.key());
                    update(recipient, threadUuid, thread -> thread != null && thread.dueAt() == 0 && thread.lastSent() < now - window(thread.category()) ? null : thread);
                    purged++;
                }
            }
        }

        return purged;
    }

    /**
     * Merges newly added peer addresses with known address strings, keeping newly added addresses first in reverse input
     * order, removing duplicates, and limiting the result to the requested maximum size.
     *
     * @param known The existing address strings.
     * @param added The peer addresses to add.
     * @param max The maximum number of address strings to return.
     * @return The merged address strings.
     */
    private static List<String> merge(List<String> known, List<PeerAddress> added, int max)
    {
        Set<String> merged = new LinkedHashSet<>();
        for(int i = added.size() - 1; i >= 0; i--)
        {
            merged.add(added.get(i).toString());
        }

        merged.addAll(known);
        return merged.stream().limit(max).toList();
    }
}
