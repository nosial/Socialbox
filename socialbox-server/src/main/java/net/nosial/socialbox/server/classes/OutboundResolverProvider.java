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
