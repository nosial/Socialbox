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

package net.nosial.socialbox.server.enums;

import net.nosial.socialbox.interfaces.LimitInterface;
import net.nosial.socialbox.objects.chats.ChatRosterBatch;

public enum ServerLimit implements LimitInterface
{
    /**
     * The most live sync records of one account.
     */
    SYNC_MAX_RECORDS("sync.max_records", SettingType.NUMBER, 1, 10_000_000, 100_000),

    /**
     * The most sealed bytes of one account's sync records.
     */
    SYNC_MAX_BYTES("sync.max_bytes", SettingType.SIZE, 1024L * 1024, 1024L * 1024 * 1024 * 1024, 1024L * 1024 * 1024),

    /**
     * The most account log entries one account may append per day.
     */
    MAX_LOG_ENTRIES_PER_DAY("accounts.max_log_entries_per_day", SettingType.NUMBER, 8, 10_000, 64),

    /**
     * The most root secret generations one account may start per day.
     */
    MAX_GENERATIONS_PER_DAY("accounts.max_generations_per_day", SettingType.NUMBER, 2, 1_000, 16),

    /**
     * How long a mailbox that links a new device to an account is kept, in milliseconds.
     */
    PROVISIONING_TTL("accounts.provisioning_ttl", SettingType.TIME, 60_000L, 3_600_000L, 600_000L),

    /**
     * The most sealed file bytes of one account, unfinished uploads included.
     */
    FILES_MAX_BYTES("files.max_bytes", SettingType.SIZE, 1024L * 1024, 1024L * 1024 * 1024 * 1024 * 1024, 32L * 1024 * 1024 * 1024),

    /**
     * The most files of one account, unfinished uploads included.
     */
    FILES_MAX_FILES("files.max_files", SettingType.NUMBER, 1, 100_000_000, 1_000_000),

    /**
     * The most unfinished uploads of one account at a time.
     */
    FILES_MAX_PENDING_UPLOADS("files.max_pending_uploads", SettingType.NUMBER, 1, 1_024, 16),

    /**
     * The most bytes that the uploaders of one other domain (or one anonymous session) keep in one container, finished
     * or not. No single party can take all of a space's room for files.
     */
    FILES_MAX_CONTAINER_SHARE("files.max_container_share", SettingType.SIZE, 1024L * 1024, 1024L * 1024 * 1024 * 1024, 2L * 1024 * 1024 * 1024),

    /**
     * How long an unfinished upload is kept, in milliseconds.
     */
    FILES_UPLOAD_LIFETIME("files.upload_lifetime", SettingType.TIME, 3_600_000L, 30L * 24 * 3_600_000, 7L * 24 * 3_600_000),

    /**
     * The most peers one file may be granted to.
     */
    FILES_MAX_GRANTS("files.max_grants", SettingType.NUMBER, 1, 100_000, 1_000),

    /**
     * The most sealed mailbox bytes of one account.
     */
    INBOX_MAX_BYTES("inbox.max_bytes", SettingType.SIZE, 1024L * 1024, 1024L * 1024 * 1024 * 1024, 4L * 1024 * 1024 * 1024),

    /**
     * The most mailbox items of one account.
     */
    INBOX_MAX_ITEMS("inbox.max_items", SettingType.NUMBER, 1, 100_000_000, 1_000_000),

    /**
     * How long a host retries delivering a notification, in milliseconds.
     */
    NOTIFICATIONS_LIFETIME("notifications.lifetime", SettingType.TIME, 3_600_000L, 365L * 24 * 3_600_000, 30L * 24 * 3_600_000),

    /**
     * The shortest time between two notifications of one thread to one account, in milliseconds.
     */
    NOTIFICATIONS_WINDOW("notifications.window", SettingType.TIME, 10_000L, 24L * 3_600_000, 600_000L),

    /**
     * How long a host waits after an event before sending its notification, gathering what follows, in milliseconds.
     */
    NOTIFICATIONS_DELAY("notifications.delay", SettingType.TIME, 1_000L, 3_600_000L, 60_000L),

    /**
     * The shortest time between two alerts of one chat to one account, in milliseconds.
     */
    ALERTS_WINDOW("notifications.alerts_window", SettingType.TIME, 1_000L, 3_600_000L, 10_000L),

    /**
     * The most alerts held for one account.
     */
    ALERTS_MAX("notifications.alerts_max", SettingType.NUMBER, 10, 10_000, 200),

