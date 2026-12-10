package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PeerAttestationTest
{
    private static final long SKEW = 60_000;

    @Test
    public void testBoundToItsRequest()
    {
        SigningKeyPair host = SigningKeyPair.generate();
        byte[] body = "sealed envelope".getBytes(StandardCharsets.UTF_8);
        PeerAttestation attestation = PeerAttestation.create("coffee.com", "teapot.com", "a1b2", "POST", "/rpc", body, 60_000, host);
        long now = System.currentTimeMillis();

        PeerAttestation decoded = PeerAttestation.fromHeader(attestation.toHeader());
        assertNotNull(decoded);
        assertEquals("coffee.com", decoded.domain());
        assertTrue(decoded.verify("teapot.com", "POST", "/rpc", body, now, SKEW));

        assertFalse(decoded.verify("mallory.com", "POST", "/rpc", body, now, SKEW), "another target");
        assertFalse(decoded.verify("teapot.com", "GET", "/rpc", body, now, SKEW), "another method");
        assertFalse(decoded.verify("teapot.com", "POST", "/handshake", body, now, SKEW), "another path");
        assertFalse(decoded.verify("teapot.com", "POST", "/rpc", "other".getBytes(StandardCharsets.UTF_8), now, SKEW), "another body");
        assertFalse(decoded.verify("teapot.com", "POST", "/rpc", body, now + 10 * 60_000, SKEW), "expired");
        assertFalse(decoded.verify("teapot.com", "POST", "/rpc", body, now - 10 * 60_000, SKEW), "from the future");
    }

    @Test
    public void testForgeriesFail()
    {
        SigningKeyPair host = SigningKeyPair.generate();
        SigningKeyPair mallory = SigningKeyPair.generate();
        PeerAttestation real = PeerAttestation.create("coffee.com", "teapot.com", "a1b2", "POST", "/rpc", null, 60_000, host);
        long now = System.currentTimeMillis();

        // Another client pseudonym under the same signature, or another key claiming the signature
        PeerAttestation renamed = new PeerAttestation(real.domain(), real.target(), "ffff", real.method(), real.path(), real.bodyHash(), real.issued(),
                real.expires(), real.hostKey(), real.signature());
        assertFalse(renamed.verify("teapot.com", "POST", "/rpc", null, now, SKEW));
        PeerAttestation rekeyed = new PeerAttestation(real.domain(), real.target(), real.client(), real.method(), real.path(), real.bodyHash(),
                real.issued(), real.expires(), mallory.publicKey(), real.signature());
        assertFalse(rekeyed.verify("teapot.com", "POST", "/rpc", null, now, SKEW));

        // A lifetime past the bound is refused whatever it is signed with
        PeerAttestation unsigned = new PeerAttestation("coffee.com", "teapot.com", "a1b2", "POST", "/rpc", real.bodyHash(), now, now + 3_600_000,
                host.publicKey(), new byte[0]);
        PeerAttestation longLived = new PeerAttestation("coffee.com", "teapot.com", "a1b2", "POST", "/rpc", real.bodyHash(), now, now + 3_600_000,
                host.publicKey(), host.sign(unsigned.tbs()));
        assertFalse(longLived.verify("teapot.com", "POST", "/rpc", null, now, SKEW));

        assertNull(PeerAttestation.fromHeader("not an attestation"));
        assertNull(PeerAttestation.fromHeader("A".repeat(5000)));
    }
}
