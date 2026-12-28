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

import java.util.UUID;

/**
 * An invitation to register on a server with registration off, as its creator sees it. Its code is shown only once, by
 * {@link InvitationCreated}.
 *
 * @param invitationUuid The invitation's identifier.
 * @param maxUses How many accounts may register with it, 0 for any number.
 * @param uses How many did.
 * @param expires When its code stops working, in milliseconds, 0 for never.
 * @param created When it was created, in milliseconds.
 */
public record Invitation(UUID invitationUuid, long maxUses, long uses, long expires, long created)
{
}
