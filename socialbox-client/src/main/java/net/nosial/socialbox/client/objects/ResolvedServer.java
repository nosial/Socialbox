package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.objects.server.DnsRecord;
import net.nosial.socialbox.objects.server.ServerInfo;

/**
 * A server whose information was verified against its domain's DNS record.
 *
 * @param domain The domain.
 * @param record The DNS record.
 * @param information The verified server information.
 */
public record ResolvedServer(String domain, DnsRecord record, ServerInfo information)
{
}
