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

package net.nosial.socialbox.enums.spaces;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum SpacePropertyName implements NamedEnumInterface
{
    /**
     * The name shown for the space, the only property every space has.
     */
    TITLE,

    /**
     * What the space is.
     */
    DESCRIPTION,

    /**
     * What it is about now, in one line.
     */
    TOPIC,

    /**
     * What its members keep to.
     */
    RULES,

    /**
     * Its website.
     */
    URL,

    /**
     * The place it is about, in plain words.
     */
    LOCATION,

    /**
     * The language spoken in it, as a language tag (BCP 47).
     */
    LANGUAGE,

    /**
     * Where to write to the people who run it.
     */
    EMAIL_ADDRESS,

    /**
     * Where to call the people who run it.
     */
    PHONE_NUMBER,

    /**
     * Its accent color, one of {@link net.nosial.socialbox.enums.AccentColor} by name.
     */
    ACCENT_COLOR;

    /**
     * Validates a value for this property.
     *
     * @param value The value, may be null.
     * @return True if valid.
     */
    public boolean validate(String value)
    {
        return switch(this)
        {
            case TITLE, TOPIC -> Validate.text(value, (int) ProtocolConstant.SPACE_MAX_TITLE.getDefault());
            case DESCRIPTION, RULES -> Validate.multilineText(value, (int) ProtocolConstant.SPACE_MAX_DESCRIPTION.getDefault());
            case URL -> InformationFieldName.URL.validate(value);
            case LOCATION -> InformationFieldName.LOCATION.validate(value);
            case LANGUAGE -> Validate.languageTag(value);
            case EMAIL_ADDRESS -> InformationFieldName.EMAIL_ADDRESS.validate(value);
            case PHONE_NUMBER -> InformationFieldName.PHONE_NUMBER.validate(value);
            case ACCENT_COLOR -> InformationFieldName.ACCENT_COLOR.validate(value);
        };
    }
}
