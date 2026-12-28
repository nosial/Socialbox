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

package net.nosial.socialbox.objects.server;

import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * The server's answer to a client hello.
 *
 * @param version The protocol version.
 * @param sessionUuid The session identifier.
 * @param encapsulation The key encapsulation to the client's ephemeral key, whose secret keys the session.
 * @param hostKey The host key that signs the transcript.
 * @param signature The host key's signature over the transcript.
 */
public record ServerHello(String version, UUID sessionUuid, byte[] encapsulation, TypedKey hostKey, byte[] signature)
{
}
