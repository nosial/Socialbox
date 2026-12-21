package net.nosial.socialbox.files;

import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.server.HostKeyFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class HostKeyFileTest
{
    @Test
    public void testRoundTrip(@TempDir Path directory) throws IOException
    {
        SigningKeyPair keyPair = SigningKeyPair.generate();
        HostKeyFile file = HostKeyFile.of("example.com", keyPair);
        Path path = directory.resolve("host.sbkey");
        file.save(path, "a password");
        HostKeyFile loaded = HostKeyFile.load(path, "a password");
        assertEquals(file, loaded);
        assertEquals("host@example.com", loaded.address().toString());
        assertEquals(keyPair.publicKey(), loaded.hostKeyPair().publicKey());
        assertCryptography(() -> HostKeyFile.load(path, "another"));

        file.save(path, null);
        assertEquals(file, HostKeyFile.load(path, null));
        byte[] bytes = Files.readAllBytes(path);
        assertThrows(IllegalArgumentException.class, () -> AuthKeyFile.decode(bytes, AuthKeyFile.BOT, HostKeyFile.class, null));
    }
}
