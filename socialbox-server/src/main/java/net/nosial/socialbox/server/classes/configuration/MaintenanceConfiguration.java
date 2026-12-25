package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code maintenance} section.
 *
 * @param interval How often expired data is cleaned up, in milliseconds.
 */
public record MaintenanceConfiguration(long interval)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static MaintenanceConfiguration load()
    {
        return new MaintenanceConfiguration(Configuration.getLong("maintenance.interval", 1_000, 86_400_000));
    }
}
