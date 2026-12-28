/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

/**
 * The {@code federation} section, which sets how this server connects to other servers.
 *
 * @param allowPrivateAddresses Whether other servers may resolve to loopback, private, link-local or multicast
 *                              addresses. Only test environments enable it; elsewhere it would let anyone make this
 *                              server connect into its own network through a crafted DNS record.
 * @param maxClients The most connections to other servers kept open at once.
 * @param clientIdleTimeout How long an unused connection to another server is kept open, in milliseconds.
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
 * @param deliveryInterval How often the queues of outgoing mail, chat events and moves are checked for due deliveries when nothing
 *                         wakes them, in milliseconds.
 * @param maxDomainsInFlight The most remote domains each of these queues delivers to at once.
 */
public record FederationConfiguration(boolean allowPrivateAddresses, int maxClients, long clientIdleTimeout, int connectionsPerPeer, int maxCallsPerPeer,
                                      long callWait, int outboundPerMinute, long standingCache, long maxRemoteLogEntries,
                                      int replayPerMinute, long deliveryInterval, int maxDomainsInFlight)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static FederationConfiguration load()
    {
        return new FederationConfiguration(Configuration.getBoolean("federation.allow_private_addresses"),
                Configuration.getInt("federation.max_clients", 16, Integer.MAX_VALUE), Configuration.getLong("federation.client_idle_timeout", 30_000, 86_400_000),
                Configuration.getInt("federation.connections_per_peer", 1, 32), Configuration.getInt("federation.max_calls_per_peer", 1, Integer.MAX_VALUE),
                Configuration.getLong("federation.call_wait", 0, 60_000), Configuration.getInt("federation.outbound_per_minute", 60, Integer.MAX_VALUE),
                Configuration.getLong("federation.standing_cache", 0, 600_000),
                Configuration.getLong("federation.max_remote_log_entries", 1_000, 10_000_000),
                Configuration.getInt("federation.replay_per_minute", 1_000, 10_000_000),
                Configuration.getLong("federation.delivery_interval", 100, 600_000), Configuration.getInt("federation.max_domains_in_flight", 1, Integer.MAX_VALUE));
    }
}
