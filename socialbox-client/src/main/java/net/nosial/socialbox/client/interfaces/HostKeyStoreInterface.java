package net.nosial.socialbox.client.interfaces;

import net.nosial.socialbox.objects.server.HostKeyFingerprint;

import java.util.List;

public interface HostKeyStoreInterface
{
    /**
     * Returns the keys pinned for a domain.
     *
     * @param domain The domain.
     * @return The pinned keys, empty if the domain was never seen.
     */
    List<HostKeyFingerprint> getPinnedKeys(String domain);

    /**
     * Replaces the keys pinned for a domain.
     *
     * @param domain The domain.
     * @param keys The pinned keys.
     */
    void setPinnedKeys(String domain, List<HostKeyFingerprint> keys);
}
