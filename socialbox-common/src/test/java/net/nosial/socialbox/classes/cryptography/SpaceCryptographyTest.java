package net.nosial.socialbox.classes.cryptography;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardRecord;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SpaceCryptographyTest
{
    @Test
    public void testName()
    {
        byte[] nonce = Cryptography.randomBytes(SpaceCryptography.NONCE_LENGTH);
        byte[] member = SpaceCryptography.generateSecret();
        byte[] admin = SpaceCryptography.generateSecret();
        String name = SpaceCryptography.name(SpaceType.BOARD, "coffee.com", nonce, SpaceCryptography.accessKey(SpaceType.BOARD, nonce, 1, member).publicKey(),
                SpaceCryptography.adminKey(SpaceType.BOARD, nonce, 1, admin).publicKey());
        assertEquals(name, SpaceCryptography.name(SpaceType.BOARD, "coffee.com", nonce, SpaceCryptography.accessKey(SpaceType.BOARD, nonce, 1, member).publicKey(),
                SpaceCryptography.adminKey(SpaceType.BOARD, nonce, 1, admin).publicKey()));
        assertTrue(new BoardAddress(name, "coffee.com").isPrivate());
        assertFalse(name.equals(SpaceCryptography.name(SpaceType.BOARD, "coffee.com", nonce, SpaceCryptography.accessKey(SpaceType.BOARD, nonce, 2, member).publicKey(),
                SpaceCryptography.adminKey(SpaceType.BOARD, nonce, 1, admin).publicKey())));
    }

    @Test
    public void testProof()
    {
        byte[] nonce = Cryptography.randomBytes(SpaceCryptography.NONCE_LENGTH);
        SigningKeyPair access = SpaceCryptography.accessKey(SpaceType.BOARD, nonce, 1, SpaceCryptography.generateSecret());
        BoardAddress board = new BoardAddress("a".repeat(64), "coffee.com");
        UUID session = UUID.randomUUID();
        byte[] digest = SpaceCryptography.digestGet(0, 0);
        SpaceProof proof = SpaceCryptography.prove(access, false, board, 1, session, "spacesGetRecords", digest);
        assertTrue(Cryptography.verify(access.publicKey(), SpaceCryptography.proofInput(board, 1, session, "spacesGetRecords", digest, proof.time()),
                proof.signature()));
        assertFalse(Cryptography.verify(access.publicKey(), SpaceCryptography.proofInput(board, 1, UUID.randomUUID(), "spacesGetRecords", digest,
                proof.time()), proof.signature()));
        assertFalse(Cryptography.verify(access.publicKey(), SpaceCryptography.proofInput(board, 1, session, "spacesPutRecords", digest, proof.time()),
                proof.signature()));
        assertFalse(Cryptography.verify(access.publicKey(), SpaceCryptography.proofInput(board, 1, session, "spacesGetRecords", SpaceCryptography.digestGet(5, 0),
                proof.time()), proof.signature()));
    }

    @Test
    public void testRecords()
    {
        byte[] nonce = Cryptography.randomBytes(SpaceCryptography.NONCE_LENGTH);
        byte[] member = SpaceCryptography.generateSecret();
        BoardAddress board = new BoardAddress("b".repeat(64), "coffee.com");
        UUID recordUuid = Uuids.generate();
        BoardEntry entry = BoardEntry.create(board, null, BoardEntryType.CREATE, PeerAddress.parse("alice@coffee.com"), null, null, null,
                BoardSettings.community("Secret club", null), null, SigningKeyPair.generate());
        byte[] sealed = SpaceCryptography.seal(SpaceCryptography.contentKey(SpaceType.BOARD, nonce, 1, member), board, 1, recordUuid, Codec.encode(Encoding.MSGPACK, new BoardRecord(entry, null, null, null)));
        assertTrue(SyncCryptography.isWellFormedSealedValue(sealed.length, 1 << 20));
        assertEquals("Secret club", open(SpaceCryptography.contentKey(SpaceType.BOARD, nonce, 1, member), board, 1, recordUuid, sealed).entry().settings().title());
        assertCryptography(() -> open(SpaceCryptography.contentKey(SpaceType.BOARD, nonce, 2, member), board, 1, recordUuid, sealed));
        assertCryptography(() -> open(SpaceCryptography.contentKey(SpaceType.BOARD, nonce, 1, member), board, 1,
                Uuids.generate(), sealed));
    }

    @Test
    public void testEpochKeysMatchOnlyTheirSecrets()
    {
        byte[] nonce = Cryptography.randomBytes(SpaceCryptography.NONCE_LENGTH);
        SpaceSecrets real = new SpaceSecrets(3, SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret());
        byte[] committed = SpaceCryptography.epochKeys(SpaceType.CHAT, nonce, real);
        assertEquals(3, SpaceCryptography.epochOf(committed));
        assertTrue(SpaceCryptography.matches(SpaceType.CHAT, nonce, real, committed));
        assertTrue(SpaceCryptography.matches(SpaceType.CHAT, nonce, new SpaceSecrets(3, real.member(), null), committed));
        // A swapped member or administrator secret, another epoch, another type or no commitment never match
        assertFalse(SpaceCryptography.matches(SpaceType.CHAT, nonce, new SpaceSecrets(3, SpaceCryptography.generateSecret(), null), committed));
        assertFalse(SpaceCryptography.matches(SpaceType.CHAT, nonce, new SpaceSecrets(3, real.member(), SpaceCryptography.generateSecret()), committed));
        assertFalse(SpaceCryptography.matches(SpaceType.CHAT, nonce, new SpaceSecrets(4, real.member(), real.admin()), committed));
        assertFalse(SpaceCryptography.matches(SpaceType.BOARD, nonce, real, committed));
        assertFalse(SpaceCryptography.matches(SpaceType.CHAT, nonce, real, null));
        assertEquals(-1, SpaceCryptography.epochOf(new byte[5]));
    }

    /**
     * Opens and decodes a sealed private board record.
     *
     * @param contentKey The cryptographic key used to decrypt the board record.
     * @param board The address of the board that owns the record.
     * @param epoch The epoch timestamp representing the record's creation time.
     * @param recordUuid The unique identifier of the board record.
     * @param sealed The sealed data containing the encrypted board record.
     * @return The decoded {@link BoardRecord} containing the plaintext record information.
     */
    private static BoardRecord open(byte[] contentKey, BoardAddress board, long epoch, UUID recordUuid, byte[] sealed)
    {
        return Codec.decode(Encoding.MSGPACK, SpaceCryptography.open(contentKey, board, epoch, recordUuid, sealed), BoardRecord.class);
    }
}
