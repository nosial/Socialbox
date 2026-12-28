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

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.interfaces.FileKey;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentSkipListMap;

public final class KeyRing
{
    private final PeerAddress address;
    private volatile List<byte[]> secrets;
    private final TreeMap<Long, byte[]> archiveKeys;
    private final NavigableMap<Long, byte[]> vaults;

    /**
     * Creates a key ring.
     *
     * @param address The account's origin, which its key derivations bind.
     * @param secrets The verified root secrets, oldest first; may be empty.
     */
    public KeyRing(PeerAddress address, List<byte[]> secrets)
    {
        this(address, secrets, null, null);
    }

    /**
     * Creates a key ring that also knows archive keys derived earlier (kept in the session file), so the account's
     * local archives open without the root secrets and without asking the server.
     *
     * @param address The account's origin, which its key derivations bind.
     * @param secrets The verified root secrets, oldest first; may be empty.
     * @param archiveKeys The archive keys derived earlier, oldest generation first; may be null or empty.
     * @param vaults The vault secrets by generation, may be null.
     */
    public KeyRing(PeerAddress address, List<byte[]> secrets, List<byte[]> archiveKeys, Map<Long, byte[]> vaults)
    {
        this.vaults = new ConcurrentSkipListMap<>();
        if(vaults != null)
        {
            vaults.forEach((generation, vault) -> this.vaults.put(generation, vault.clone()));
        }

        this.address = address;
        this.secrets = copy(secrets == null ? List.of() : secrets);
        this.archiveKeys = new TreeMap<>();
        if(archiveKeys != null)
        {
            for(int i = 0; i < archiveKeys.size(); i++)
            {
                if(archiveKeys.get(i) != null)
                {
                    this.archiveKeys.put(i + 1L, archiveKeys.get(i).clone());
                }
            }
        }
    }

    /**
     * Replaces the secrets with a longer verified list (a newer generation); shorter lists are ignored.
     *
     * @param secrets The verified root secrets, oldest first.
     * @param vault The vault secret of the newest of them, null if not known. Those of older generations stay until
     *              {@link #forgetOlderVaults()}.
     */
    public synchronized void update(List<byte[]> secrets, byte[] vault)
    {
        if(vault != null)
        {
            this.vaults.put((long) secrets.size(), vault.clone());
        }

        if(secrets.size() > this.secrets.size())
        {
            this.secrets = copy(secrets);
        }
    }

    /**
     * Returns the newest generation this ring holds.
     *
     * @return The generation, 0 if empty.
     */
    public long getGeneration()
    {
        return this.secrets.size();
    }

    /**
     * Returns a copy of the secrets.
     *
     * @return The secrets, oldest first.
     */
    public List<byte[]> getSecrets()
    {
        return copy(this.secrets);
    }

    /**
     * Returns the sync key of a generation.
     *
     * @param generation The generation.
     * @return The key.
     * @throws SocialboxException If the ring does not hold the generation.
     */
    public byte[] syncKey(long generation)
    {
        return SyncCryptography.syncKey(this.address, generation, this.secret(generation));
    }

    /**
     * Returns the vault secret of a generation. An older one is held only until what it seals was sealed again, except for a
     * bot, whose root secrets derive them.
     *
     * @param generation The generation.
     * @return The vault secret, null if this ring does not hold it. For an older generation it may be one that opens nothing.
     */
    private byte[] vault(long generation)
    {
        byte[] vault = this.vaults.get(generation);
        if(vault != null)
        {
            return vault;
        }

        List<byte[]> current = this.secrets;
        byte[] root = generation < 1 || generation > current.size() ? null : current.get((int) (generation - 1));
        return root == null ? null : SyncCryptography.chainedVault(this.address, generation, root);
    }

    /**
     * Returns whether this ring holds the vault secret of a generation.
     *
     * @param generation The generation.
     * @return True if it does.
     */
    public boolean hasVault(long generation)
    {
        return this.vaults.containsKey(generation);
    }

    /**
     * Returns a copy of the vault secrets held.
     *
     * @return The vault secrets by generation.
     */
    public Map<Long, byte[]> getVaults()
    {
        Map<Long, byte[]> copy = new TreeMap<>();
        this.vaults.forEach((generation, vault) -> copy.put(generation, vault.clone()));
        return copy;
    }

    /**
     * Returns the generations older than the newest whose vault secrets this ring still holds.
     *
     * @return The generations.
     */
    public List<Long> olderVaults()
    {
        return List.copyOf(this.vaults.headMap(this.getGeneration(), false).keySet());
    }

    /**
     * Deletes the vault secrets of every generation but the newest.
     */
    public void forgetOlderVaults()
    {
        this.vaults.headMap(this.getGeneration(), false).clear();
    }

    /**
     * Returns the keep key of a generation.
     *
     * @param generation The generation.
     * @return The key, null if this ring does not hold it.
     */
    public byte[] keepKey(long generation)
    {
        byte[] vault = this.vault(generation);
        return vault == null ? null : SyncCryptography.keepKey(this.address, generation, vault);
    }

    /**
     * Returns the seed of the account's encryption key pair of a generation, which is the key others seal mail to.
     *
     * @param generation The generation.
     * @return The seed, null if this ring does not hold it.
     */
    public byte[] deliverySecret(long generation)
    {
        byte[] vault = this.vault(generation);
        return vault == null ? null : SyncCryptography.deliverySecret(this.address, generation, vault);
    }

    /**
     * Returns the index key, derived from the first generation.
     *
     * @return The key.
     * @throws SocialboxException If the ring is empty.
     */
    public byte[] indexKey()
    {
        return SyncCryptography.indexKey(this.address, this.secret(1));
    }

