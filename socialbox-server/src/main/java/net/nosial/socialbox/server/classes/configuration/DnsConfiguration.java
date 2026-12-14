package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

import java.util.Map;

/**
 * The {@code dns} section.
 *
 * @param server The nameserver ({@code host[:port]}) used to resolve other domains, empty for the system's.
 * @param mocks Records used instead of DNS for the given domains (testing only).
 */
public record DnsConfiguration(String server, Map<String, String> mocks)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static DnsConfiguration load()
    {
        return new DnsConfiguration(Configuration.getString("dns.server"), Configuration.getDnsMocks());
    }
}
