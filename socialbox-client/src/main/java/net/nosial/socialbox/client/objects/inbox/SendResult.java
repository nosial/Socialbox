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

package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.objects.inbox.DeliveryResult;

import java.util.UUID;
import java.util.List;

/**
 * The outcome of sending a message.
 *
 * @param messageUuid The message.
 * @param sentDeliveryUuid The delivery of the sender's own copy.
 * @param results The outcome of every delivery to a recipient (deliveries to other domains are queued at first).
 */
public record SendResult(UUID messageUuid, UUID sentDeliveryUuid, List<DeliveryResult> results)
{
}
