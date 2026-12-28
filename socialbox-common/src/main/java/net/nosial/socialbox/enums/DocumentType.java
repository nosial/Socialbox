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

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum DocumentType implements NamedEnumInterface
{
    /**
     * The terms of service.
     */
    TERMS_OF_SERVICE("Terms of Service", "terms_of_service.html"),

    /**
     * The privacy policy.
     */
    PRIVACY_POLICY("Privacy Policy", "privacy_policy.html"),

    /**
     * The community guidelines.
     */
    COMMUNITY_GUIDELINES("Community Guidelines", "community_guidelines.html");

    private final String title;
    private final String resource;

    DocumentType(String title, String resource)
    {
        this.title = title;
        this.resource = resource;
    }

    /**
     * Returns the human readable title.
     *
     * @return The title.
     */
    public String getTitle()
    {
        return this.title;
    }

    /**
     * Returns the file name of the bundled default document.
     *
     * @return The resource file name.
     */
    public String getResource()
    {
        return this.resource;
    }
}
