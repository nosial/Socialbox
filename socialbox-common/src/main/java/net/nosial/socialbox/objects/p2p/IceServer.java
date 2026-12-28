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

package net.nosial.socialbox.objects.p2p;

import java.util.List;
import java.util.Locale;

/**
 * A STUN or TURN server of the account's home server, with its credentials. The fields are those of
 * WebRTC's {@code RTCIceServer}, so clients hand them to their WebRTC stack as they are.
 *
 * @param urls The server's {@code stun:}, {@code stuns:}, {@code turn:} or {@code turns:} URLs.
 * @param username The TURN username, null for STUN.
 * @param credential The TURN password, null for STUN.
 * @param expires When the credentials stop working (ms), 0 for STUN.
 */
public record IceServer(List<String> urls, String username, String credential, long expires)
{
    public static final int MAX_SERVERS = 8;
    public static final int MAX_FIELD = 512;

    /**
     * Normalizes the list.
     */
    public IceServer
    {
        urls = urls == null ? List.of() : List.copyOf(urls);
    }

    /**
     * Returns whether a URL has one of the given schemes, something after it, and at most {@link #MAX_FIELD}
     * characters.
     *
     * @param url The URL.
     * @param schemes The schemes, such as {@code "stun:"}.
     * @return True if it does.
     */
    public static boolean isUrl(String url, String... schemes)
    {
        if(url == null || url.length() > MAX_FIELD)
        {
            return false;
        }

        String lower = url.toLowerCase(Locale.ROOT);
        for(String scheme : schemes)
        {
            if(lower.startsWith(scheme) && url.length() > scheme.length())
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns whether a device may use this entry at a time. Every URL is a STUN or TURN URL, there are 1 to
     * {@link #MAX_SERVERS} of them, the username and credential are at most {@link #MAX_FIELD} characters, and the
     * credentials have not expired.
     *
     * @param now The time (ms).
     * @return True if it may.
     */
    public boolean isUsable(long now)
    {
        return !this.urls.isEmpty() && this.urls.size() <= MAX_SERVERS
                && this.urls.stream().allMatch(url -> isUrl(url, "stun:", "stuns:", "turn:", "turns:"))
                && (this.username == null || this.username.length() <= MAX_FIELD)
                && (this.credential == null || this.credential.length() <= MAX_FIELD)
                && (this.expires == 0 || this.expires > now);
    }

    /**
     * Keeps the entries a device may use, at most {@link #MAX_SERVERS}. A device never trusts its
     * home server's list, so a bad entry is dropped and the call goes on with the paths left.
     *
     * @param servers The entries, may be null.
     * @param now The time (ms).
     * @return The usable entries.
     */
    public static List<IceServer> usable(List<IceServer> servers, long now)
    {
        return servers == null ? List.of() : servers.stream().filter(server -> server != null && server.isUsable(now)).limit(MAX_SERVERS).toList();
    }
}
