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
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.classes.stores.StoreMap;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.enums.ServerLimit;

import java.util.UUID;

public final class Provisioning
{
    private static final StoreMap<byte[]> MAILBOXES = TransientStore.map("provisioning", byte[].class);
    private static final String VALUE = "value";

    /**
     * Puts a value into a mailbox.
     *
     * @param mailbox The mailbox.
     * @param value The value.
     * @throws SocialboxException With LIMIT_EXCEEDED for a value too large, CONFLICT if the mailbox holds one.
     */
    public static void put(UUID mailbox, byte[] value)
    {
        if(value.length == 0 || value.length > ProtocolConstant.P2P_MAX_SIGNAL.getInt())
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "A linking mailbox holds between 1 and p2p_max_signal bytes");
        }

        if(!MAILBOXES.putIfAbsent(mailbox.toString(), VALUE, value, System.currentTimeMillis() +
                Configuration.getLimitsConfiguration().get(ServerLimit.PROVISIONING_TTL)))
        {
            throw new SocialboxException(StandardError.CONFLICT, "The mailbox holds a value already");
        }
    }

    /**
     * Takes the value out of a mailbox.
     *
     * @param mailbox The mailbox.
     * @return The value, null if there is none.
     */
    public static byte[] take(UUID mailbox)
    {
        byte[] value = MAILBOXES.get(mailbox.toString(), VALUE);
        return value != null && MAILBOXES.remove(mailbox.toString(), VALUE) ? value : null;
    }
}
