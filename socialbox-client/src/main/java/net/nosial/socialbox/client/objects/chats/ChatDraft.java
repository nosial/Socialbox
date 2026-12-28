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

package net.nosial.socialbox.client.objects.chats;

import java.util.UUID;

/**
 * Unsent text of a chat, a record of the sealed {@code chats.drafts} collection, so every device of the account picks
 * it up.
 *
 * @param text The text.
 * @param replyToUuid The message it answers, may be null.
 * @param modified When it was saved (ms).
 */
public record ChatDraft(String text, UUID replyToUuid, long modified)
{
}
