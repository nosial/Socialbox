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

package net.nosial.socialbox.objects.contacts;

/**
 * The content of a {@code core.request} message: someone who knows the address asks for first contact. The recipient's
 * server seals it with its host key, so the pass inside, whose grant the requester signed and made out to the recipient,
 * is what proves who asks.
 *
 * @param pass The requester's contact pass for the recipient, with its grant.
 * @param note A short plain text note, may be null.
 */
public record ContactRequest(ReachPass pass, String note)
{
}
