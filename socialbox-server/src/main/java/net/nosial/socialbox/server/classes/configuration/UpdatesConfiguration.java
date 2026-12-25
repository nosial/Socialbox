package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code updates} section, which sets how sessions learn of changes: the event journal, requests that wait for
 * pushes, and the empty push messages that wake devices.
 *
 * @param retention How long events are kept, in milliseconds. A client whose cursor is older must reload its state.
 * @param maxWait The longest an HTTP request may wait for the session's pushes ({@code Socialbox-Wait}), in milliseconds.
 * @param pushEnabled Whether devices that are not connected are woken by push messages.
 * @param pushMinInterval The shortest time between two wakes of one session with the same urgency, in milliseconds.
 */
public record UpdatesConfiguration(long retention, long maxWait, boolean pushEnabled, long pushMinInterval)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static UpdatesConfiguration load()
    {
        return new UpdatesConfiguration(Configuration.getLong("updates.retention", 3_600_000, 3_650L * 86_400_000),
                Configuration.getLong("updates.max_wait", 0, 120_000), Configuration.getBoolean("updates.push_enabled"),
                Configuration.getLong("updates.push_min_interval", 5_000, 3_600_000));
    }
}
