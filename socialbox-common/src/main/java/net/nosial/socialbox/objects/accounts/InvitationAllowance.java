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

package net.nosial.socialbox.objects.accounts;

/**
 * What the calling account may still invite on its server.
 *
 * @param allowed Whether it may create an invitation now.
 * @param available When the account is old enough to invite, in milliseconds, 0 if its age does not matter.
 * @param open Its open invitations.
 * @param maxOpen How many it may have open, 0 for any number.
 * @param maxUses How many uses each may have, 0 for any number.
 * @param remaining How many more accounts it may invite in the current period, null for any number.
 * @param resets When the period ends and the count starts again, in milliseconds, 0 if none runs.
 */
public record InvitationAllowance(boolean allowed, long available, long open, long maxOpen, long maxUses, Long remaining, long resets)
{
}
