package net.nosial.socialbox.server.enums;

import net.nosial.socialbox.interfaces.LimitInterface;
import net.nosial.socialbox.objects.chats.ChatRosterBatch;

public enum ServerLimit implements LimitInterface
{
    /**
     * The most writes of one syncPut, and record ids of one syncGet.
     */
    SYNC_MAX_BATCH(1, 256, 100),

    /**
     * The most live sync records of one account.
     */
    SYNC_MAX_RECORDS(1, 10_000_000, 100_000),

    /**
     * The most sealed bytes of one account's sync records.
     */
    SYNC_MAX_BYTES(1024L * 1024, 1024L * 1024 * 1024 * 1024, 1024L * 1024 * 1024),

    /**
     * The most account log entries one account may append per day.
     */
    MAX_LOG_ENTRIES_PER_DAY(8, 10_000, 64),

    /**
     * The most root secret generations one account may start per day.
     */
    MAX_GENERATIONS_PER_DAY(2, 1_000, 16),

    /**
     * How long a data plane transfer ticket stays valid, in milliseconds.
     */
    TRANSFER_TICKET_LIFETIME(60_000, 86_400_000, 3_600_000),

    /**
     * The most sealed file bytes of one account, unfinished uploads included.
     */
    FILES_MAX_BYTES(1024L * 1024, 1024L * 1024 * 1024 * 1024 * 1024, 32L * 1024 * 1024 * 1024),

    /**
     * The most files of one account, unfinished uploads included.
     */
    FILES_MAX_FILES(1, 100_000_000, 1_000_000),

    /**
     * The most unfinished uploads of one account at a time.
     */
    FILES_MAX_PENDING_UPLOADS(1, 1_024, 16),

    /**
     * The most bytes that the uploaders of one other domain (or one anonymous session) keep in one container, finished
     * or not. No single party can take all of a space's room for files.
     */
    FILES_MAX_CONTAINER_SHARE(1024L * 1024, 1024L * 1024 * 1024 * 1024, 2L * 1024 * 1024 * 1024),

    /**
     * How long an unfinished upload is kept, in milliseconds.
     */
    FILES_UPLOAD_LIFETIME(3_600_000L, 30L * 24 * 3_600_000, 7L * 24 * 3_600_000),

    /**
     * The most peers one file may be granted to.
     */
    FILES_MAX_GRANTS(1, 100_000, 1_000),

    /**
     * The most sealed mailbox bytes of one account.
     */
    INBOX_MAX_BYTES(1024L * 1024, 1024L * 1024 * 1024 * 1024, 4L * 1024 * 1024 * 1024),

    /**
     * The most mailbox items of one account.
     */
    INBOX_MAX_ITEMS(1, 100_000_000, 1_000_000),

    /**
     * How long a server keeps retrying an outgoing delivery, in milliseconds.
     */
    INBOX_DELIVERY_LIFETIME(3_600_000L, 30L * 24 * 3_600_000, 5L * 24 * 3_600_000),


    /**
     * How long a host retries delivering a notification, in milliseconds.
     */
    NOTIFICATIONS_LIFETIME(3_600_000L, 365L * 24 * 3_600_000, 30L * 24 * 3_600_000),

    /**
     * The shortest time between two notifications of one thread to one account, in milliseconds.
     */
    NOTIFICATIONS_WINDOW(10_000L, 24L * 3_600_000, 600_000L),

    /**
     * How long a host waits after an event before sending its notification, gathering what follows, in milliseconds.
     */
    NOTIFICATIONS_DELAY(1_000L, 3_600_000L, 60_000L),

    /**
     * How long an alert is held for the account's devices, and how long a sender retries to deliver one, in
     * milliseconds. Devices show none older than a day.
     */
    ALERTS_LIFETIME(60_000L, 86_400_000L, 86_400_000L),

    /**
     * The shortest time between two alerts of one chat to one account, in milliseconds.
     */
    ALERTS_WINDOW(1_000L, 3_600_000L, 10_000L),

    /**
     * The most alerts held for one account.
     */
    ALERTS_MAX(10, 10_000, 200),

