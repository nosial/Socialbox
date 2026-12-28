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

import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * The outcome of one delivery, as returned by inboxSend and inboxDeliver, listed by inboxListDeliveries, and carried by
 * {@code inbox.delivery} events.
 *
 * @param deliveryUuid The delivery.
 * @param recipient The recipient.
 * @param status The state.
 * @param error The error code of a failed (or, while queued, the last failed) attempt, 0 if none.
 * @param message A description of the error, null if none.
 * @param receipt The recipient server's signed receipt, once delivered.
 * @param updated When the state last changed (ms).
 */
public record DeliveryResult(UUID deliveryUuid, PeerAddress recipient, DeliveryStatus status, int error, String message, InboxReceipt receipt, long updated)
{
}
