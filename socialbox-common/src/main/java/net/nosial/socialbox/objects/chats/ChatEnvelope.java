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

package net.nosial.socialbox.objects.chats;

import java.util.UUID;

/**
 * One event of a direct chat as servers carry it: sealed under the chat's key, so its servers learn only the chat id,
 * the padded size and the time.
 * <pre>
 *     sealed = Sealed(chat_key[epoch], pad(DirectEvent), aad = str("SB chat-event") || lp(chat_uuid) || lp(event_uuid) || int(epoch))
 * </pre>
 *
 * @param chatUuid The direct chat (16 bytes).
 * @param eventUuid 16 random bytes; servers deduplicate by it.
 * @param epoch The epoch of the chat key it is sealed under.
 * @param sealed The sealed, padded event.
 * @param seq Its position in the receiving account's relay (0 when sending).
 */
public record ChatEnvelope(UUID chatUuid, UUID eventUuid, long epoch, byte[] sealed, long seq)
{
}
