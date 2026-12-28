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

import net.nosial.socialbox.classes.cryptography.ProofOfWork;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.server.classes.Configuration;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * The {@code rate_limits} section, which holds the budgets of the call classes, the factor every limit is multiplied
 * by, the limits counted by network address, and the networks that are exempt from them. Like every section it is loaded
 * again when the configuration is.
 *
 * @param scale The factor every rate limit is multiplied by, between 0.1 and 100.
 * @param readPerMinute Reads per session and minute.
 * @param writePerMinute Writes per account and minute.
 * @param fanoutPerMinute Recipients reached per account and minute.
 * @param anonymousPerMinute Calls per anonymous network and minute.
 * @param peerScale How many times a network's budget an attested peer domain's users share, between 1 and 100,000.
 * @param handshakesPerMinute How many handshakes one IP address may start per minute; each costs the server a key
 *                            agreement and a signature.
 * @param anonymousSessionsPerHour Anonymous sessions one network may open per hour, 0 for any number.
 * @param remoteSessionsPerMinute Sessions of other domains' accounts, and attestations of other servers, one network may
 *                                bring per minute, 0 for any number.
 * @param registrationsPerHour Accounts one network may register per hour, 0 for any number.
 * @param refillBits How much proof of work refills a budget, in bits, 0 to offer no refills.
 * @param refills How often one payer may refill in 12 hours.
 * @param exempt The exempt networks, each a base address and its mask.
 */
public record RateLimitsConfiguration(double scale, int readPerMinute, int writePerMinute, int fanoutPerMinute, int anonymousPerMinute,
                                      int peerScale, int handshakesPerMinute, int anonymousSessionsPerHour, int remoteSessionsPerMinute,
                                      int registrationsPerHour, int refillBits, int refills, List<byte[][]> exempt)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static RateLimitsConfiguration load()
    {
        return new RateLimitsConfiguration(Configuration.getDouble("rate_limits.scale", 0.1, 100.0), Configuration.getInt("rate_limits.read_per_minute", 1, Integer.MAX_VALUE),
                Configuration.getInt("rate_limits.write_per_minute", 1, Integer.MAX_VALUE), Configuration.getInt("rate_limits.fanout_per_minute", 1, Integer.MAX_VALUE),
                Configuration.getInt("rate_limits.anonymous_per_minute", 1, Integer.MAX_VALUE), Configuration.getInt("rate_limits.peer_scale", 1, 100_000),
                Configuration.getInt("rate_limits.handshakes_per_minute", 1, Integer.MAX_VALUE),
                Configuration.getInt("rate_limits.anonymous_sessions_per_hour", 0, Integer.MAX_VALUE),
                Configuration.getInt("rate_limits.remote_sessions_per_minute", 0, Integer.MAX_VALUE),
                Configuration.getInt("rate_limits.registrations_per_hour", 0, Integer.MAX_VALUE),
                Configuration.getInt("rate_limits.refill_bits", 0, ProofOfWork.MAX_BITS),
                Configuration.getInt("rate_limits.refills", 1, ProtocolConstant.MAX_REFILLS.getInt()), networks("rate_limits.exempt_networks"));
    }

    /**
     * Reads a setting that lists IP networks, each an address with an optional prefix length.
     *
     * @param key The setting.
     * @return The parsed networks, where each item contains the base address bytes and the corresponding mask bytes.
     * @throws IllegalStateException If one is malformed.
     */
    static List<byte[][]> networks(String key)
    {
        List<byte[][]> parsed = new ArrayList<>();
        for(String network : Configuration.getList(key))
        {
            try
            {
                String[] parts = network.strip().split("/", 2);
                byte[] base = InetAddress.ofLiteral(parts[0]).getAddress();
                int bits = parts.length == 2 ? Integer.parseInt(parts[1]) : base.length * 8;
                if(bits < 0 || bits > base.length * 8)
                {
                    throw new IllegalArgumentException("The prefix length does not fit the address");
                }

                byte[] mask = new byte[base.length];
                for(int i = 0, remaining = bits; i < mask.length; i++, remaining -= 8)
                {
                    mask[i] = (byte) (remaining >= 8 ? 0xFF : remaining <= 0 ? 0 : (0xFF << (8 - remaining)) & 0xFF);
                }

                parsed.add(new byte[][]{base, mask});
            }
            catch(IllegalArgumentException e)
            {
                throw new IllegalStateException(key + " holds the malformed network " + network, e);
            }
        }

        return List.copyOf(parsed);
    }
}
