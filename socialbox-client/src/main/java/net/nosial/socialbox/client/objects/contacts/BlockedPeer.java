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

package net.nosial.socialbox.client.objects.contacts;

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * A blocked account as the account's devices know it, kept as one record of the sealed {@code core.blocks} collection,
 * named by the address. The server holds only the tag, signed and chained in the account's block list.
 *
 * @param address The blocked account.
 * @param tag Its tag under the account's block salt.
 * @param blocked When it was blocked (ms).
 */
public record BlockedPeer(PeerAddress address, byte[] tag, long blocked)
{
}
