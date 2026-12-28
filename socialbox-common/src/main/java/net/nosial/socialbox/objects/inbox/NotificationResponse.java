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

package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.Uuids;

import java.util.UUID;

/**
 * The content of an {@code inbox.response} message, the answer to a bot's notification. It names which action the
 * recipient chose, or {@link #UNSUBSCRIBE} to stop the notification's thread. Hosts take no responses; their threads
 * are muted with {@code notificationsMute} on their own server instead.
 *
 * @param messageUuid The notification answered (16 bytes).
 * @param threadUuid Its thread (16 bytes).
 * @param action The chosen action's identifier, or {@link #UNSUBSCRIBE}.
 */
public record NotificationResponse(UUID messageUuid, UUID threadUuid, String action)
{
    public static final String UNSUBSCRIBE = "unsubscribe";

    /**
     * Returns whether the response is well formed.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return Uuids.isValid(this.messageUuid) && Uuids.isValid(this.threadUuid) && Validate.text(this.action, NotificationAction.MAX_ID);
    }
}
