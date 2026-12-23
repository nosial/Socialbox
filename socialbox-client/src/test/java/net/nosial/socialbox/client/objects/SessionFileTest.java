package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static net.nosial.socialbox.client.support.ErrorAssert.assertCryptography;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class SessionFileTest
{
    private static final PeerAddress ADDRESS = PeerAddress.parse("alice@coffee.com");

    private static SessionFile session()
    {
        return new SessionFile(ADDRESS, "coffee.com", TransportType.TCP, UUID.randomUUID(), Cryptography.randomBytes(32), Cryptography.randomBytes(32),
                42, SigningKeyPair.generate().toPrivateString(), KeyExchangeKeyPair.generate().toPrivateString(), List.of(Cryptography.randomBytes(32)),
                Map.of("mailbox", 7L), new AccountLogHead(3, Cryptography.randomBytes(32)), "Test client", "1.0.0", List.of(Cryptography.randomBytes(32)));
    }

    @Test
    public void testKeysOfTheNewestGeneration()
    {
        SessionFile session = session();
        SessionFile full = new SessionFile(session.address(), session.domain(), session.transport(), session.sessionUuid(), session.clientToServerKey(),
                session.serverToClientKey(), session.seq(), session.identityKey(), session.encryptionKey(), session.rootSecrets(), session.syncHeads(),
                session.logHead(), session.clientName(), session.clientVersion(), null, null, 3, 2, List.of(KeyExchangeKeyPair.generate().toPrivateString()),
                Map.of(4L, Cryptography.randomBytes(32)));
        SessionFile loaded = SessionFile.fromBytes(full.export(null), null);
        assertEquals(full.boxKeys(), loaded.boxKeys());
        assertArrayEquals(full.vaults().get(4L), loaded.vaults().get(4L));
        assertEquals(3, loaded.clientKeyEpoch());
    }

    @Test
    public void testRoundTrip()
    {
        SessionFile session = session();
        for(String passphrase : new String[]{null, "correct horse battery"})
        {
            SessionFile loaded = SessionFile.fromBytes(session.export(passphrase), passphrase);
            assertEquals(session.sessionUuid(), loaded.sessionUuid());
            assertEquals(42, loaded.seq());
            assertArrayEquals(session.clientToServerKey(), loaded.clientToServerKey());
            assertArrayEquals(session.serverToClientKey(), loaded.serverToClientKey());
            assertEquals(session.identityKey(), loaded.identityKey());
            assertArrayEquals(session.rootSecrets().getFirst(), loaded.rootSecrets().getFirst());
            assertArrayEquals(session.archiveKeys().getFirst(), loaded.archiveKeys().getFirst());
            assertEquals(3, loaded.logHead().seq());
        }
    }

    @Test
    public void testPassphrase()
    {
        byte[] protectedFile = session().export("right passphrase");
        assertCryptography(() -> SessionFile.fromBytes(protectedFile, "wrong passphrase"));
        assertCryptography(() -> SessionFile.fromBytes(protectedFile, null));
    }

    @Test
    public void testKeyTypes()
    {
        byte[] sessionBytes = session().export(null);
        byte[] identityBytes = IdentityFile.generate(ADDRESS).export(null);
        assertThrows(IllegalArgumentException.class, () -> IdentityFile.fromBytes(sessionBytes, null));
        assertThrows(IllegalArgumentException.class, () -> SessionFile.fromBytes(identityBytes, null));
    }

    @Test
    public void testWithoutArchiveKeys()
    {
        SessionFile session = session();
        SessionFile stripped = session.withoutArchiveKeys();
        assertNull(stripped.archiveKeys());
        assertNull(SessionFile.fromBytes(stripped.export(null), null).archiveKeys());
        assertEquals(session.sessionUuid(), stripped.sessionUuid());
        assertArrayEquals(session.rootSecrets().getFirst(), stripped.rootSecrets().getFirst());
    }
}
