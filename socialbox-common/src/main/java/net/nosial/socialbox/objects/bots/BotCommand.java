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

package net.nosial.socialbox.objects.bots;

import net.nosial.socialbox.classes.Validate;
import java.util.regex.Pattern;

/**
 * A command a bot answers, shown by clients for completion and written {@code /name} or {@code /name:bot@domain}.
 *
 * @param command The command's name, 1 to 32 characters of {@code [a-z0-9_]}.
 * @param description What it does, at most 256 characters.
 */
public record BotCommand(String command, String description)
{
    /**
     * The shape of a command's name.
     */
    public static final String NAME_REGEX = "[a-z0-9_]{1,32}";
    public static final Pattern NAME = Pattern.compile("^" + NAME_REGEX + "$");
    public static final int MAX_DESCRIPTION = 256;

    /**
     * Returns whether the command has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.command != null && NAME.matcher(this.command).matches() && Validate.optionalText(this.description, MAX_DESCRIPTION);
    }
}
