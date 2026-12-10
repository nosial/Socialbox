package net.nosial.socialbox.classes.protocol;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.objects.protocol.Envelope;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class HttpEnvelopesTest
{
    @Test
    public void testRoundTrip()
    {
        byte[] key = Cryptography.randomBytes(32);
        EnvelopeHeader header = EnvelopeHeader.now(EnvelopeType.MESSAGES, UUID.randomUUID(), 42);
        SealedEnvelope sealed = Envelope.seal(header, key, "[]".getBytes(StandardCharsets.UTF_8), new byte[]{1, 2});

        Map<String, String> headers = HttpEnvelopes.toHeaders(header);
        assertEquals("messages", headers.get(HttpHeader.ENVELOPE.getName()));
        assertEquals("42", headers.get(HttpHeader.SEQUENCE.getName()));

        EnvelopeHeader rebuilt = HttpEnvelopes.fromHeaders(headers::get);
        assertEquals(header, rebuilt);

        Envelope opened = Envelope.open(new SealedEnvelope(rebuilt, sealed.payload()), key);
        assertEquals("[]", new String(opened.body(), StandardCharsets.UTF_8));
        assertArrayEquals(new byte[]{1, 2}, opened.signature());
    }

    @Test
    public void testTampering()
    {
        byte[] key = Cryptography.randomBytes(32);
        EnvelopeHeader header = EnvelopeHeader.now(EnvelopeType.MESSAGES, UUID.randomUUID(), 7);
        SealedEnvelope sealed = Envelope.seal(header, key, new byte[0], null);

        Map<String, String> headers = new HashMap<>(HttpEnvelopes.toHeaders(header));
        headers.put(HttpHeader.SEQUENCE.getName(), "8");
        EnvelopeHeader changed = HttpEnvelopes.fromHeaders(headers::get);
        assertCryptography(() -> Envelope.open(new SealedEnvelope(changed, sealed.payload()), key));

        headers.put(HttpHeader.SEQUENCE.getName(), "18446744073709551615");
        assertThrows(IllegalArgumentException.class, () -> HttpEnvelopes.fromHeaders(headers::get));

        headers.put(HttpHeader.SEQUENCE.getName(), "seven");
        assertThrows(IllegalArgumentException.class, () -> HttpEnvelopes.fromHeaders(headers::get));

        headers.remove(HttpHeader.SEQUENCE.getName());
        assertThrows(IllegalArgumentException.class, () -> HttpEnvelopes.fromHeaders(headers::get));

        headers.put(HttpHeader.SEQUENCE.getName(), "7");
        headers.put(HttpHeader.ENVELOPE.getName(), "REQUEST");
        assertThrows(IllegalArgumentException.class, () -> HttpEnvelopes.fromHeaders(headers::get));
    }

    @Test
    public void testSealedEnvelopeBytes()
    {
        byte[] key = Cryptography.randomBytes(32);
        SealedEnvelope sealed = Envelope.seal(EnvelopeHeader.now(EnvelopeType.MESSAGES, UUID.randomUUID(), 3), key, new byte[]{5}, null);
        SealedEnvelope parsed = SealedEnvelope.fromBytes(sealed.toBytes());
        assertEquals(sealed.header(), parsed.header());
        assertArrayEquals(sealed.payload(), parsed.payload());
        assertArrayEquals(new byte[]{5}, Envelope.open(parsed, key).body());
    }
}
