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

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.classes.UpdateStreams;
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
     * Records how far a device has taken a stream. Positions only move forward. The acknowledgement expires
     * when the device has been idle long enough to stop holding data for it.
     *
     * @param deviceUuid The device, which renewed sessions keep.
     * @param accountUuid The device's account.
     * @param stream The stream.
     * @param position The position.
     */
    public static void ack(UUID deviceUuid, UUID accountUuid, String stream, long position)
    {
        long now = System.currentTimeMillis();
        String key = deviceUuid + "/" + stream;
        synchronized(LOCKS[Math.floorMod(deviceUuid.hashCode(), LOCKS.length)])
        {
            Ack previous = ACKS.get(accountUuid.toString(), key);
            if(previous != null && previous.position() >= position && now - previous.updated() < 60_000)
            {
                return;
            }

            ACKS.put(accountUuid.toString(), key, new Ack(Math.max(position, previous == null ? 0 : previous.position()), now),
                    now + 2 * ProtocolConstant.DEVICE_IDLE.getValue());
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
     * @param deviceUuid The device, which renewed sessions keep.
     * @param accountUuid The account.
     * @param stream The stream.
     * @param position The position.
     * @return True if {@link #ack} would store it.
     */
    public static boolean moves(UUID deviceUuid, UUID accountUuid, String stream, long position)
    {
        Ack previous = ACKS.get(accountUuid.toString(), deviceUuid + "/" + stream);
        return previous == null || previous.position() < position || System.currentTimeMillis() - previous.updated() >= 60_000;
    }

    /**
     * Returns the position every active device of an account has taken in a stream, which is the smallest
     * acknowledgement of the account's active devices (0 for one that acknowledged nothing).
     *
     * @param accountUuid The account.
     * @param stream The stream.
     * @return The position, or null if the account has no active device.
     */
    public static Long stored(String accountUuid, String stream)
    {
        long idle = ProtocolConstant.DEVICE_IDLE.getValue();
        List<String> devices = DatabaseConnection.query("SELECT DISTINCT device_uuid FROM sessions WHERE account_uuid=? AND last_request>?",
                resultSet -> resultSet.getString("device_uuid"), accountUuid, System.currentTimeMillis() - idle);
        if(devices.isEmpty())
        {
            return null;
        }

        long acked = Long.MAX_VALUE;
        for(String device : devices)
        {
            Ack ack = ACKS.get(accountUuid, device + "/" + stream);
            acked = Math.min(acked, ack == null ? 0 : ack.position());
        }

        return acked;
    }
}