    /**
     * Returns the key a generation sums collections up with.
     *
     * @param generation The generation.
     * @return The key.
     * @throws SocialboxException If the ring does not hold the generation.
     */
    public byte[] digestKey(long generation)
    {
        return SyncCryptography.digestKey(this.address, generation, this.secret(generation));
    }

    /**
     * Returns the key the account's local archives are locked under for a generation.
     * Every device of the account derives the same key from the root secret its key box gives it, so archives stay
     * readable after a device or session is lost, and archives of older generations stay readable after rotations.
     *
     * @param generation The generation.
     * @return The archive lock.
     * @throws SocialboxException If the ring does not hold the generation.
     */
    public FileKey archiveKey(long generation)
    {
        return FileKey.secret("archive:" + generation, this.archiveKeyBytes(generation));
    }

    /**
     * Returns the newest generation whose archive key this ring knows, from a root secret or kept from earlier.
     *
     * @return The generation, 0 if none.
     */
    public synchronized long getArchiveGeneration()
    {
        long kept = this.archiveKeys.isEmpty() ? 0 : this.archiveKeys.lastKey();
        return Math.max(this.getGeneration(), kept);
    }

    /**
     * Returns the archive key of the newest generation this ring knows, which is the lock new archive parts get. It
     * needs no server, so archives keep working offline and after this session was left out of a newer generation
     * (those parts stay readable by every device of the account holding that generation).
     *
     * @return The key, or null if the ring knows no archive key.
     */
    public FileKey newestArchiveKey()
    {
        long generation = this.getArchiveGeneration();
        return generation < 1 ? null : this.archiveKey(generation);
    }

    /**
     * Returns the archive keys of every generation this ring knows, oldest first, for keeping beside the session (they
     * open only the account's local archives, never its sync data or mail). A generation the ring does not know is
     * null.
     *
     * @return The keys.
     */
    public List<byte[]> getArchiveKeys()
    {
        long newest = this.getArchiveGeneration();
        List<byte[]> keys = new ArrayList<>();
        for(long generation = 1; generation <= newest; generation++)
        {
            keys.add(this.knowsArchiveKey(generation) ? this.archiveKeyBytes(generation) : null);
        }

        return keys;
    }

    /**
     * Checks whether the key ring knows the archive key for a specific generation. A generation's archive key
     * is considered known if it exists either in the list of derived secrets or in the archive keys map.
     *
     * @param generation The generation to check. Must be between 1 and the newest generation this ring holds.
     * @return {@code true} if the archive key for the specified generation is known, otherwise {@code false}.
     */
    private synchronized boolean knowsArchiveKey(long generation)
    {
        return (generation >= 1 && generation <= this.getGeneration() && this.secrets.get((int) (generation - 1)) != null) ||
                this.archiveKeys.containsKey(generation);
    }

    /**
     * Retrieves or derives the archive key bytes for a specific generation. If the key for the specified
     * generation is already available in the internal cache, it returns a copy. Otherwise, it derives the
     * key using the corresponding secret and stores it in the cache for future retrievals.
     *
     * @param generation The generation for which the archive key bytes are requested. Must be between 1
     *                   and the newest generation this ring holds (inclusive).
     * @return The archive key bytes for the specified generation.
     * @throws CryptographyException If the key for the specified generation is not available and cannot be derived.
     */
    private synchronized byte[] archiveKeyBytes(long generation)
    {
        if(generation >= 1 && generation <= this.getGeneration() && this.secrets.get((int) (generation - 1)) != null)
        {
            byte[] context = LpWriter.label(DomainLabel.ARCHIVE_KEY).str(this.address.toString()).integer(generation).toByteArray();
            byte[] derived = Cryptography.deriveKey(DomainLabel.ARCHIVE_KEY, context, this.secret(generation));
            this.archiveKeys.put(generation, derived.clone());
            return derived;
        }

        byte[] kept = this.archiveKeys.get(generation);
        if(kept == null)
        {
            throw new CryptographyException(String.format("This session does not hold the archive key of generation %d", generation));
        }

        return kept.clone();
    }

    /**
     * Returns the archive key a file locked by one of this account's archive keys needs.
     *
     * @param ids The ids of the secret keys locking the file.
     * @return The key, or null if none is one this ring holds.
     */
    public FileKey archiveKeyFor(List<String> ids)
    {
        for(String id : ids)
        {
            if(id.startsWith("archive:"))
            {
                try
                {
                    long generation = Long.parseLong(id.substring("archive:".length()));
                    if(this.knowsArchiveKey(generation))
                    {
                        return this.archiveKey(generation);
                    }
                }
                catch(NumberFormatException ignored)
                {
                    // Not one of ours
                }
            }
        }

        return null;
    }

    /**
     * Returns the root secret of a generation, which is the key others seal sync data to. It is never null for a generation this ring holds.
     *
     * @param generation The generation.
     * @return The secret.
     * @throws SocialboxException If the ring does not hold the generation.
     */
    private byte[] secret(long generation)
    {
        List<byte[]> current = this.secrets;
        if(generation < 1 || generation > current.size() || current.get((int) (generation - 1)) == null)
        {
            throw new CryptographyException(String.format("This session does not hold the root secret of generation %d", generation));
        }

        return current.get((int) (generation - 1));
    }

    /**
     * Returns a copy of a list of secrets.
     *
     * @param secrets The secrets.
     * @return The copy.
     */
    private static List<byte[]> copy(List<byte[]> secrets)
    {
        List<byte[]> copy = new ArrayList<>(secrets.size());
        secrets.forEach(secret -> copy.add(secret == null ? null : secret.clone()));
        // A void generation (stepped over by the account key) has no secret, so its place stays null
        return Collections.unmodifiableList(copy);
    }
}
