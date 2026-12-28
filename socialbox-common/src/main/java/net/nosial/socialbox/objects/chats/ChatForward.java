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

/**
 * A forwarded message, carrying the original signed message and its content so whoever reads the forward can check who
 * wrote it and that it was not altered.
 *
 * @param chat Where it was written (a group's address, or {@code direct} for a direct chat, which is not named).
 * @param original The original signed message.
 * @param content The original content.
 */
public record ChatForward(String chat, ChatMessage original, ChatContent content)
{
}
