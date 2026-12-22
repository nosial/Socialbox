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
     * Entries one space's governance log may hold, for the same reason.
     */
    SPACE_LOG_MAX_ENTRIES(1_000_000),

    /**
     * Refills a client works for at one server in 12 hours. Servers offer no more, and a client refuses past it, so a
     * server cannot spend a client's power on proofs of work.
     */
    MAX_REFILLS(4),

    /**
     * How old signed server information may be (ms, 7 days). Servers sign it afresh every hour, so an older copy is a
     * replay that could hold back changed properties or capabilities.
     */
    SERVER_INFO_MAX_AGE(7L * 24 * 3600 * 1000);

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