    /**
     * How long a request to join a public space stays open if nobody answers it, in milliseconds.
     */
    JOIN_REQUEST_LIFETIME(86_400_000L, 365L * 86_400_000, 30L * 86_400_000),

    /**
     * Open requests to join one public board or group chat; a full queue drops its oldest.
     */
    SPACE_MAX_REQUESTS(1, 100_000, 1_000),

    /**
     * How long a proxy ticket stays valid, in milliseconds (proxy).
     */
    PROXY_TICKET_LIFETIME(60_000L, 86_400_000L, 3_600_000L),

    /**
     * The most thread ids of one notificationsMute or notificationsListMuted call.
     */
    NOTIFICATIONS_MAX_BATCH(1, 1_000, 100),

    /**
     * The most notification threads one account (of any domain) is unsubscribed from here; muting past it forgets the
     * oldest mutes, so accounts of other domains cannot grow the table without bound.
     */
    NOTIFICATIONS_MAX_MUTES(100, 1_000_000, 10_000),

    /**
     * How long an unsubscription from a notification thread is kept, in milliseconds.
     */
    NOTIFICATIONS_MUTE_RETENTION(24L * 3_600_000, 3_650L * 24 * 3_600_000, 365L * 24 * 3_600_000),

    /**
     * The most sealed bytes of one private board, counting its records and the files of its container.
     */
    BOARDS_MAX_PRIVATE_BYTES(1024L * 1024, 1024L * 1024 * 1024 * 1024, 16L * 1024 * 1024 * 1024),

    /**
     * The most of a private space's room one writer session fills in a day, in percent. Records name no member, so
     * this, and evicting the busiest writer first, keeps one member from pushing everyone else's history out.
     */
    SPACES_MAX_WRITER_SHARE(1, 100, 25),

    /**
     * The most sealed bytes of files a public or personal board holds for uploaders of other domains (local accounts
     * pay for their own uploads).
     */
    BOARDS_MAX_BYTES(1024L * 1024, 1024L * 1024 * 1024 * 1024 * 1024, 64L * 1024 * 1024 * 1024),

    /**
     * The most boards one boardsListChanges call follows.
     */
    BOARDS_MAX_CHANGES(1, 1_000, 64),

    /**
     * The most community boards one account may own on its server.
     */
    BOARDS_MAX_OWNED(1, 100_000, 100),

    /**
     * The most bytes of messages one group chat keeps. Past it the oldest messages are pruned. Files have their own
     * limit, so uploads never push messages out.
     */
    CHATS_MAX_HISTORY_BYTES(1024L * 1024, 1024L * 1024 * 1024 * 1024 * 1024, 64L * 1024 * 1024 * 1024),

    /**
     * The most bytes of files that uploaders of other domains keep in one public group chat.
     */
    CHATS_MAX_FILE_BYTES(1024L * 1024, 1024L * 1024 * 1024 * 1024 * 1024, 16L * 1024 * 1024 * 1024),

    /**
     * The most update streams one connection follows by push.
     */
    UPDATES_MAX_SUBSCRIPTIONS(1, 100_000, 5_000),

    /**
     * The most bytes of direct chat events an account's relay holds for its devices; past it the oldest are dropped.
     */
    CHATS_RELAY_MAX_BYTES(1024L * 1024, 1024L * 1024 * 1024 * 1024, 8L * 1024 * 1024 * 1024),

    /**
     * How long the relay keeps a direct chat event at most, whether or not every device stored it, in milliseconds.
     */
    CHATS_RELAY_RETENTION(86400000L, 365L * 86400000, 30L * 86400000),

    /**
     * How long a public group's joins and leaves are gathered before the origin signs them as one roster batch, in
     * milliseconds. Each window costs one signature, one change position and one push to the followers, however many
     * join.
     */
    CHATS_ROSTER_WINDOW(50L, ChatRosterBatch.MAX_WINDOW, 1_000L),

    /**
     * The most roster batches a public group keeps among its messages (the oldest go first). They count no bytes of its
     * history, so this alone bounds what a group with heavy churn holds.
     */
    CHATS_ROSTER_MAX_BATCHES(10L, 100_000L, 1_000L),

