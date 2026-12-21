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
     * Update streams one {@code updatesPoll} or {@code updatesSubscribe} call may name; clients split
     * larger sets into calls of at most this many.
     */
    UPDATES_MAX_STREAMS(1, 1_000, 128),

    /**
     * How long a typing signal holds: receivers drop a typist this long after its last signal, and
     * clients send the signal again every two thirds of it while their user types.
     */
    CHATS_TYPING_TTL(2_000, 30_000, 6_000),

    /**
     * How long an idle session lives.
     */
    SESSION_LIFETIME(3_600_000L, 365L * 24 * 3_600_000, 14L * 24 * 3_600_000),

    /**
     * The largest display picture the server takes, in bytes of the image; at most a quarter of {@link #MAX_FRAME_SIZE}.
     */
    MAX_PICTURE_SIZE(64L * 1024, 1024L * 1024, 256L * 1024),

    /**
     * The largest width and height of a display picture, in pixels.
     */
    MAX_PICTURE_DIMENSION(256, 2048, 1024),

    /**
     * The most frames an animated display picture may have; a still picture is one frame.
     */
    MAX_PICTURE_FRAMES(2, 1_000, 120),

    /**
     * The longest one loop of an animated display picture may play, in milliseconds
     */
    MAX_PICTURE_DURATION(1_000, 60_000, 10_000),

    /**
     * The most pixels a display picture may decode to, over all its frames: frames times width times height. Never less
     * than a still at the largest {@link #MAX_PICTURE_DIMENSION}.
     */
    MAX_PICTURE_PIXELS(2048L * 2048, 256L * 1024 * 1024, 16L * 1024 * 1024),

    /**
     * How long a call rings and a signal mailbox keeps a signal, in milliseconds
     */
    P2P_RING_TTL(10_000, 120_000, 45_000),

    /**
     * How often a device in a group call sends a heartbeat, in milliseconds. Twice it ends a silent device's place
     *
     */
    P2P_HEARTBEAT(5_000, 60_000, 15_000),

    /**
     * The most devices in one group call.
     */
    P2P_MAX_PARTICIPANTS(2, 10_000, 200),

    /**
     * The largest call envelope, sealed or signed, in bytes.
     */
    P2P_MAX_SIGNAL(4_096, 262_144, 65_536),

    /**
     * Whether a third party runs the STUN or TURN servers the server hands its accounts, so it sees the addresses and
     * traffic of calls that use them, but never their content.
     */
    P2P_THIRD_PARTY_RELAY(0, 1, 0, true),

    /**
     * Whether the server registers new accounts.
     */
    REGISTRATION(0, 1, 0, true),

    /**
     * Whether the server takes in accounts moving from another domain, whatever {@link #REGISTRATION} says.
     */
    IMPORTS(0, 1, 1, true),

    /**
     * Whether accounts of other domains may create community boards on the server ({@code boards}), so a
     * server with registration off can still host boards for everyone else.
     */
    BOARDS_REMOTE_CREATE(0, 1, 0, true),

    /**
     * Whether accounts of other domains may create public group chats on the server ({@code chats}). Private
     * spaces are created from anonymous sessions, so no server can tell whose they are.
     */
    CHATS_REMOTE_CREATE(0, 1, 0, true),

    /**
     * How old a session must be before it may erase its account, in milliseconds, so a session just added (perhaps
     * with a stolen identity file) cannot.
     */
    ERASE_SESSION_AGE(86_400_000L, 30L * 86_400_000, 7L * 86_400_000),

    /**
     * How long after it is asked an erasure happens, in milliseconds; any session of the account may cancel it until
     * then.
     */
    ERASE_GRACE(3L * 86_400_000, 30L * 86_400_000, 14L * 86_400_000),

    /**
     * Whether the server registers accounts that answer with an invitation code while registration is off
     */
    REGISTRATION_INVITATION(0, 1, 0, true),

    /**
     * Whether private boards and private group chats may be created on the server or moved to it
     */
    PRIVATE_SPACES(0, 1, 1, true),

    /**
     * Whether every account may create invitation codes while registration is off. The operator always
     * may, and administrators may when the configuration says so.
     */
    MEMBER_INVITATIONS(0, 1, 0, true);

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
