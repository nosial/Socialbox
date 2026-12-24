package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.server.classes.Configuration;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The {@code instance} section.
 *
 * @param domain The domain the server serves ({@code user@domain}); required.
 * @param displayInternalErrors Whether internal error messages are returned to clients (debugging only).
 * @param picture The server's display picture, a JPEG XL file on disk the server publishes as {@code host@domain}'s
 *                picture, null for none.
 * @param profile What the server says about itself ({@code name}, {@code description}, {@code url}, {@code location},
 *                {@code email} and {@code accent_color}), the public profile of {@code host@domain}. Settings left empty are absent.
 */
public record InstanceConfiguration(String domain, boolean displayInternalErrors, Path picture, List<InformationField> profile)
{
    /**
     * Loads the section.
     *
     * @return The section.
     * @throws IllegalStateException If the domain is missing or a value is invalid.
     */
    public static InstanceConfiguration load()
    {
        String domain = Configuration.getString("instance.domain").toLowerCase(Locale.ROOT);
        if(!Validate.domain(domain))
        {
            throw new IllegalStateException("instance.domain (SB_INSTANCE_DOMAIN) must be set to a valid domain");
        }

        String picture = Configuration.getString("instance.picture");
        return new InstanceConfiguration(domain, Configuration.getBoolean("instance.display_internal_errors"), picture == null || picture.isBlank() ? null : Path.of(picture), loadProfile());
    }

    /**
     * Loads the server's profile.
     *
     * @return The fields that are set.
     * @throws IllegalStateException If a value is not valid for its field.
     */
    private static List<InformationField> loadProfile()
    {
        List<InformationField> fields = new ArrayList<>();
        addField(fields, "name", InformationFieldName.DISPLAY_NAME);
        addField(fields, "description", InformationFieldName.BIOGRAPHY);
        addField(fields, "url", InformationFieldName.URL);
        addField(fields, "location", InformationFieldName.LOCATION);
        addField(fields, "email", InformationFieldName.EMAIL_ADDRESS);
        addField(fields, "accent_color", InformationFieldName.ACCENT_COLOR);
        return List.copyOf(fields);
    }

    /**
     * Adds a specified field to the list of information fields if its value is valid and non-empty.
     *
     * @param fields The list of {@code InformationField} objects to which the new field will be added.
     * @param setting The configuration key used to retrieve the field's value from the configuration.
     * @param field The {@code InformationFieldName} representing the type of the field being added.
     * @throws IllegalStateException If the value retrieved from the configuration is invalid for the specified field.
     */
    private static void addField(List<InformationField> fields, String setting, InformationFieldName field)
    {
        String value = Configuration.getString("instance." + setting).strip();
        if(value.isEmpty())
        {
            return;
        }

        if(field == InformationFieldName.ACCENT_COLOR)
        {
            value = value.toUpperCase(Locale.ROOT);
        }

        if(!field.validate(value))
        {
            throw new IllegalStateException("instance." + setting + " is not a valid " + field.name().toLowerCase(Locale.ROOT));
        }

        fields.add(new InformationField(field, value, PrivacyState.PUBLIC));
    }
}
