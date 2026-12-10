package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.client.classes.stores.FileHostKeyStore;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FileHostKeyStoreTest
{
    @TempDir
    Path directory;

    @Test
    public void testPinsPersist()
    {
        Path path = this.directory.resolve("pins").resolve("known_hosts.json");
        TypedKey coffee = SigningKeyPair.generate().publicKey();
        TypedKey teapot = SigningKeyPair.generate().publicKey();

        FileHostKeyStore store = new FileHostKeyStore(path);
        assertTrue(store.getPinnedKeys("coffee.com").isEmpty());
        store.setPinnedKeys("coffee.com", List.of(new HostKeyFingerprint(coffee.fingerprint(), 1_900_000_000_000L)));
        store.setPinnedKeys("teapot.com", List.of(new HostKeyFingerprint(teapot.fingerprint(), 0)));

        FileHostKeyStore reopened = new FileHostKeyStore(path);
        List<HostKeyFingerprint> pins = reopened.getPinnedKeys("coffee.com");
        assertEquals(1, pins.size());
        assertTrue(pins.getFirst().matches(coffee));
        assertFalse(pins.getFirst().matches(teapot));
        assertEquals(1_900_000_000_000L, pins.getFirst().expires());
        assertTrue(reopened.getPinnedKeys("teapot.com").getFirst().matches(teapot));
        assertTrue(reopened.getPinnedKeys("mallory.com").isEmpty());
    }

    @Test
    public void testReplace()
    {
        Path path = this.directory.resolve("known_hosts.json");
        TypedKey old = SigningKeyPair.generate().publicKey();
        TypedKey rotated = SigningKeyPair.generate().publicKey();
        FileHostKeyStore store = new FileHostKeyStore(path);
        store.setPinnedKeys("coffee.com", List.of(new HostKeyFingerprint(old.fingerprint(), 0)));
        store.setPinnedKeys("coffee.com", List.of(new HostKeyFingerprint(rotated.fingerprint(), 0)));

        List<HostKeyFingerprint> pins = new FileHostKeyStore(path).getPinnedKeys("coffee.com");
        assertEquals(1, pins.size());
        assertTrue(pins.getFirst().matches(rotated));
    }

    @Test
    public void testDamagedFileFailsClosed() throws IOException
    {
        Path garbage = this.directory.resolve("garbage.json");
        Files.writeString(garbage, "{\"coffee.com\": [", StandardCharsets.UTF_8);
        assertThrows(RuntimeException.class, () -> new FileHostKeyStore(garbage));

        Path malformed = this.directory.resolve("malformed.json");
        Files.writeString(malformed, "{\"coffee.com\": [\"not-a-fingerprint/0\"]}", StandardCharsets.UTF_8);
        assertThrows(RuntimeException.class, () -> new FileHostKeyStore(malformed));
    }
}
