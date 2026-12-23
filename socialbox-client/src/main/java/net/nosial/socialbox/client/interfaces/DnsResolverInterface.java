package net.nosial.socialbox.client.interfaces;

import net.nosial.socialbox.client.objects.DnsAnswer;
import net.nosial.socialbox.client.enums.DnsSecurity;
import net.nosial.socialbox.exceptions.SocialboxException;

import java.util.List;

public interface DnsResolverInterface
{
    /**
     * Returns the TXT records of a name, each with its strings concatenated.
     *
     * @param name The DNS name.
     * @return The TXT records, empty if the name has none.
     * @throws SocialboxException If the lookup fails.
     */
    List<String> resolveTxt(String name);

    /**
     * Returns the TXT records of a name with what DNSSEC says about them. It takes several lookups, so it is asked only for a
     * domain nothing is pinned for.
     *
     * @param name The DNS name.
     * @return The records, unchecked unless the resolver validates.
     * @throws SocialboxException If the lookup fails.
     */
    default DnsAnswer resolveSigned(String name)
    {
        return new DnsAnswer(this.resolveTxt(name), DnsSecurity.UNCHECKED);
    }
}
