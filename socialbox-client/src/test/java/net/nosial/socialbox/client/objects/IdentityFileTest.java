package net.nosial.socialbox.client.objects;

import static net.nosial.socialbox.client.support.ErrorAssert.assertCryptography;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.server.HostKey;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class IdentityFileTest
{
    private static final PeerAddress ADDRESS = PeerAddress.parse("alice@coffee.com");

    @Test
    public void testRoundTrip()
    {
        HostKey host = new HostKey(SigningKeyPair.generate().publicKey(), 0);
        AccountLogHead head = new AccountLogHead(4, Cryptography.randomBytes(32));
        IdentityFile identity = IdentityFile.generate(ADDRESS).withVerification(CryptographyParameters.DEFAULT, List.of(host), head);

        for(String passphrase : new String[]{null, "correct horse battery"})
        {
            byte[] bytes = identity.export(passphrase);
            assertTrue(bytes.length > 0 && bytes[0] != '{', "MessagePack, not JSON");
            IdentityFile loaded = IdentityFile.fromBytes(bytes, passphrase);
            assertEquals(ADDRESS, loaded.address());
            assertEquals(identity.accountKeyPair().publicKey(), loaded.accountKeyPair().publicKey());
            assertEquals(List.of(host), loaded.hostKeys());
            assertEquals(CryptographyParameters.DEFAULT, loaded.crypto());
            assertEquals(4, loaded.logHead().seq());
            assertArrayEquals(head.hash(), loaded.logHead().hash());
        }

        assertCryptography(() -> IdentityFile.fromBytes(identity.export("right passphrase"), "wrong passphrase"));
        assertCryptography(() -> IdentityFile.fromBytes(identity.export("right passphrase"), null));
    }

    @Test
    public void testNext()
    {
        IdentityFile identity = IdentityFile.generate(ADDRESS);
        IdentityFile next = identity.next();
        assertEquals(identity.address(), next.address());
        assertNotEquals(identity.accountKeyPair().publicKey(), next.accountKeyPair().publicKey());
        assertTrue(next.rotated() > 0);
    }
}