    /**
     * How many typing signals one chat's followers are sent per second at most; past it the others are dropped
     * (typing is best effort). Bounds what typing costs in a chat with many followers, however many type at once.
     */
    CHATS_TYPING_FANOUT(1L, 1_000L, 20L),

    /**
     * How long a server remembers the direct chat events it took, so a retry whose first answer was lost is
     * acknowledged instead of stored twice, in milliseconds. Devices also drop events they already hold.
     */
    CHATS_DEDUP_WINDOW(3_600_000L, 30L * 86400000, 86400000L),

    /**
     * How long a session may stay away before the relay stops keeping events for it, in milliseconds; it then
     * catches up from the account's other devices.
     */
    DEVICE_IDLE(3_600_000L, 90L * 86400000, 7L * 86400000),

    /**
     * The most public group chats one account may own on its server.
     */
    CHATS_MAX_OWNED(1, 100_000, 100),

    /**
     * Direct chats one account may have registered (closed ones do not count).
     */
    CHATS_MAX_DIRECT(1, 100_000_000, 1_000_000),

    /**
     * Chats one trusted bot may open for one account speaking for aliases, so a bot cannot take up all of the account's
     * direct chats.
     */
    CHATS_MAX_BOT_ALIASES(1, 1_000_000, 64),

    /**
     * The shortest Auto Cleanup an origin accepts, in milliseconds. Content of boards and group chats inactive for
     * longer than their {@code cleanup} setting is removed, and owners may not choose less than this. It is also the
     * shortest mail retention an account may choose.
     */
    CLEANUP_MIN(1_000L, 30L * 86400000, 86400000L),

    /**
     * The longest an account's mail retention may be, in milliseconds, once its devices archived it (0 in the
     * account's settings keeps mail until deleted, within quota).
     */
    INBOX_MAX_RETENTION(86400000L, 3650L * 86400000, 3650L * 86400000),

    /**
     * The most entries of one account's block list, and of its grant revocation list.
     */
    RELATIONSHIPS_MAX_ENTRIES(16, 1_000_000, 100_000),

    /**
     * How long the name of an erased account stays unregistrable, in milliseconds, so nobody passes for it to the
     * people who knew it.
     */
    ERASE_NAME_HOLD(0L, 3650L * 86400000, 90L * 86400000),

    /**
     * How long what a moved account left here is kept, in milliseconds. Always longer than the override window, within
     * which the move can still be undone.
     */
    MOVED_RETENTION(15L * 86400000, 3650L * 86400000, 30L * 86400000),

    /**
     * How many invitations an account that is no administrator may have open
     */
    INVITATIONS_MAX_OPEN(1, 100_000, 10),

    /**
     * How many uses each of its invitations may have, 0 for any number
     */
    INVITATIONS_MAX_USES(0, 1_000_000, 10),

    /**
     * How long an invitation's code works when its creator does not say, in milliseconds
     */
    INVITATIONS_LIFETIME(3_600_000L, 3650L * 86400000, 7L * 86400000),

    /**
     * How old an account must be to create invitations, in milliseconds, so nobody grows a chain of new accounts that
     * invite each other
     */
    INVITATIONS_MIN_AGE(0, 365L * 86400000, 3L * 86400000),

    /**
     * How many accounts one account may bring in per 30 days, 0 for any number
     */
    INVITATIONS_MAX_ADMITTED(0, 1_000_000, 20),

    /**
     * The shortest time between two announcements of the server, in milliseconds
     */
    ANNOUNCEMENTS_INTERVAL(10_000L, 30L * 86400000, 6L * 3_600_000);

    private final long minimum;
    private final long maximum;
    private final long defaultValue;

    ServerLimit(long minimum, long maximum, long defaultValue)
    {
        this.minimum = minimum;
        this.maximum = maximum;
        this.defaultValue = defaultValue;
    }

    @Override
    public long getMinimum()
    {
        return this.minimum;
    }

    @Override
    public long getMaximum()
    {
        return this.maximum;
    }

    @Override
    public long getDefault()
    {
        return this.defaultValue;
    }
}
