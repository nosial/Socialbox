package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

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

    @Test
    public void testDomainSeparation()
    {
        SigningKeyPair key = SigningKeyPair.generate();
        byte[] hash = Cryptography.hash(CONTENT);
        byte[] raw = key.sign(CONTENT);
        assertFalse(Cryptography.verify(key.publicKey(), ContentSignature.input(AUTHOR, hash, TIME, key.publicKey()), raw));
        byte[] overHash = key.sign(hash);
        assertFalse(Cryptography.verify(key.publicKey(), ContentSignature.input(AUTHOR, hash, TIME, key.publicKey()), overHash));
        byte[] signature = ContentSignature.sign(AUTHOR, key, CONTENT, TIME);
        assertFalse(Cryptography.verify(key.publicKey(), CONTENT, signature));
        assertFalse(Cryptography.verify(key.publicKey(), hash, signature));
    }

    /**
     * Length prefixes keep fields apart, so moving bytes between the author and the time never yields the same input.
     */
    @Test
    public void testFieldsDoNotRun()
    {
        SigningKeyPair key = SigningKeyPair.generate();
        byte[] hash = Cryptography.hash(CONTENT);
        byte[] a = ContentSignature.input(PeerAddress.parse("ab@coffee.com"), hash, TIME, key.publicKey());
        byte[] b = ContentSignature.input(PeerAddress.parse("a@bcoffee.com"), hash, TIME, key.publicKey());
        assertFalse(Arrays.equals(a, b));
    }

    @Test
    public void testEdgeContents()
    {
        SigningKeyPair key = SigningKeyPair.generate();
        byte[] empty = new byte[0];
        byte[] signature = ContentSignature.sign(AUTHOR, key, empty, 0);
        assertTrue(Cryptography.verify(key.publicKey(), ContentSignature.input(AUTHOR, Cryptography.hash(empty), 0, key.publicKey()), signature));
        assertFalse(Cryptography.verify(key.publicKey(), ContentSignature.input(AUTHOR, Cryptography.hash(new byte[1]), 0, key.publicKey()), signature));
        assertFalse(Cryptography.verify(key.publicKey(), ContentSignature.input(AUTHOR, Cryptography.hash(empty), TIME, key.publicKey()), signature),
                "an unstated time is not any time");

        byte[] flipped = signature.clone();
        flipped[flipped.length / 2] ^= 1;
        assertFalse(Cryptography.verify(key.publicKey(), ContentSignature.input(AUTHOR, Cryptography.hash(empty), 0, key.publicKey()), flipped));
        assertFalse(Cryptography.verify(key.publicKey(), ContentSignature.input(AUTHOR, Cryptography.hash(empty), 0, key.publicKey()), new byte[0]));
    }
}
