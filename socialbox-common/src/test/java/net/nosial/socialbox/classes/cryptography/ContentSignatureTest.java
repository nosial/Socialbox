package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ContentSignatureTest
{
    private static final PeerAddress AUTHOR = PeerAddress.parse("alice@coffee.com");
    private static final byte[] CONTENT = "The quarterly report".getBytes(StandardCharsets.UTF_8);
    private static final long TIME = 1_700_000_000_000L;

    @Test
    public void testBinding()
    {
        SigningKeyPair key = SigningKeyPair.generate();
        byte[] signature = ContentSignature.sign(AUTHOR, key, CONTENT, TIME);
        byte[] hash = Cryptography.hash(CONTENT);

        assertTrue(Cryptography.verify(key.publicKey(), ContentSignature.input(AUTHOR, hash, TIME, key.publicKey()), signature));
        assertFalse(Cryptography.verify(key.publicKey(), ContentSignature.input(PeerAddress.parse("mallory@coffee.com"), hash, TIME, key.publicKey()), signature));
        assertFalse(Cryptography.verify(key.publicKey(), ContentSignature.input(AUTHOR, Cryptography.hash("Another report".getBytes(StandardCharsets.UTF_8)), TIME, key.publicKey()), signature));
        assertFalse(Cryptography.verify(key.publicKey(), ContentSignature.input(AUTHOR, hash, TIME + 1, key.publicKey()), signature));

        // Another key can neither verify the signature nor claim it by naming itself as the signer
        SigningKeyPair other = SigningKeyPair.generate();
        assertFalse(Cryptography.verify(other.publicKey(), ContentSignature.input(AUTHOR, hash, TIME, key.publicKey()), signature));
        assertFalse(Cryptography.verify(other.publicKey(), ContentSignature.input(AUTHOR, hash, TIME, other.publicKey()), signature));
        assertFalse(Cryptography.verify(key.publicKey(), ContentSignature.input(AUTHOR, hash, TIME, other.publicKey()), signature));
    }
}
