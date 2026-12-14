package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code inbox} section, which holds the local, unpublished settings of outgoing and incoming delivery. Sizes,
 * quotas and the delivery lifetime are protocol limits ({@code limits.inbox_*}).
 *
 * @param deliveryInterval How often the outbound queue is checked for due deliveries when nothing wakes it, in ms.
 * @param maxDomainsInFlight The most remote domains delivered to at once.
 * @param inboundPerDomainPerMinute The most deliveries one remote domain may hand over per minute.
 * @param tombstoneRetention How long deleted mailbox items are listed as tombstones, in milliseconds.
 */
public record InboxConfiguration(long deliveryInterval, int maxDomainsInFlight, int inboundPerDomainPerMinute,
                                 long tombstoneRetention)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static InboxConfiguration load()
    {
        return new InboxConfiguration(Math.clamp(Configuration.getLong("inbox.delivery_interval"), 100, 600_000),
                Math.max(1, Configuration.getInt("inbox.max_domains_in_flight")),
                Math.max(1, Configuration.getInt("inbox.inbound_per_domain_per_minute")),
                Math.max(3_600_000, Configuration.getLong("inbox.tombstone_retention")));
    }
}
