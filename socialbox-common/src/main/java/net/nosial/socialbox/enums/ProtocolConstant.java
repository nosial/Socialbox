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

package net.nosial.socialbox.enums;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.interfaces.LimitInterface;

public enum ProtocolConstant implements LimitInterface
{
    /**
     * RPC messages one envelope may carry.
     */
    MAX_MESSAGES(128),

    /**
     * Clock skew tolerated between parties.
     */
    MAX_CLOCK_SKEW(60_000),

    /**
     * The longest a standing statement is valid.
     */
    MAX_STANDING_LIFETIME(600_000),

    /**
     * How long the recovery key may still replace an entry the account key signed, counted from when a server stored it.
     */
    OVERRIDE_WINDOW(14L * 24 * 60 * 60 * 1000),

    /**
     * How long a handshake may take.
     */
    HANDSHAKE_TIMEOUT(30_000),

    /**
     * How old a session's transport keys are when its client renews them, in milliseconds.
     */
    SESSION_RENEWAL(86_400_000),

    /**
     * How old transport keys may be before the server deletes them, in milliseconds. The session can still be renewed.
     */
    TRANSPORT_KEY_LIFETIME(7L * 86_400_000),

    /**
     * How long the visit of a session lets a server of another domain ask about its key, in milliseconds.
     */
    VISIT_LIFETIME(7L * 86_400_000),

    /**
     * The replay window of a session's sequence numbers.
     */
    REPLAY_WINDOW(1024),

    /**
     * The size of every non-final file chunk (a power of two).
     */
    FILES_CHUNK_SIZE(4L * 1024 * 1024),

    /**
     * The smallest width and height of a display picture, in pixels.
     */
    PICTURE_MIN_DIMENSION(64),

    /**
     * Aliases one message, post or chat message carries.
     */
    MAX_ALIASES(50),

    /**
     * Deliveries one {@code inboxDeliver} call carries.
     */
    INBOX_MAX_DELIVERIES(32),

    /**
     * The sealed size of an inbox summary.
     */
    INBOX_MAX_SUMMARY_SIZE(16L * 1024 + Cryptography.SEAL_OVERHEAD),

    /**
     * Characters of the note a contact request carries.
     */
    CONTACT_REQUEST_MAX_NOTE(500),

    /**
     * Characters of a space's title (a board's or a group chat's settings).
     */
    SPACE_MAX_TITLE(300),

    /**
     * Characters of a space's description.
     */
    SPACE_MAX_DESCRIPTION(10_000),

    /**
     * The Auto Cleanup a new space starts with when its creator names none. (14 days)
     */
    SPACE_DEFAULT_CLEANUP(14L * 86_400_000),

    /**
     * Characters of a board post's title.
     */
    BOARDS_MAX_TITLE(500),

    /**
     * Characters of a board post's or comment's text.
     */
    BOARDS_MAX_TEXT(200_000),

    /**
     * Shareables of one board post.
     */
    BOARDS_MAX_MEDIA(50),

    /**
     * Characters of a chat message's text.
     */
    CHATS_MAX_TEXT(65_536),

    /**
     * Shareable of one chat message.
     */
    CHATS_MAX_FILES(50),

    /**
     * Mentions of one chat message.
     */
    CHATS_MAX_MENTIONS(200),

    /**
     * Elements of one text field of markup.
     */
    MARKUP_MAX_ELEMENTS(2_000),

    /**
     * Entries one account log may hold. Verifiers refuse a longer log, so an account cannot make its readers verify
     * without end.
     */
    ACCOUNT_LOG_MAX_ENTRIES(4_096),

    /**
     * The last entries of an account log, which only the account key and the recovery key may sign, so no stolen session
     * can fill the log and keep its own revocation out.
     */
    ACCOUNT_LOG_RESERVED(1_024),

    /**
     * Entries one space's governance log may hold, for the same reason.
     */
    SPACE_LOG_MAX_ENTRIES(1_000_000),

    /**
     * Key slots of one {@code spacesPutKeys} call.
     */
    SPACE_KEYS_MAX_SLOTS(1_024),

    /**
     * How long the origin of a private space keeps the key slots of an epoch, in milliseconds.
     */
    SPACE_KEYS_RETENTION(90L * 86_400_000),

    /**
     * Refills a client works for at one server in 12 hours. Servers offer no more, and a client refuses past it, so a
     * server cannot spend a client's power on proofs of work.
     */
    MAX_REFILLS(4),

    /**
     * How old signed server information may be (ms, 7 days). Servers sign it afresh every hour, so an older copy is a
     * replay that could hold back changed properties or capabilities.
     */
    SERVER_INFO_MAX_AGE(7L * 24 * 3600 * 1000),

    /**
     * The largest frame, HTTP body or envelope anyone sends or accepts. It holds four pieces of content of 2 MiB.
     */
    MAX_FRAME_SIZE(8L * 1024 * 1024),

    /**
     * The largest sealed piece of content (a mail body, a chat message, a board or private-space record, a sync value).
     * Content travels between servers, so every server takes the same.
     */
    MAX_CONTENT_SIZE(2L * 1024 * 1024 + Cryptography.SEAL_OVERHEAD),

    /**
     * The largest call envelope, sealed or signed, in bytes.
     */
    P2P_MAX_SIGNAL(65_536),

