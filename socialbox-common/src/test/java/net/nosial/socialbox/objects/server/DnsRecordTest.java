package net.nosial.socialbox.objects.server;

import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class DnsRecordTest
{
    @Test
    public void testRoundTripThroughSplitStrings()
    {
        SigningKeyPair key = SigningKeyPair.generate();
        DnsRecord record = new DnsRecord("sb.example.com", 7443, true, CryptographyParameters.DEFAULT, List.of(HostKeyFingerprint.of(new HostKey(key.publicKey(), 0))));

        List<String> strings = record.toTxtStrings();
        assertTrue(strings.stream().allMatch(text -> text.length() <= 255));

        DnsRecord parsed = DnsRecord.parse(String.join(" ", strings));
        assertEquals("sb.example.com", parsed.host());
        assertEquals(7443, parsed.port());
        assertTrue(parsed.tls());
        assertEquals("tls://sb.example.com:7443", parsed.getEndpoint(TransportType.TCP));
        assertEquals("wss://sb.example.com:7443/ws", parsed.getEndpoint(TransportType.WEBSOCKET));
        assertEquals("https://sb.example.com:7443", parsed.getEndpoint(TransportType.HTTP));
        assertEquals("https://sb.example.com:7443", parsed.getEndpoint(TransportType.HTTP3));
        assertEquals(record.crypto(), parsed.crypto());
        assertEquals(record.keys(), parsed.keys());
    }

    @Test
    public void testInvalidRecords()
    {
        String crypto = "sign=ml-dsa-65;kex=x25519-mlkem768;kdf=hkdf-sha256;aead=chacha20-poly1305;hash=sha256;mac=hmac-sha256;pbkdf=pbkdf2-sha256;";
        String key = "keys=" + HostKeyFingerprint.of(new HostKey(SigningKeyPair.generate().publicKey(), 0));
        assertThrows(IllegalArgumentException.class, () -> DnsRecord.parse("host=a.example:1;" + crypto + key));
        assertThrows(IllegalArgumentException.class, () -> DnsRecord.parse("v=sb;" + crypto + key));
        assertThrows(IllegalArgumentException.class, () -> DnsRecord.parse("v=sb;host=a.example:1;" + key));
        assertThrows(IllegalArgumentException.class, () -> DnsRecord.parse("v=sb;host=a.example:1;" + crypto));
        assertThrows(IllegalArgumentException.class, () -> DnsRecord.parse("v=sb;host=a.example:99999;" + crypto + key));
        assertThrows(IllegalArgumentException.class, () -> DnsRecord.parse("v=sb;host=a b:1;" + crypto + key));
        assertEquals("a.example:1", DnsRecord.parse("v=sb;host=a.example:1;future=thing;" + crypto + key).getEndpoint(TransportType.TCP));
        DnsRecord defaults = DnsRecord.parse("v=sb;host=sb.example.com;" + crypto + key);
        assertEquals("http://sb.example.com:80", defaults.getEndpoint(TransportType.HTTP));
        DnsRecord secure = DnsRecord.parse("v=sb;host=socialbox.example.com;tls=1;" + crypto + key);
        assertEquals("https://socialbox.example.com:443", secure.getEndpoint(TransportType.HTTP));
    }
}
