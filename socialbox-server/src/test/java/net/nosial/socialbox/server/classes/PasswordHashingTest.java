package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PasswordHashingTest
{
    @BeforeEach
    public void configure(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, """
                transport:
                  admission_wait: 100
                """);
        Configuration.initialize(file);
    }

    @AfterEach
    public void reset()
    {
        Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
    }

    @Test
    public void testVerify()
    {
        byte[] authenticator = Cryptography.randomBytes(32);
        String encoded = PasswordHashing.hash(authenticator);
        assertTrue(PasswordHashing.verify(authenticator, encoded));
        assertFalse(PasswordHashing.verify(Cryptography.randomBytes(32), encoded));
        assertFalse(PasswordHashing.verify(authenticator, "$argon2id$v=19$m=x$salt$hash"));
        assertEquals(PasswordHashing.MAX_HASHES, PasswordHashing.SLOTS.availablePermits());
    }

    @Test
    public void testBusyIsNotAWrongPassword()
    {
        byte[] authenticator = Cryptography.randomBytes(32);
        String encoded = PasswordHashing.hash(authenticator);
        PasswordHashing.SLOTS.acquireUninterruptibly(PasswordHashing.MAX_HASHES);
        try
        {
            SocialboxException busy = assertThrows(SocialboxException.class, () -> PasswordHashing.verify(authenticator, encoded));
            assertEquals(StandardError.SERVER_UNAVAILABLE, busy.getError());
            assertTrue(busy.getRetryAfter() != null && busy.getRetryAfter() > 0);
        }
        finally
        {
            PasswordHashing.SLOTS.release(PasswordHashing.MAX_HASHES);
        }

        assertTrue(PasswordHashing.verify(authenticator, encoded));
    }
}
