package net.nosial.socialbox.server.classes;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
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
     * @param version Bumped by every event, so a send does not drop events that came during it.
     * @param firstAt When the oldest unsent event happened.
     * @param dueAt When to send, 0 when nothing is waiting.
     * @param lastSent When a notification of the thread was last sent.
     * @param attempts Failed attempts of what is waiting.
     */
    public record NotificationThread(String topic, String category, int count, List<String> participants, String title, String text,
                                     Hotlink link, List<NotificationAction> actions, long version, long firstAt, long dueAt, long lastSent,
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
     * @param category What happened, in the function set's namespace (e.g. {@code boards.reply}).
     * @param title A short title.
     * @param text An excerpt in plain text, escaped into the notification's Basic markup; may be null.
     * @param link What it is about, may be null.
     * @param actions The buttons, may be empty.
     */
    public static void notify(PeerAddress recipient, List<PeerAddress> participants, String topic, String category, String title, String text, Hotlink link, List<NotificationAction> actions)
    {
        if(recipient == null || recipient.isHost() || topic == null || topic.isBlank() || topic.length() > NotificationContent.MAX_TOPIC ||
                category == null || category.length() > NotificationContent.MAX_CATEGORY)
        {
            return;
        }

        UUID threadUuid = threadUuid(topic);
        if(isMuted(recipient, threadUuid))
        {
            return;
        }

        List<NotificationAction> buttons = actions == null ? List.of() : actions.stream().limit(NotificationContent.MAX_ACTIONS).toList();
        List<PeerAddress> others = participants == null ? List.of() : participants.stream().filter(participant -> participant != null &&
                !participant.isHost() && !participant.equals(recipient)).toList();
        String shortTitle = NotificationContent.shorten(title == null ? "" : title, NotificationContent.MAX_TITLE);
        String shortText = text == null ? null : Markup.escape(NotificationContent.shorten(text, NotificationContent.MAX_TEXT / 6));
        long now = System.currentTimeMillis();
        long delay = Configuration.getLimitsConfiguration().get(ServerLimit.NOTIFICATIONS_DELAY);
        long window = Configuration.getLimitsConfiguration().get(ServerLimit.NOTIFICATIONS_WINDOW);
        int maxParticipants = (int) Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_ALIASES);

        update(recipient, threadUuid, thread ->
        {
            if(thread == null)
            {
                return new NotificationThread(topic, category, 1, merge(List.of(), others, maxParticipants), shortTitle, shortText, link, buttons, 1, now,
                        now + delay, 0, 0);
            }

            boolean pending = thread.dueAt() != 0;
            long due = pending ? thread.dueAt() : Math.max(now + delay, thread.lastSent() + window);
            return new NotificationThread(topic, category, thread.count() + 1, merge(thread.participants(), others, maxParticipants), shortTitle,
                    shortText, link, buttons, thread.version() + 1, pending ? thread.firstAt() : now, due, thread.lastSent(),
                    pending ? thread.attempts() : 0);
        });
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
                update(address, threadUuid, thread -> null);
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
        long window = Configuration.getLimitsConfiguration().get(ServerLimit.NOTIFICATIONS_WINDOW);
        int purged = 0;
        for(String owner : THREADS.owners())
        {
            for(StoreQueue.Item<NotificationThread> item : THREADS.list(owner))
            {
                if(item.value().dueAt() == 0 && item.value().lastSent() < now - window)
                {
                    PeerAddress recipient = PeerAddress.parse(owner);
                    UUID threadUuid = UUID.fromString(item.key());
                    update(recipient, threadUuid, thread -> thread != null && thread.dueAt() == 0 && thread.lastSent() < now - window ? null : thread);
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
