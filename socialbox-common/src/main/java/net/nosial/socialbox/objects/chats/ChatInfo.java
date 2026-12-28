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

import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * What the origin says about a public group chat. The settings, owner and administrators also follow from the chat's
 * signed log; clients that care replay it ({@code chatsGetLog}) and compare.
 *
 * @param chat The chat.
 * @param settings The settings.
 * @param owner The owner.
 * @param admins The number of administrators.
 * @param members The number of members on the roster.
 * @param seq The newest message's position.
 * @param logHead The head of the chat's log.
 * @param created When the chat was created (ms).
 * @param deleted Whether its owner deleted it (its log says so).
 */
public record ChatInfo(ChatAddress chat, ChatSettings settings, PeerAddress owner, int admins, long members, long seq, AccountLogHead logHead, long created, boolean deleted)
{
}
