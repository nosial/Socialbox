package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.server.classes.Configuration;

import java.nio.file.Path;
import java.util.Locale;

/**
 * The {@code instance} section.
 *
 * @param domain The domain the server serves ({@code user@domain}); required.
 * @param name A human readable server name.
 * @param displayInternalErrors Whether internal error messages are returned to clients (debugging only).
 * @param picture The server's display picture, a JPEG XL file on disk the server publishes as {@code host@domain}'s
 *                picture, null for none.
 */
public record InstanceConfiguration(String domain, String name, boolean displayInternalErrors, Path picture)
{
    /**
     * Loads the section.
     *
     * @return The section.
     * @throws IllegalStateException If the domain is missing or invalid.
     */
    public static InstanceConfiguration load()
    {
        String domain = Configuration.getString("instance.domain").toLowerCase(Locale.ROOT);
        if(!Validate.domain(domain))
        {
            throw new IllegalStateException("instance.domain (SB_INSTANCE_DOMAIN) must be set to a valid domain");
        }

        String picture = Configuration.getString("instance.picture");
        return new InstanceConfiguration(domain, Configuration.getString("instance.name"),
                Configuration.getBoolean("instance.display_internal_errors"), picture == null || picture.isBlank() ? null : Path.of(picture));
    }
}
