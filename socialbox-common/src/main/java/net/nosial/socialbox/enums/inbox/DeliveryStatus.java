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

package net.nosial.socialbox.enums.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * The state of one delivery of a message to one recipient.
 */
public enum DeliveryStatus implements NamedEnumInterface
{
    /**
     * A state this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Waiting for (another attempt at) delivery to the recipient's server.
     */
    QUEUED,

    /**
     * Accepted by the recipient's server, which signed a receipt.
     */
    DELIVERED,

    /**
     * Refused for good, or not delivered within the delivery lifetime; the error says why.
     */
    FAILED
}
