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

package net.nosial.socialbox.objects.shareables;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.objects.addresses.Hotlink;

/**
 * A hotlink offered as a card an account, a board, a group chat, one of a space's items, or a file. It
 * carries no keys and grants nothing. What clients show of it comes from resolving it at its origin, and
 * {@code title} is only a placeholder until then. A space is joined, followed or asked for only when the user chooses
 * to, with the user's own session.
 *
 * @param hotlink What is shared.
 * @param title The sharer's name for it, null if none.
 */
public record SharedLink(Hotlink hotlink, String title)
{
    /**
     * The longest title.
     */
    public static final int MAX_TITLE = 500;

    /**
     * Returns whether the link has a sane shape.
     *
     * @return True if well-formed.
     */
    public boolean isWellFormed()
    {
        return this.hotlink != null && Validate.optionalText(this.title, MAX_TITLE);
    }
}
