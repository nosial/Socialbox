package net.nosial.socialbox.objects.protocol;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.protocol.ReplayWindow;
import net.nosial.socialbox.enums.EnvelopeType;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class EnvelopeTest
{
    @Test
    public void testSealOpen()
    {
        byte[] key = Cryptography.randomBytes(32);
        EnvelopeHeader header = EnvelopeHeader.now(EnvelopeType.MESSAGES, UUID.randomUUID(), 7);
        byte[] envelope = Envelope.seal(header, key, "body".getBytes(StandardCharsets.UTF_8), new byte[]{9}).toBytes();
        assertEquals(EnvelopeHeader.SIZE, header.encode().length);

        Envelope opened = Envelope.open(SealedEnvelope.fromBytes(envelope), key);
        assertEquals(header, opened.header());
        assertEquals("body", new String(opened.body(), StandardCharsets.UTF_8));
        assertArrayEquals(new byte[]{9}, opened.signature());

        byte[] tampered = envelope.clone();
        tampered[20] ^= 1;
        assertCryptography(() -> Envelope.open(SealedEnvelope.fromBytes(tampered), key));
    }

    /**
     * Envelopes are padded to Padmé lengths (the same lengths as rsocialbox's test), and other lengths are refused.
     */
    @Test
    public void testPadding()
    {
        int[][] lengths = {{12, 12}, {13, 14}, {100, 104}, {1000, 1024}, {4097, 4352}, {65536, 65536}, {1_000_000, 1_015_808}};
        for(int[] length : lengths)
        {
            assertEquals(length[1], Envelope.paddedLength(length[0]));
        }

        byte[] key = Cryptography.randomBytes(32);
        EnvelopeHeader header = EnvelopeHeader.now(EnvelopeType.MESSAGES, UUID.randomUUID(), 7);
        for(int size = 0; size < 600; size++)
        {
            SealedEnvelope sealed = Envelope.seal(header, key, new byte[size], null);
            assertEquals(Envelope.paddedLength(12 + size) + Cryptography.SEAL_OVERHEAD, sealed.payload().length);
            assertEquals(size, Envelope.open(sealed, key).body().length);
        }

        // An unpadded plaintext, a length that is not the sender's, and padding that is not zero
        byte[] dirty = new byte[104];
        dirty[3] = 96;
        dirty[7] = 88;
        assertEquals(88, Envelope.open(new SealedEnvelope(header, Cryptography.seal(key, dirty, header.encode())), key).body().length);
        dirty[103] = 1;
        for(byte[] plaintext : new byte[][]{new byte[8], Arrays.copyOf(dirty, 112), dirty})
        {
            SealedEnvelope sealed = new SealedEnvelope(header, Cryptography.seal(key, plaintext, header.encode()));
            assertThrows(IllegalArgumentException.class, () -> Envelope.open(sealed, key));
        }
    }

    @Test
    public void testEpochs()
    {
        byte[] start = Cryptography.randomBytes(32);
        TransportKey key = new TransportKey(0, start);
        long length = TransportKey.EPOCH_LENGTH;
        assertArrayEquals(start, key.at(length - 1));
        byte[] first = key.at(length);
        byte[] second = key.at(2 * length);
        assertFalse(Arrays.equals(start, first));
        assertFalse(Arrays.equals(first, second));
        assertArrayEquals(first, key.at(2 * length - 1));
        assertEquals(0, key.getEpoch(), "looking ahead deletes nothing");

        key.advance(2 * length);
        assertArrayEquals(second, key.at(2 * length));
        assertArrayEquals(first, key.at(length));
        assertTrue(key.isDeleted(length - 1));
        assertCryptography(() -> key.at(length - 1));
        key.advance(1);
        assertEquals(2, key.getEpoch());

        TransportKey restored = key.oldest();
        assertEquals(1, restored.getEpoch());
        assertArrayEquals(second, restored.at(2 * length));
        assertTrue(restored.isDeleted(0));

        assertCryptography(() -> key.at((3L + TransportKey.MAX_SKIPPED) * length));
        assertCryptography(() -> key.at(EnvelopeHeader.MAX_SEQ));

        // Moving an envelope into another epoch selects another key
        EnvelopeHeader header = EnvelopeHeader.now(EnvelopeType.MESSAGES, UUID.randomUUID(), 2 * length);
        SealedEnvelope sealed = Envelope.seal(header, second, new byte[0], null);
        EnvelopeHeader moved = new EnvelopeHeader(header.version(), header.type(), header.sessionUuid(), 2 * length - 1, header.time());
        assertCryptography(() -> Envelope.open(new SealedEnvelope(moved, sealed.payload()), key.at(moved.seq())));
    }

    @Test
    public void testReplayWindow()
    {
        ReplayWindow window = new ReplayWindow(1, 1024);
        assertFalse(window.accept(1));
        assertTrue(window.accept(3));
        assertTrue(window.accept(2));
        assertFalse(window.accept(2));
        assertTrue(window.accept(5000));
        assertFalse(window.accept(3));
        assertFalse(window.accept(0));
        assertFalse(window.accept(-1));

        ReplayWindow boundary = new ReplayWindow((1L << 32) - 2, 1024);
        assertTrue(boundary.accept((1L << 32) - 1));
        assertTrue(boundary.accept(1L << 32));
        assertTrue(boundary.accept((1L << 32) + 1));
        assertFalse(boundary.accept(1L << 32));
    }
}
