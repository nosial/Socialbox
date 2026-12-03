package net.nosial.socialbox.client.classes.stores;

import net.nosial.socialbox.client.interfaces.HostKeyStoreInterface;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class MemoryHostKeyStore implements HostKeyStoreInterface
{
    private final Map<String, List<HostKeyFingerprint>> pins;

    /**
     * Creates an empty store.
     */
    public MemoryHostKeyStore()
    {
        this.pins = new ConcurrentHashMap<>();
    }

    @Override
    public List<HostKeyFingerprint> getPinnedKeys(String domain)
    {
        return this.pins.getOrDefault(domain, List.of());
    }

    @Override
    public void setPinnedKeys(String domain, List<HostKeyFingerprint> keys)
    {
        this.pins.put(domain, List.copyOf(keys));
    }
}
