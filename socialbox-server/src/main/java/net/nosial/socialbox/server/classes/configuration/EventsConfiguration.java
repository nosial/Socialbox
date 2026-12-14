package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code events} section, which configures the per-account event journal.
 *
 * @param retention Seconds events are kept. A client whose cursor is older must reload its state.
 * @param maxWait The longest an HTTP request may wait for the session's pushes ({@code Socialbox-Wait}), in seconds.
 */
public record EventsConfiguration(long retention, long maxWait)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static EventsConfiguration load()
    {
        return new EventsConfiguration(Math.max(3600, Configuration.getLong("events.retention")),
                Math.clamp(Configuration.getLong("events.max_wait"), 0, 120));
    }
}
