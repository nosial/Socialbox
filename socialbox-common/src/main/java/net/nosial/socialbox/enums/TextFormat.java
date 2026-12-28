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

package net.nosial.socialbox.enums;

import java.util.Set;

public enum TextFormat
{
    /**
     * Literal text, never parsed.
     */
    NONE(Set.of()),

    /**
     * Inline markup.
     */
    BASIC(Set.of("b", "i", "u", "s", "code", "spoiler", "a", "br", "command", "span", "time")),

    /**
     * Inline markup with blocks, lists, tables, inline images, hotlink cards, locations, collapsible sections, and the buttons
     * and progress bars of bots and hosts.
     */
    RICH(Set.of("b", "i", "u", "s", "code", "spoiler", "a", "br", "command", "p", "h1", "h2", "h3", "blockquote", "pre", "ul",
            "ol", "li", "hr", "table", "thead", "tbody", "tr", "th", "td", "img", "button", "span", "time", "details", "summary", "progress", "location"));

    private final Set<String> elements;

    TextFormat(Set<String> elements)
    {
        this.elements = elements;
    }

    /**
     * Returns whether the format allows an element.
     *
     * @param name The element's name.
     * @return True if allowed.
     */
    public boolean allows(String name)
    {
        return this.elements.contains(name);
    }
}
