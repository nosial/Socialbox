package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code policies} section, which holds this server's local policies that it does not publish. Limits other
 * parties rely on are in the {@code limits} section ({@link LimitsConfiguration}). No security or privacy guarantee
 * depends on these, because a session's real lifetime is enforced by the account's other sessions.
 *
 * @param sessionInactivity Seconds of inactivity after which anonymous sessions and sessions of other domains end.
 * @param remoteActivityRenews Whether a standing asked for a session key (the session is in use on another server)
 *                             counts as use of that key here.
 * @param actionTimeWindow Seconds a signed object's time may differ from the server's clock.
 */
public record PoliciesConfiguration(long sessionInactivity, boolean remoteActivityRenews, long actionTimeWindow)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static PoliciesConfiguration load()
    {
        return new PoliciesConfiguration(Math.max(60, Configuration.getLong("policies.session_inactivity")),
                Configuration.getBoolean("policies.remote_activity_renews"), Math.max(30, Configuration.getLong("policies.action_time_window")));
    }
}
