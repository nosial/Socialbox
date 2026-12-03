package net.nosial.socialbox.client.interfaces;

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
}
