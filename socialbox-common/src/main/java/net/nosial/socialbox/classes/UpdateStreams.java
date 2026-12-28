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

package net.nosial.socialbox.classes;

import java.util.List;

public final class UpdateStreams
{
    public static final String ACCOUNT = "account";
    public static final String INBOX = "inbox";
    public static final String ALERTS = "alerts";
    public static final String SYNC = "sync";
    public static final String DIRECT = "direct";
    public static final String P2P = "p2p";
    public static final String P2P_CALL_PREFIX = "p2p:";
    public static final String PROFILE_PREFIX = "profile:";
    public static final String CONTACT_PREFIX = "contact:";
    public static final List<String> OWN = List.of(ACCOUNT, INBOX, ALERTS, SYNC, DIRECT, P2P);

    /**
     * Returns whether a stream is one of the account's own.
     *
     * @param stream The stream.
     * @return True for an own stream.
     */
    public static boolean isOwn(String stream)
    {
        return OWN.contains(stream);
    }

    /**
     * Returns whether a stream is the profile of an account, as anyone or as its contacts see it.
     *
     * @param stream The stream.
     * @return True for a profile stream.
     */
    public static boolean isProfile(String stream)
    {
        return stream != null && (stream.startsWith(PROFILE_PREFIX) || stream.startsWith(CONTACT_PREFIX));
    }
}
