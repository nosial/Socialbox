package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code authentication} section.
 *
 * @param enabled Whether existing accounts can sign in.
 * @param maxSessions The maximum number of active sessions per account.
 */
public record AuthenticationConfiguration(boolean enabled, int maxSessions)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static AuthenticationConfiguration load()
    {
        return new AuthenticationConfiguration(Configuration.getBoolean("authentication.enabled"), Math.max(1, Configuration.getInt("authentication.max_sessions")));
    }
}
