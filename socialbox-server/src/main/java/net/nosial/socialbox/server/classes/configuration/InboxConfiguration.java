package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code inbox} section, which holds the local, unpublished protections of mailboxes. How much a mailbox holds is
 * in {@link LimitsConfiguration}, and how deliveries go out is in {@link FederationConfiguration}.
 *
 * @param tombstoneRetention How long deleted mailbox items are listed as tombstones, in milliseconds.
 * @param maxOriginShare The most of a mailbox the mail of one other domain may fill, in percent.
 * @param inboundPerDomainPerMinute The most deliveries one remote domain may hand over per minute.
 * @param inboundPerPairPerHour The most deliveries one remote domain may hand over to one account per hour.
 * @param inboundBytesPerPairPerDay The most bytes one remote domain may hand over to one account per day.
 * @param requestsPerSenderPerDay The most contact requests one account may send per day.
 * @param requestsPerPairPerDay The most contact requests one account may send to the same account per day.
 * @param invitationsPerPairPerDay The most invitations one sender may deliver to one account per day, 0 for any number.
 * @param notificationsPerPairPerDay The most notifications, and as many alerts, one sender may deliver to one account
 *                                   per day, 0 for any number.
 */
public record InboxConfiguration(long tombstoneRetention, int maxOriginShare, int inboundPerDomainPerMinute, int inboundPerPairPerHour,
                                 long inboundBytesPerPairPerDay, int requestsPerSenderPerDay, int requestsPerPairPerDay, int invitationsPerPairPerDay,
                                 int notificationsPerPairPerDay)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static InboxConfiguration load()
    {
        return new InboxConfiguration(Configuration.getLong("inbox.tombstone_retention", 3_600_000, 3_650L * 86_400_000),
                Configuration.getInt("inbox.max_origin_share", 1, 100),
                Configuration.getInt("inbox.inbound_per_domain_per_minute", 1, Integer.MAX_VALUE),
                Configuration.getInt("inbox.inbound_per_pair_per_hour", 1, Integer.MAX_VALUE),
                Configuration.getLong("inbox.inbound_bytes_per_pair_per_day", 1024, 1024L * Integer.MAX_VALUE),
                Configuration.getInt("inbox.requests_per_sender_per_day", 1, Integer.MAX_VALUE),
                Configuration.getInt("inbox.requests_per_pair_per_day", 1, Integer.MAX_VALUE),
                Configuration.getInt("inbox.invitations_per_pair_per_day", 0, Integer.MAX_VALUE),
                Configuration.getInt("inbox.notifications_per_pair_per_day", 0, Integer.MAX_VALUE));
    }
}
