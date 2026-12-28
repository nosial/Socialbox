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

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

public final class OutboundGuard
{
    private static final List<Network> RESERVED = Stream.of(new Object[][]{
            {"0.0.0.0", 8}, {"10.0.0.0", 8}, {"100.64.0.0", 10}, {"127.0.0.0", 8}, {"169.254.0.0", 16},
            {"172.16.0.0", 12}, {"192.0.0.0", 24}, {"192.0.2.0", 24}, {"192.88.99.0", 24}, {"192.168.0.0", 16},
            {"198.18.0.0", 15}, {"198.51.100.0", 24}, {"203.0.113.0", 24}, {"224.0.0.0", 4}, {"240.0.0.0", 4},
            {"::", 128}, {"::1", 128}, {"64:ff9b:1::", 48}, {"100::", 64}, {"2001::", 23}, {"2001:db8::", 32},
            {"2002::", 16}, {"fc00::", 7}, {"fe80::", 10}, {"fec0::", 10}, {"ff00::", 8}
    }).map(network -> new Network(InetAddress.ofLiteral((String) network[0]).getAddress(), (int) network[1])).toList();
    private static final byte[] ZEROS = new byte[10];
    private static final byte[] NAT64 = {0, 0x64, (byte) 0xff, (byte) 0x9b, 0, 0, 0, 0, 0, 0, 0, 0};

    private static volatile Set<String> allowed;


    /**
     * Turns the resolution-time check on, unless {@code federation.allow_private_addresses} is set. Call once the
     * configuration is loaded and before any outbound connection.
     */
    public static void enable()
    {
        if(Configuration.getFederationConfiguration().allowPrivateAddresses())
        {
            return;
        }

        String nameserver = Configuration.getDnsConfiguration().server();
        String nameserverHost = nameserver == null || nameserver.indexOf(':') != nameserver.lastIndexOf(':') ? "" : nameserver.split(":", 2)[0];
        allowed = Set.copyOf(List.of("localhost", lower(Configuration.getDatabaseConfiguration().host()), lower(nameserverHost)));
    }

    /**
     * Returns whether the resolver must drop internal answers for a name.
     *
     * @param host The name being resolved.
     * @return False while the guard is off and for the server's own infrastructure.
     */
    static boolean isGuarded(String host)
    {
        Set<String> current = allowed;
        return current != null && !current.contains(lower(host));
    }

    /**
     * Requires every address of a host to be a public unicast address.
     *
     * @param host The host name or address literal.
     * @throws SocialboxException With FORBIDDEN if an address is internal, RESOLUTION_FAILED if the host does not resolve.
     */
    public static void requirePublic(String host)
    {
        if(Configuration.getFederationConfiguration().allowPrivateAddresses())
        {
            return;
        }

        InetAddress[] addresses;
        try
        {
            addresses = InetAddress.getAllByName(host);
        }
        catch(UnknownHostException e)
        {
            throw new SocialboxException(StandardError.RESOLUTION_FAILED, String.format("%s does not resolve", host));
        }

        for(InetAddress address : addresses)
        {
            if(!isPublic(address))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, String.format("%s resolves to an internal address", host));
            }
        }
    }

    /**
     * Returns whether an address is a public unicast address. IPv4 addresses carried inside IPv6 (mapped,
     * compatible, NAT64) are judged by the IPv4 address they carry.
     *
     * @param address The address.
     * @return False for any special-use address: loopback, private, link-local, multicast, carrier-grade NAT,
     *         documentation, benchmarking, reserved, unique local, 6to4 and Teredo among them.
     */
    public static boolean isPublic(InetAddress address)
    {
        byte[] bytes = address.getAddress();
        if(bytes.length == 16)
        {
            boolean zeros = Arrays.equals(bytes, 0, 10, ZEROS, 0, 10);
            boolean mapped = zeros && (bytes[10] & bytes[11] & 0xff) == 0xff;
            boolean compatible = zeros && (bytes[10] | bytes[11]) == 0;
            if(mapped || compatible || Arrays.equals(bytes, 0, 12, NAT64, 0, 12))
            {
                bytes = Arrays.copyOfRange(bytes, 12, 16);
            }
        }

        for(Network network : RESERVED)
        {
            if(network.contains(bytes))
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns whether an address is a private or otherwise special-use address.
     *
     * @param value The address literal.
     * @return True if it is.
     */
    private static String lower(String value)
    {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    /**
     * A network, as its base address and prefix length.
     *
     * @param base The base address.
     * @param bits The prefix length in bits.
     */
    private record Network(byte[] base, int bits)
    {
        boolean contains(byte[] address)
        {
            if(this.base.length != address.length)
            {
                return false;
            }

            for(int i = 0, remaining = this.bits; remaining > 0; i++, remaining -= 8)
            {
                int mask = remaining >= 8 ? 0xff : (0xff << (8 - remaining)) & 0xff;
                if(((this.base[i] ^ address[i]) & mask) != 0)
                {
                    return false;
                }
            }

            return true;
        }
    }
}
