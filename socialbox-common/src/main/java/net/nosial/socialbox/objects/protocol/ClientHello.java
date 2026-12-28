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

package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * The first message of the handshake. It does not say who is calling, which only the server learns, from the
 * {@link ClientFinish}.
 *
 * @param version The protocol version.
 * @param crypto The algorithms the client uses, which must equal the server's.
 * @param ephemeralKey The client's ephemeral key exchange key.
 * @param serverDomain The domain the client believes it is talking to.
 */
public record ClientHello(String version, CryptographyParameters crypto, TypedKey ephemeralKey, String serverDomain)
{
}
