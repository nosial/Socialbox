package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code notifications} section, which holds the local, unpublished settings of sending notifications. The
 * gathering window, the delay and the lifetime of notifications are protocol limits ({@code limits.notification*});
 * notifications themselves are inbox messages, received and stored like mail.
 *
 * @param interval How often pending notifications are checked, in ms.
 * @param maxDomainsInFlight The most remote domains notifications are delivered to at once.
 */
public record NotificationsConfiguration(long interval, int maxDomainsInFlight)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static NotificationsConfiguration load()
    {
        return new NotificationsConfiguration(Math.clamp(Configuration.getLong("notifications.interval"), 100, 600_000),
                Math.max(1, Configuration.getInt("notifications.max_domains_in_flight")));
    }
}
