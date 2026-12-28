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

import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * What a new install asks of a device that holds the identity file, so that device adds it to the account.
 *
 * @param identityKey The signing key of the new session.
 * @param kexKey The key exchange key of the new session, which its key boxes are sealed to.
 * @param replyKey The one-time key the answer is sealed to.
 * @param replyMailbox The mailbox the answer goes to.
 */
public record LinkRequest(TypedKey identityKey, TypedKey kexKey, TypedKey replyKey, UUID replyMailbox)
{
}