    /**
     * How long a request to join a public space stays open if nobody answers it, in milliseconds.
     */
    JOIN_REQUEST_LIFETIME("spaces.join_request_lifetime", SettingType.TIME, 86_400_000L, 365L * 86_400_000, 30L * 86_400_000),

    /**
     * Open requests to join one public board or group chat; a full queue drops its oldest.
     */
    SPACE_MAX_REQUESTS("spaces.max_requests", SettingType.NUMBER, 1, 100_000, 1_000),

    /**
     * The most notification threads one account (of any domain) is unsubscribed from here; muting past it forgets the
     * oldest mutes, so accounts of other domains cannot grow the table without bound.
     */
    NOTIFICATIONS_MAX_MUTES("notifications.max_mutes", SettingType.NUMBER, 100, 1_000_000, 10_000),

    /**
     * How long an unsubscription from a notification thread is kept, in milliseconds.
     */
    NOTIFICATIONS_MUTE_RETENTION("notifications.mute_retention", SettingType.TIME, 24L * 3_600_000, 3_650L * 24 * 3_600_000, 365L * 24 * 3_600_000),

    /**
     * The most sealed bytes of one private board, counting its records and the files of its container.
     */
    BOARDS_MAX_PRIVATE_BYTES("boards.max_private_bytes", SettingType.SIZE, 1024L * 1024, 1024L * 1024 * 1024 * 1024, 16L * 1024 * 1024 * 1024),

    /**
     * The most of a private space's room one writer session fills in a day, in percent. Records name no member, so
     * this, and evicting the busiest writer first, keeps one member from pushing everyone else's history out.
     */
    SPACES_MAX_WRITER_SHARE("spaces.max_writer_share", SettingType.NUMBER, 1, 100, 25),

    /**
     * The most sealed bytes of files a public or personal board holds for uploaders of other domains (local accounts
     * pay for their own uploads).
     */
    BOARDS_MAX_BYTES("boards.max_bytes", SettingType.SIZE, 1024L * 1024, 1024L * 1024 * 1024 * 1024 * 1024, 64L * 1024 * 1024 * 1024),

    /**
     * The most community boards one account may own on its server.
     */
    BOARDS_MAX_OWNED("boards.max_owned", SettingType.NUMBER, 1, 100_000, 100),

    /**
     * The most bytes of messages one group chat keeps. Past it the oldest messages are pruned. Files have their own
     * limit, so uploads never push messages out.
     */
    CHATS_MAX_HISTORY_BYTES("chats.max_history_bytes", SettingType.SIZE, 1024L * 1024, 1024L * 1024 * 1024 * 1024 * 1024, 64L * 1024 * 1024 * 1024),

    /**
     * The most bytes of files that uploaders of other domains keep in one public group chat.
     */
    CHATS_MAX_FILE_BYTES("chats.max_file_bytes", SettingType.SIZE, 1024L * 1024, 1024L * 1024 * 1024 * 1024 * 1024, 16L * 1024 * 1024 * 1024),

    /**
     * The most update streams one connection follows by push.
     */
    UPDATES_MAX_SUBSCRIPTIONS("updates.max_subscriptions", SettingType.NUMBER, 1, 100_000, 5_000),

    /**
     * The most bytes of direct chat events an account's relay holds for its devices; past it the oldest are dropped.
     */
    CHATS_RELAY_MAX_BYTES("chats.relay_max_bytes", SettingType.SIZE, 1024L * 1024, 1024L * 1024 * 1024 * 1024, 8L * 1024 * 1024 * 1024),

    /**
     * How long the relay keeps a direct chat event at most, whether or not every device stored it, in milliseconds. Never
     * shorter than {@link net.nosial.socialbox.enums.ProtocolConstant#DEVICE_IDLE}.
     */
    CHATS_RELAY_RETENTION("chats.relay_retention", SettingType.TIME, 7L * 86400000, 365L * 86400000, 30L * 86400000),

    /**
     * How long a public group's joins and leaves are gathered before the origin signs them as one roster batch, in
     * milliseconds. Each window costs one signature, one change position and one push to the followers, however many
     * join.
     */
    CHATS_ROSTER_WINDOW("chats.roster_window", SettingType.TIME, 50L, ChatRosterBatch.MAX_WINDOW, 1_000L),

    /**
     * The most roster batches a public group keeps among its messages (the oldest go first). They count no bytes of its
     * history, so this alone bounds what a group with heavy churn holds.
     */
    CHATS_ROSTER_MAX_BATCHES("chats.roster_max_batches", SettingType.NUMBER, 10L, 100_000L, 1_000L),