    /**
     * Items one page of a listing holds at most. A page may always hold fewer.
     */
    MAX_PAGE(500),

    /**
     * Recipients of one mail.
     */
    MAX_RECIPIENTS(500),

    /**
     * Update streams one {@code updatesPoll} or {@code updatesSubscribe} call may name; clients split larger sets into
     * calls of at most this many.
     */
    UPDATES_MAX_STREAMS(128),

    /**
     * Writes of one syncPut, and record ids of one syncGet.
     */
    SYNC_MAX_BATCH(100),

    /**
     * Thread ids of one notificationsMute or notificationsListMuted call.
     */
    NOTIFICATIONS_MAX_BATCH(100),

    /**
     * Boards one boardsListChanges call follows.
     */
    BOARDS_MAX_CHANGES(64),

    /**
     * The largest display picture, in bytes of the image.
     */
    MAX_PICTURE_SIZE(256L * 1024),

    /**
     * The largest width and height of a display picture, in pixels.
     */
    MAX_PICTURE_DIMENSION(1_024),

    /**
     * The largest picture of an alias, in bytes of the image.
     */
    MAX_ALIAS_PICTURE_SIZE(32L * 1024),

    /**
     * The largest width and height of an alias picture, in pixels.
     */
    MAX_ALIAS_PICTURE_DIMENSION(256),

    /**
     * The most frames an animated display picture may have; a still picture is one frame.
     */
    MAX_PICTURE_FRAMES(120),

    /**
     * The longest one loop of an animated display picture may play, in milliseconds.
     */
    MAX_PICTURE_DURATION(10_000),

    /**
     * The most pixels a display picture may decode to over all its frames, which is frames times width times height.
     */
    MAX_PICTURE_PIXELS(16L * 1024 * 1024),

    /**
     * How long a typing signal holds, in milliseconds. Receivers drop a typist this long after its last signal, and
     * clients send the signal again every two thirds of it while their user types.
     */
    CHATS_TYPING_TTL(6_000),

    /**
     * How long a call rings and a signal mailbox keeps a signal, in milliseconds.
     */
    P2P_RING_TTL(45_000),

    /**
     * How often a device in a group call sends a heartbeat, in milliseconds. Twice it ends a silent device's place.
     */
    P2P_HEARTBEAT(15_000),

    /**
     * How far a signed object's time may be from the clock of the server that takes it, in milliseconds.
     */
    ACTION_TIME_WINDOW(300_000),

    /**
     * How long a server keeps retrying an outgoing delivery, in milliseconds. The receiving server remembers deliveries
     * for twice as long, so a retry is never stored twice.
     */
    INBOX_DELIVERY_LIFETIME(5L * 86_400_000),

    /**
     * How long an alert is held for the account's devices, and how long a sender retries to deliver one, in
     * milliseconds. Devices show none older.
     */
    ALERTS_LIFETIME(86_400_000),

    /**
     * How long a server remembers the direct chat events it took, in milliseconds, so a retry whose first answer was
     * lost is acknowledged instead of stored twice. Devices drop an event they already hold, however late it comes again.
     */
    CHATS_DEDUP_WINDOW(86_400_000),

    /**
     * Active sessions of one account. Every server takes as many, so an account can always move.
     */
    ACCOUNT_MAX_SESSIONS(64),

    /**
     * How long a session may stay away before servers stop keeping events for it, in milliseconds; it then catches up
     * from the account's other devices.
     */
    DEVICE_IDLE(7L * 86_400_000),

    /**
     * How old a session must be before it may erase its account, in milliseconds, so a session just added (perhaps
     * with a stolen identity file) cannot.
     */
    ERASE_SESSION_AGE(7L * 86_400_000),

    /**
     * How long after it is asked an erasure happens, in milliseconds; any session of the account may cancel it until
     * then.
     */
    ERASE_GRACE(14L * 86_400_000),

    /**
     * How long the name of an erased account stays unregistrable, in milliseconds, so nobody passes for it to the
     * people who knew it.
     */
    ERASE_NAME_HOLD(90L * 86_400_000),

    /**
     * The longest mail retention an account may choose, in milliseconds (0 keeps mail until deleted, within quota).
     */
    INBOX_MAX_RETENTION(3_650L * 86_400_000),

    /**
     * Members and open invitations of one private space. The origin cannot count them, so every member's client does.
     */
    MAX_PRIVATE_MEMBERS(5_000),

    /**
     * How long a data plane transfer ticket stays valid, in milliseconds.
     */
    TRANSFER_TICKET_LIFETIME(3_600_000),

    /**
     * How long a proxy ticket stays valid, in milliseconds.
     */
    PROXY_TICKET_LIFETIME(3_600_000);

    private final long value;

    ProtocolConstant(long value)
    {
        this.value = value;
    }

    /**
     * Returns the constant's value.
     *
     * @return The value.
     */
    public long getValue()
    {
        return this.value;
    }

    /**
     * Returns the constant's value as an int.
     *
     * @return The value.
     */
    public int getInt()
    {
        return (int) Math.min(Integer.MAX_VALUE, this.value);
    }

    @Override
    public long getMinimum()
    {
        return this.value;
    }

    @Override
    public long getMaximum()
    {
        return this.value;
    }

    @Override
    public long getDefault()
    {
        return this.value;
    }
}
