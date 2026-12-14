package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code federation} section, which sets how this server connects to other servers.
 *
 * @param allowPrivateAddresses Whether other servers may resolve to loopback, private, link-local or multicast
 *                              addresses. Only test environments enable it; elsewhere it would let anyone make this
 *                              server connect into its own network through a crafted DNS record.
 * @param maxClients The most connections to other servers kept open at once.
 * @param clientIdleTimeout Seconds an unused connection to another server is kept open.
 * @param connectionsPerPeer How many host sessions this server keeps with one other server; calls spread over them.
 * @param maxCallsPerPeer The most calls to one other server in flight at once.
 * @param callWait How long a call waits for a free slot before failing (retryable), in milliseconds.
 * @param outboundPerMinute The most calls per minute this server makes to one other server, however many of its
 *                          users ask.
 * @param standingCache How long a fetched standing may be reused to seal notifications to an account, in milliseconds.
 *                      Access is always decided on a fresh standing.
 * @param maxRemoteLogEntries The longest account log of another domain this server verifies. A longer one is refused before
 *                            anything is fetched, so no domain can make this server verify signatures without end.
 * @param replayPerMinute How many account log entries of one other domain this server verifies per minute.
 */
public record FederationConfiguration(boolean allowPrivateAddresses, int maxClients, long clientIdleTimeout, int connectionsPerPeer, int maxCallsPerPeer,
                                      long callWait, int outboundPerMinute, long standingCache, long maxRemoteLogEntries,
                                      int replayPerMinute)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static FederationConfiguration load()
    {
        return new FederationConfiguration(Configuration.getBoolean("federation.allow_private_addresses"),
                Math.max(16, Configuration.getInt("federation.max_clients")), Math.max(30, Configuration.getLong("federation.client_idle_timeout")),
                Math.clamp(Configuration.getInt("federation.connections_per_peer"), 1, 32), Math.max(1, Configuration.getInt("federation.max_calls_per_peer")),
                Math.clamp(Configuration.getLong("federation.call_wait"), 0, 60_000), Math.max(60, Configuration.getInt("federation.outbound_per_minute")),
                Math.clamp(Configuration.getLong("federation.standing_cache"), 0, 600_000),
                Math.clamp(Configuration.getLong("federation.max_remote_log_entries"), 1_000, 10_000_000),
                Math.clamp(Configuration.getInt("federation.replay_per_minute"), 1_000, 10_000_000));
    }
}
