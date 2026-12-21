package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.classes.stores.StoreMap;
import net.nosial.socialbox.server.classes.stores.TransientStore;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class DeviceAcks
{
    public static final String INBOX = UpdateStreams.INBOX;
    public static final String CHAT = "chat";
    public static final String SYNC = UpdateStreams.SYNC;
    private static final StoreMap<Ack> ACKS = TransientStore.map("device_acks", Ack.class);

    /**
     * Striped by session, so one session's concurrent acknowledgements never store the lower position last.
     */
    private static final Object[] LOCKS = new Object[64];

    static
    {
        Arrays.setAll(LOCKS, index -> new Object());
    }

    /**
     * A device's acknowledged position in one stream.
     *
     * @param position The position.
     * @param updated When it was acknowledged.
     */
    public record Ack(long position, long updated)
    {
    }

    /**
     * Records how far a device (session) has taken a stream. Positions only move forward. The acknowledgement expires
     * when the device has been idle long enough to stop holding data for it.
     *
     * @param sessionUuid The session.
     * @param accountUuid The session's account.
     * @param stream The stream.
     * @param position The position.
     */
    public static void ack(UUID sessionUuid, UUID accountUuid, String stream, long position)
    {
        long now = System.currentTimeMillis();
        String key = sessionUuid + "/" + stream;
        synchronized(LOCKS[Math.floorMod(sessionUuid.hashCode(), LOCKS.length)])
        {
            Ack previous = ACKS.get(accountUuid.toString(), key);
            if(previous != null && previous.position() >= position && now - previous.updated() < 60_000)
            {
                return;
            }

            ACKS.put(accountUuid.toString(), key, new Ack(Math.max(position, previous == null ? 0 : previous.position()), now),
                    now + 2 * Configuration.getLimitsConfiguration().get(ServerLimit.DEVICE_IDLE));
        }
    }

    /**
     * Forgets the devices of an account that is being erased.
     *
     * @param accountUuid The account.
     */
    public static void erase(UUID accountUuid)
    {
        ACKS.drop(accountUuid.toString());
    }

    /**
     * Returns whether acknowledging a position would change what is stored (a higher position, or one not refreshed
     * for a minute), so callers skip the work an acknowledgement needs when it would be coalesced anyway.
     *
     * @param sessionUuid The device's session.
     * @param accountUuid The account.
     * @param stream The stream.
     * @param position The position.
     * @return True if {@link #ack} would store it.
     */
    public static boolean moves(UUID sessionUuid, UUID accountUuid, String stream, long position)
    {
        Ack previous = ACKS.get(accountUuid.toString(), sessionUuid + "/" + stream);
        return previous == null || previous.position() < position || System.currentTimeMillis() - previous.updated() >= 60_000;
    }

    /**
     * Returns the position every active device of an account has taken in a stream, which is the smallest
     * acknowledgement of the account's active sessions (0 for one that acknowledged nothing).
     *
     * @param accountUuid The account.
     * @param stream The stream.
     * @return The position, or null if the account has no active device.
     */
    public static Long stored(String accountUuid, String stream)
    {
        long idle = Configuration.getLimitsConfiguration().get(ServerLimit.DEVICE_IDLE);
        List<String> sessions = DatabaseConnection.query("SELECT uuid FROM sessions WHERE account_uuid=? AND last_request>?",
                resultSet -> resultSet.getString("uuid"), accountUuid, System.currentTimeMillis() - idle);
        if(sessions.isEmpty())
        {
            return null;
        }

        long acked = Long.MAX_VALUE;
        for(String session : sessions)
        {
            Ack ack = ACKS.get(accountUuid, session + "/" + stream);
            acked = Math.min(acked, ack == null ? 0 : ack.position());
        }

        return acked;
    }
}
