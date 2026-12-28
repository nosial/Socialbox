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

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.AccentColor;

import java.util.UUID;

/**
 * A label of the account, a record of the sealed {@code inbox.labels} collection named by its id. Messages name their
 * labels by id in their state; an id without a label is ignored, so deleting a label rewrites no message.
 *
 * @param labelUuid The label.
 * @param name Its name, at most {@link #MAX_NAME} characters.
 * @param color Its accent color, null for none.
 */
public record MailLabel(UUID labelUuid, String name, AccentColor color)
{
    public static final int MAX_NAME = 64;
    public static final int MAX_LABELS = 256;

    /**
     * Returns whether the label has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.labelUuid != null && Validate.text(this.name, MAX_NAME);
    }
}