    /**
     * How many typing signals one chat's followers are sent per second at most; past it the others are dropped
     * (typing is best effort). Bounds what typing costs in a chat with many followers, however many type at once.
     */
    CHATS_TYPING_FANOUT("chats.typing_fanout", SettingType.NUMBER, 1L, 1_000L, 20L),

    /**
     * The most public group chats one account may own on its server.
     */
    CHATS_MAX_OWNED("chats.max_owned", SettingType.NUMBER, 1, 100_000, 100),

    /**
     * Direct chats one account may have registered (closed ones do not count).
     */
    CHATS_MAX_DIRECT("chats.max_direct", SettingType.NUMBER, 1, 100_000_000, 1_000_000),

    /**
     * Chats one trusted bot may open for one account speaking for aliases, so a bot cannot take up all of the account's
     * direct chats.
     */
    CHATS_MAX_BOT_ALIASES("chats.max_bot_aliases", SettingType.NUMBER, 1, 1_000_000, 64),

    /**
     * The most bytes of the pictures one bot shows with aliases; past it those put longest ago are dropped.
     */
    BOTS_MAX_PICTURE_BYTES("bots.max_picture_bytes", SettingType.SIZE, 1024L * 1024, 1024L * 1024 * 1024 * 1024, 64L * 1024 * 1024),

    /**
     * The shortest Auto Cleanup an origin accepts, in milliseconds. Content of boards and group chats inactive for
     * longer than their {@code cleanup} setting is removed, and owners may not choose less than this. It is also the
     * shortest mail retention an account may choose.
     */
    CLEANUP_MIN("spaces.cleanup_min", SettingType.TIME, 1_000L, 30L * 86400000, 86400000L),

    /**
     * The most entries of one account's block list, and of its grant revocation list.
     */
    RELATIONSHIPS_MAX_ENTRIES("accounts.max_relationships", SettingType.NUMBER, 16, 1_000_000, 100_000),

    /**
     * How long what a moved account left here is kept, in milliseconds. Always longer than the override window, within
     * which the move can still be undone.
     */
    MOVED_RETENTION("accounts.moved_retention", SettingType.TIME, 15L * 86400000, 3650L * 86400000, 30L * 86400000),

    /**
     * How many invitations an account that is no administrator may have open
     */
    INVITATIONS_MAX_OPEN("registration.invitations_max_open", SettingType.NUMBER, 1, 100_000, 10),

    /**
     * How many uses each of its invitations may have, 0 for any number
     */
    INVITATIONS_MAX_USES("registration.invitations_max_uses", SettingType.NUMBER, 0, 1_000_000, 10),

    /**
     * How long an invitation's code works when its creator does not say, in milliseconds
     */
    INVITATIONS_LIFETIME("registration.invitations_lifetime", SettingType.TIME, 3_600_000L, 3650L * 86400000, 7L * 86400000),

    /**
     * How old an account must be to create invitations, in milliseconds, so nobody grows a chain of new accounts that
     * invite each other
     */
    INVITATIONS_MIN_AGE("registration.invitations_min_age", SettingType.TIME, 0, 365L * 86400000, 3L * 86400000),

    /**
     * How many accounts one account may bring in per 30 days, 0 for any number
     */
    INVITATIONS_MAX_ADMITTED("registration.invitations_max_admitted", SettingType.NUMBER, 0, 1_000_000, 20),

    /**
     * The shortest time between two announcements of the server, in milliseconds
     */
    ANNOUNCEMENTS_INTERVAL("management.announcements_interval", SettingType.TIME, 10_000L, 30L * 86400000, 6L * 3_600_000);

    private final String key;
    private final SettingType type;
    private final long minimum;
    private final long maximum;
    private final long defaultValue;

    ServerLimit(String key, SettingType type, long minimum, long maximum, long defaultValue)
    {
        this.key = key;
        this.type = type;
        this.minimum = minimum;
        this.maximum = maximum;
        this.defaultValue = defaultValue;
    }

    /**
     * Returns the setting of the configuration this limit is read from.
     *
     * @return The setting, {@code section.key}.
     */
    public String getKey()
    {
        return this.key;
    }

    /**
     * Returns whether the limit is a number, a time or a size.
     *
     * @return The type.
     */
    public SettingType getType()
    {
        return this.type;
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
