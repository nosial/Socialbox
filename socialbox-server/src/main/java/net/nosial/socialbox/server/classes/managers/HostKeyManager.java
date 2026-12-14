package net.nosial.socialbox.server.classes.managers;

import com.github.benmanes.caffeine.cache.Cache;
import net.nosial.socialbox.client.interfaces.HostKeyStoreInterface;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.server.classes.Caches;
import net.nosial.socialbox.server.classes.DatabaseConnection;

import java.util.List;

public final class HostKeyManager implements HostKeyStoreInterface
{
    private final Cache<String, List<HostKeyFingerprint>> cache;

    /**
     * Creates the store.
     */
    public HostKeyManager()
    {
        this.cache = Caches.create();
    }

    @Override
    public List<HostKeyFingerprint> getPinnedKeys(String domain)
    {
        return this.cache.get(domain, key -> DatabaseConnection.query("SELECT fingerprint, expires FROM host_keys WHERE domain=? ORDER BY pinned",
                resultSet -> new HostKeyFingerprint(resultSet.getBytes("fingerprint"), resultSet.getLong("expires")), domain));
    }

    @Override
    public void setPinnedKeys(String domain, List<HostKeyFingerprint> keys)
    {
        long now = System.currentTimeMillis();
        DatabaseConnection.transaction(() ->
        {
            DatabaseConnection.update("DELETE FROM host_keys WHERE domain=?", domain);
            DatabaseConnection.batch("INSERT INTO host_keys (domain, fingerprint, expires, pinned) VALUES (?, ?, ?, ?)",
                    keys.stream().map(key -> new Object[]{domain, key.fingerprint(), key.expires(), now}).toList());
        });
        this.cache.put(domain, List.copyOf(keys));
    }
}
