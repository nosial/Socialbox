package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.objects.server.HostKeyFingerprint;

import java.util.List;

/**
 * The host keys of another domain, for an administrator deciding whether to accept new ones.
 *
 * @param domain The domain.
 * @param known The keys the server knows for it, empty if it never met the domain.
 * @param published The keys its DNS record publishes now.
 */
public record ManagementHostKeys(String domain, List<HostKeyFingerprint> known, List<HostKeyFingerprint> published)
{
}
