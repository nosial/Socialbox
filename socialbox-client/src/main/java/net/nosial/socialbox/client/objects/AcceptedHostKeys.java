package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.objects.server.HostKeyFingerprint;

import java.util.List;

/**
 * The new host keys the user accepted for a domain whose server started over, one record of the sealed
 * {@code core.host_keys} collection, so the user's other devices do not ask again (core section 4.4).
 *
 * @param keys The keys' fingerprints.
 * @param accepted When the user accepted them (ms). What the account followed at the domain before then is gone.
 */
public record AcceptedHostKeys(List<HostKeyFingerprint> keys, long accepted)
{
    /**
     * Copies the keys.
     */
    public AcceptedHostKeys
    {
        keys = keys == null ? List.of() : List.copyOf(keys);
    }
}
