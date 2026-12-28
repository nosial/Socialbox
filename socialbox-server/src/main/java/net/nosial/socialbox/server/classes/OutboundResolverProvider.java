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

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolverProvider;
import java.util.List;
import java.util.stream.Stream;

public final class OutboundResolverProvider extends InetAddressResolverProvider
{
    @Override
    public InetAddressResolver get(InetAddressResolverProvider.Configuration configuration)
    {
        InetAddressResolver builtin = configuration.builtinResolver();
        return new InetAddressResolver()
        {
            @Override
            public Stream<InetAddress> lookupByName(String host, LookupPolicy lookupPolicy) throws UnknownHostException
            {
                Stream<InetAddress> answers = builtin.lookupByName(host, lookupPolicy);
                if(!OutboundGuard.isGuarded(host))
                {
                    return answers;
                }

                List<InetAddress> allowed = answers.filter(OutboundGuard::isPublic).toList();
                if(allowed.isEmpty())
                {
                    throw new UnknownHostException(host + " resolves to internal addresses only");
                }

                return allowed.stream();
            }

            @Override
            public String lookupByAddress(byte[] address) throws UnknownHostException
            {
                return builtin.lookupByAddress(address);
            }
        };
    }

    @Override
    public String name()
    {
        return "socialbox-outbound-guard";
    }
}
