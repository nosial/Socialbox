package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * The {@code rate_limits} section, which holds the budgets of the call classes, the factor every limit is multiplied
 * by, and the networks that are exempt or are this server's reverse proxies. Like every section it is loaded again
 * when the configuration is.
 *
 * @param scale The factor every rate limit is multiplied by, between 0.1 and 100.
 * @param readPerMinute Reads per session and minute.
 * @param writePerMinute Writes per account and minute.
 * @param fanoutPerMinute Recipients reached per account and minute.
 * @param anonymousPerMinute Calls per anonymous network and minute.
 * @param peerScale How many times a network's budget an attested peer domain's users share, between 1 and 100,000.
 * @param exempt The exempt networks, each a base address and its mask.
 * @param trustedProxies This server's reverse proxies, each a base address and its mask.
 */
public record RateLimitsConfiguration(double scale, int readPerMinute, int writePerMinute, int fanoutPerMinute, int anonymousPerMinute,
                                      int peerScale, List<byte[][]> exempt, List<byte[][]> trustedProxies)
{
    private static final Logger log = LoggerFactory.getLogger(RateLimitsConfiguration.class);

    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static RateLimitsConfiguration load()
    {
        return new RateLimitsConfiguration(scale(Configuration.getString("rate_limits.scale")), Math.max(1, Configuration.getInt("rate_limits.read_per_minute")),
                Math.max(1, Configuration.getInt("rate_limits.write_per_minute")), Math.max(1, Configuration.getInt("rate_limits.fanout_per_minute")),
                Math.max(1, Configuration.getInt("rate_limits.anonymous_per_minute")), Math.clamp(Configuration.getInt("rate_limits.peer_scale"), 1, 100_000),
                networks("rate_limits.exempt_networks", Configuration.getList("rate_limits.exempt_networks")),
                networks("rate_limits.trusted_proxies", Configuration.getList("rate_limits.trusted_proxies")));
    }

    /**
     * Parses a rate-limit scale value and clamps it to the allowed range.
     *
     * @param value The configured scale value.
     * @return The parsed scale, clamped from 0.1 to 100.0, or 1.0 when the value is missing or not a number.
     */
    private static double scale(String value)
    {
        try
        {
            return Math.clamp(Double.parseDouble(value.strip()), 0.1, 100.0);
        }
        catch(NumberFormatException | NullPointerException e)
        {
            log.warn("rate_limits.scale is not a number ({}); using 1.0", value);
            return 1.0;
        }
    }

    /**
     * Parses configured IP networks into address and mask byte arrays, ignoring malformed entries.
     *
     * @param key The configuration key used in warning messages for malformed entries.
     * @param entries The network entries to parse, each as an IP address with an optional CIDR prefix length.
     * @return The parsed networks, where each item contains the base address bytes and the corresponding mask bytes.
     */
    private static List<byte[][]> networks(String key, List<String> entries)
    {
        List<byte[][]> parsed = new ArrayList<>();
        for(String network : entries)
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
                log.warn("Ignoring the malformed network {} in {}: {}", network, key, e.getMessage());
            }
        }

        return List.copyOf(parsed);
    }
}
