package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.interfaces.FileKey;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;

public final class KeyRing
{
    private final PeerAddress address;
    private volatile List<byte[]> secrets;
    private final TreeMap<Long, byte[]> archiveKeys;

    /**
     * Creates a key ring.
     *
     * @param address The account's origin, which its key derivations bind.
     * @param secrets The verified root secrets, oldest first; may be empty.
     */
    public KeyRing(PeerAddress address, List<byte[]> secrets)
    {
        this(address, secrets, null);
    }

    /**
     * Creates a key ring that also knows archive keys derived earlier (kept in the session file), so the account's
     * local archives open without the root secrets and without asking the server.
     *
     * @param address The account's origin, which its key derivations bind.
     * @param secrets The verified root secrets, oldest first; may be empty.
     * @param archiveKeys The archive keys derived earlier, oldest generation first; may be null or empty.
     */
    public KeyRing(PeerAddress address, List<byte[]> secrets, List<byte[]> archiveKeys)
    {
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
     */
    public synchronized void update(List<byte[]> secrets)
    {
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
     * Returns the account's encryption key pair of a generation, which is the key others seal mail to.
     *
     * @param generation The generation.
     * @return The key pair.
     * @throws SocialboxException If the ring does not hold the generation.
     */
    public KeyExchangeKeyPair encryptionKeyPair(long generation)
    {
        return SyncCryptography.encryptionKeyPair(this.address, generation, this.secret(generation));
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
     * Returns the key the account's local archives are locked under for a generation (PROTOCOL.md section 16.3).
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

    private byte[] secret(long generation)
    {
        List<byte[]> current = this.secrets;
        if(generation < 1 || generation > current.size() || current.get((int) (generation - 1)) == null)
        {
            throw new CryptographyException(String.format("This session does not hold the root secret of generation %d", generation));
        }

        return current.get((int) (generation - 1));
    }

    private static List<byte[]> copy(List<byte[]> secrets)
    {
        List<byte[]> copy = new ArrayList<>(secrets.size());
        secrets.forEach(secret -> copy.add(secret == null ? null : secret.clone()));
        // A void generation (stepped over by the account key) has no secret, so its place stays null
        return Collections.unmodifiableList(copy);
    }
}
