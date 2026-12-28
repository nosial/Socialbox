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

package net.nosial.socialbox.objects.proxy;

import java.util.List;

/**
 * A ticket to tunnel requests to another Socialbox server through the home server (proxy). It is a secret bound to the
 * session it was issued to and to one target domain. Requests prove it and never carry it.
 *
 * @param ticket 32 random bytes.
 * @param domain The target domain.
 * @param expires When it stops working (ms).
 * @param keys The fingerprints of the host keys the home server found in the domain's DNS record.
 */
public record ProxyTicket(byte[] ticket, String domain, long expires, List<byte[]> keys)
{
}
