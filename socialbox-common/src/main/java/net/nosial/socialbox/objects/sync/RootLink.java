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

package net.nosial.socialbox.objects.sync;

/**
 * One link of an account's root chain: the root secret of the previous generation, sealed under a key derived from
 * this generation's root secret. Key boxes carry only the newest root secret, so they stay the same size however many
 * generations an account had; a session unwinds older secrets link by link and checks each against the account log.
 *
 * @param generation The generation whose secret seals the link (the link opens generation - 1).
 * @param sealed The sealed previous root secret.
 * @param heads The heads of the account's sync collections as the session that started the generation last verified them, sealed. Null
 *              for every generation but the newest.
 */
public record RootLink(long generation, byte[] sealed, byte[] heads)
{
}
