package net.nosial.socialbox.enums;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.interfaces.LimitInterface;

import java.util.Map;
import java.util.TreeMap;

public enum ServerProperty implements LimitInterface
{
    /**
     * The largest frame the server accepts or sends.
     */
    MAX_FRAME_SIZE(64L * 1024, 64L * 1024 * 1024, 8L * 1024 * 1024),

    /**
     * The largest file (plaintext bytes) the server stores, whatever it belongs to.
     */
    MAX_FILE_SIZE(1024L * 1024, 4L * 1024 * 1024 * 1024 * 1024, 16L * 1024 * 1024 * 1024),

    /**
     * The most data plane requests one account may have running at once, over all its sessions. Clients keep at most
     * this many chunk requests in flight to the server, however many transfers they run.
     */
    MAX_TRANSFERS(1, 1_024, 16),

    /**
     * The largest sealed piece of content (a mail body, a chat message, a board or private-space record, a sync value).
     */
    MAX_CONTENT_SIZE(1024 + Cryptography.SEAL_OVERHEAD, 16L * 1024 * 1024 + Cryptography.SEAL_OVERHEAD, 2L * 1024 * 1024 + Cryptography.SEAL_OVERHEAD),

    /**
     * Recipients of one mail.
     */
    MAX_RECIPIENTS(1, 10_000, 500),

    /**
     * Members of one private space.
     */
    MAX_PRIVATE_MEMBERS(2, 50_000, 5_000),

    /**
     * Items one page of a listing holds.
     */
    MAX_PAGE(10, 5_000, 500),

    /**
     * Update streams one {@code updatesPoll} or {@code updatesSubscribe} call may name (section 15); clients split
     * larger sets into calls of at most this many.
     */
    UPDATES_MAX_STREAMS(1, 1_000, 128),

    /**
     * How long a typing signal holds (chats section 4.1): receivers drop a typist this long after its last signal, and
     * clients send the signal again every two thirds of it while their user types.
     */
    CHATS_TYPING_TTL(2_000, 30_000, 6_000),

    /**
     * How long an idle session lives.
     */
    SESSION_LIFETIME(3_600_000L, 365L * 24 * 3_600_000, 14L * 24 * 3_600_000),

    /**
     * The largest display picture (plaintext bytes) the server publishes (section 12.1); always within one file chunk.
     */
    MAX_PICTURE_SIZE(64L * 1024, 1024L * 1024, 256L * 1024),

    /**
     * The largest width and height of a display picture, in pixels (section 12.1).
     */
    MAX_PICTURE_DIMENSION(256, 2048, 1024),

    /**
     * The most frames an animated display picture may have (section 12.1); a still picture is one frame.
     */
    MAX_PICTURE_FRAMES(2, 1_000, 120),

    /**
     * The longest one loop of an animated display picture may play, in milliseconds (section 12.1).
     */
    MAX_PICTURE_DURATION(1_000, 60_000, 10_000),

    /**
     * The most pixels a display picture may decode to, over all its frames: frames times width times height
     * (section 12.1). Never less than a still at the largest {@link #MAX_PICTURE_DIMENSION}.
     */
    MAX_PICTURE_PIXELS(2048L * 2048, 256L * 1024 * 1024, 16L * 1024 * 1024),

    /**
     * Whether the server registers new accounts.
     */
    REGISTRATION(0, 1, 0, true),

    /**
     * Whether accounts of other domains may create community boards on the server ({@code boards} section 4), so a
     * server with registration off can still host boards for everyone else.
     */
    BOARDS_REMOTE_CREATE(0, 1, 0, true),

    /**
     * Whether accounts of other domains may create public group chats on the server ({@code chats} section 4). Private
     * spaces are created from anonymous sessions, so no server can tell whose they are.
     */
    CHATS_REMOTE_CREATE(0, 1, 0, true);

    private final long minimum;
    private final long maximum;
    private final long defaultValue;
    private final boolean bool;

    /**
     * Creates a numeric server property with the specified minimum, maximum, and default value.
     *
     * @param minimum The minimum permitted value.
     * @param maximum The maximum permitted value.
     * @param defaultValue The default value.
     */
    ServerProperty(long minimum, long maximum, long defaultValue)
    {
        this(minimum, maximum, defaultValue, false);
    }

    /**
     * Creates a server property with the specified minimum, maximum, default value, and boolean flag.
     *
     * @param minimum the minimum permitted value
     * @param maximum the maximum permitted value
     * @param defaultValue the default value
     * @param bool whether this property represents a boolean value
     */
    ServerProperty(long minimum, long maximum, long defaultValue, boolean bool)
    {
        this.minimum = minimum;
        this.maximum = maximum;
        this.defaultValue = defaultValue;
        this.bool = bool;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long getMinimum()
    {
        return this.minimum;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long getMaximum()
    {
        return this.maximum;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long getDefault()
    {
        return this.defaultValue;
    }

    /**
     * Returns whether the property is a boolean.
     *
     * @return True for a boolean.
     */
    public boolean isBoolean()
    {
        return this.bool;
    }

    /**
     * Returns the advertised form of a value: a boolean for boolean properties, else the number.
     *
     * @param value The value.
     * @return The advertised value.
     */
    public Object toAdvertised(long value)
    {
        return this.bool ? (Object) (value != 0) : (Object) value;
    }

    /**
     * Returns every property's default, as advertised.
     *
     * @return The defaults by name.
     */
    public static Map<String, Object> defaults()
    {
        Map<String, Object> defaults = new TreeMap<>();
        for(ServerProperty property : values())
        {
            defaults.put(property.getName(), property.toAdvertised(property.defaultValue));
        }

        return defaults;
    }
}
