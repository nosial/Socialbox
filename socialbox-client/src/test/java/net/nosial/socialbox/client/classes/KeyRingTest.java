package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.interfaces.FileKey;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class KeyRingTest
{
    private static final PeerAddress ADDRESS = PeerAddress.parse("alice@coffee.com");
    private static byte[] key(FileKey key)
    {
        return ((FileKey.Secret) key).key();
    }

    @Test
    public void testGenerations()
    {
        List<byte[]> secrets = List.of(Cryptography.randomBytes(32), Cryptography.randomBytes(32));
        KeyRing ring = new KeyRing(ADDRESS, secrets);
        assertEquals(2, ring.getGeneration());
        assertFalse(Arrays.equals(ring.syncKey(1), ring.syncKey(2)));
        assertThrows(CryptographyException.class, () -> ring.syncKey(0));
        assertThrows(CryptographyException.class, () -> ring.syncKey(3));
        assertNull(ring.deliverySecret(-1));
        assertThrows(CryptographyException.class, () -> new KeyRing(ADDRESS, List.of()).indexKey());

        ring.update(secrets.subList(0, 1), null);
        assertEquals(2, ring.getGeneration());
        List<byte[]> more = new ArrayList<>(secrets);
        more.add(Cryptography.randomBytes(32));
        ring.update(more, null);
        assertEquals(3, ring.getGeneration());
    }

    @Test
    public void testVaultsAreForgotten()
    {
        byte[] first = Cryptography.randomBytes(32);
        byte[] second = Cryptography.randomBytes(32);
        List<byte[]> secrets = List.of(Cryptography.randomBytes(32), Cryptography.randomBytes(32));
        KeyRing ring = new KeyRing(ADDRESS, secrets.subList(0, 1), null, Map.of(1L, first));
        ring.update(secrets, second);
        assertEquals(List.of(1L), ring.olderVaults());
        assertArrayEquals(SyncCryptography.keepKey(ADDRESS, 1, first), ring.keepKey(1));
        assertArrayEquals(SyncCryptography.deliverySecret(ADDRESS, 2, second), ring.deliverySecret(2));

        ring.forgetOlderVaults();
        assertTrue(ring.hasVault(2));
        assertFalse(ring.hasVault(1));
        // Only a bot's root secrets derive its vault secrets
        assertFalse(Arrays.equals(SyncCryptography.keepKey(ADDRESS, 1, first), ring.keepKey(1)));
        SyncCryptography.Secrets chained = SyncCryptography.Secrets.chained(ADDRESS, 1);
        KeyRing bot = new KeyRing(ADDRESS, List.of(chained.root()));
        assertArrayEquals(SyncCryptography.keepKey(ADDRESS, 1, chained.vault()), bot.keepKey(1));
    }

    @Test
    public void testKeysAreBoundToTheAccount()
    {
        List<byte[]> secrets = List.of(Cryptography.randomBytes(32));
        KeyRing alice = new KeyRing(ADDRESS, secrets);
        KeyRing bob = new KeyRing(PeerAddress.parse("bob@coffee.com"), secrets);
        assertFalse(Arrays.equals(alice.syncKey(1), bob.syncKey(1)));
        assertFalse(Arrays.equals(key(alice.archiveKey(1)), key(bob.archiveKey(1))));
    }

    @Test
    public void testCopies()
    {
        byte[] secret = Cryptography.randomBytes(32);
        byte[] original = secret.clone();
        KeyRing ring = new KeyRing(ADDRESS, List.of(secret));
        byte[] syncKey = ring.syncKey(1);
        secret[0] ^= 1;
        ring.getSecrets().getFirst()[1] ^= 1;
        assertArrayEquals(original, ring.getSecrets().getFirst());
        assertArrayEquals(syncKey, ring.syncKey(1));
    }

    @Test
    public void testArchiveKeys()
    {
        KeyRing full = new KeyRing(ADDRESS, List.of(Cryptography.randomBytes(32), Cryptography.randomBytes(32)));
        List<byte[]> exported = full.getArchiveKeys();
        assertEquals(2, exported.size());
        assertArrayEquals(key(full.archiveKey(2)), key(full.newestArchiveKey()));

        KeyRing restored = new KeyRing(ADDRESS, List.of(), Arrays.asList(null, exported.get(1)), null);
        assertEquals(2, restored.getArchiveGeneration());
        assertArrayEquals(key(full.archiveKey(2)), key(restored.archiveKey(2)));
        assertThrows(CryptographyException.class, () -> restored.archiveKey(1));
        assertThrows(CryptographyException.class, () -> restored.archiveKey(3));

        assertArrayEquals(key(full.archiveKey(2)), key(restored.archiveKeyFor(List.of("password", "archive:x", "archive:1", "archive:2"))));
        assertNull(restored.archiveKeyFor(List.of("archive:1", "archive:-5", "other:2")));
        assertNull(new KeyRing(ADDRESS, List.of()).newestArchiveKey());
    }
}
