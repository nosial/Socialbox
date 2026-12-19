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
