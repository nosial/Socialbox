package net.nosial.socialbox.client.classes;

import static net.nosial.socialbox.client.support.ErrorAssert.assertError;
import static net.nosial.socialbox.client.support.ErrorAssert.assertVerification;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.server.DnsRecord;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.objects.server.HostKeyEndorsement;
import net.nosial.socialbox.objects.server.ServerInfo;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ServerResolverTest
{
    private static final String DOMAIN = "example.com";

    @Test
    public void testVerify()
    {
        SigningKeyPair host = SigningKeyPair.generate();
        DnsRecord record = record(host);
        ServerResolver resolver = new ServerResolver(name -> List.of());
        resolver.addMock(DOMAIN, record.toString());
        DnsRecord resolved = resolver.resolveRecord(DOMAIN);
        assertEquals(record.keys(), resolved.keys());

        resolver.verify(DOMAIN, resolved, information(DOMAIN, resolved, host, List.of()));
        assertVerification(VerificationException.Reason.DNS_MISMATCH, () -> resolver.verify(DOMAIN, resolved, information("example.org", resolved, host, List.of())));
        assertVerification(VerificationException.Reason.DNS_MISMATCH, () -> resolver.verify(DOMAIN, resolved, information(DOMAIN, resolved, SigningKeyPair.generate(),
                List.of())));
        assertVerification(VerificationException.Reason.DNS_MISMATCH, () -> resolver.verify(DOMAIN, resolved, null));
    }

    @Test
    public void testRotation()
    {
        SigningKeyPair oldHost = SigningKeyPair.generate();
        SigningKeyPair newHost = SigningKeyPair.generate();
        ServerResolver resolver = new ServerResolver(name -> List.of());

        DnsRecord first = record(oldHost);
        resolver.verify(DOMAIN, first, information(DOMAIN, first, oldHost, List.of()));

        DnsRecord rotated = record(newHost);
        assertVerification(VerificationException.Reason.HOST_KEY_CHANGED, () -> resolver.verify(DOMAIN, rotated, information(DOMAIN, rotated, newHost, List.of())));

        HostKeyEndorsement former = HostKeyEndorsement.former(DOMAIN, newHost.publicKey(), System.currentTimeMillis(), oldHost);
        assertVerification(VerificationException.Reason.HOST_KEY_CHANGED, () -> resolver.verify(DOMAIN, rotated, information(DOMAIN, rotated, newHost, List.of(former))));
        HostKeyEndorsement endorsement = HostKeyEndorsement.successor(DOMAIN, newHost.publicKey(), System.currentTimeMillis(), oldHost);
        resolver.verify(DOMAIN, rotated, information(DOMAIN, rotated, newHost, List.of(endorsement)));
        resolver.verify(DOMAIN, rotated, information(DOMAIN, rotated, newHost, List.of()));
    }

    @Test
    public void testExpiredPinsAreStillPins()
    {
        SigningKeyPair oldHost = SigningKeyPair.generate();
        SigningKeyPair newHost = SigningKeyPair.generate();
        ServerResolver resolver = new ServerResolver(name -> List.of());
        long expired = System.currentTimeMillis() / 1000 - 60;
        List<HostKeyFingerprint> pinned = List.of(HostKeyFingerprint.of(new HostKey(oldHost.publicKey(), expired)));
        resolver.getHostKeyStore().setPinnedKeys(DOMAIN, pinned);

        DnsRecord renewed = record(newHost);
        assertVerification(VerificationException.Reason.HOST_KEY_CHANGED, () -> resolver.verify(DOMAIN, renewed, information(DOMAIN, renewed, newHost, List.of())));
        HostKeyEndorsement late = HostKeyEndorsement.successor(DOMAIN, newHost.publicKey(), System.currentTimeMillis(), oldHost);
        assertVerification(VerificationException.Reason.HOST_KEY_CHANGED, () -> resolver.verify(DOMAIN, renewed, information(DOMAIN, renewed, newHost, List.of(late))));
        assertEquals(pinned, resolver.getHostKeyStore().getPinnedKeys(DOMAIN));

        HostKeyEndorsement inTime = HostKeyEndorsement.successor(DOMAIN, newHost.publicKey(), (expired - 60) * 1000, oldHost);
        resolver.verify(DOMAIN, renewed, information(DOMAIN, renewed, newHost, List.of(inTime)));
    }

    @Test
    public void testDomainThatStartsOver()
    {
        SigningKeyPair oldHost = SigningKeyPair.generate();
        SigningKeyPair newHost = SigningKeyPair.generate();
        ServerResolver resolver = new ServerResolver(name -> List.of());
        DnsRecord first = record(oldHost);
        resolver.verify(DOMAIN, first, information(DOMAIN, first, oldHost, List.of()));

        DnsRecord renewed = record(newHost);
        resolver.addMock(DOMAIN, renewed.toString());
        VerificationException changed = assertThrows(VerificationException.class, () -> resolver.verify(DOMAIN, renewed, information(DOMAIN, renewed, newHost, List.of())));
        assertTrue(changed.is(VerificationException.Reason.HOST_KEY_CHANGED));
        assertEquals(DOMAIN, changed.getDomain());
        assertEquals(first.keys(), changed.getPreviousKeys());
        assertEquals(renewed.keys(), changed.getPresentedKeys());
        // Asking changed nothing, and neither does accepting keys the domain does not publish
        assertEquals(first.keys(), resolver.getHostKeyStore().getPinnedKeys(DOMAIN));
        assertVerification(VerificationException.Reason.DNS_MISMATCH, () -> resolver.acceptHostKeys(DOMAIN, List.of()));
        assertVerification(VerificationException.Reason.DNS_MISMATCH, () -> resolver.acceptHostKeys(DOMAIN, record(SigningKeyPair.generate()).keys()));
        assertFalse(resolver.isTrustedKey(DOMAIN, newHost.publicKey()));

        resolver.acceptHostKeys(DOMAIN, changed.getPresentedKeys());
        resolver.verify(DOMAIN, renewed, information(DOMAIN, renewed, newHost, List.of()));
        assertFalse(resolver.wasTrustedKey(DOMAIN, oldHost.publicKey(), 1), "the old server vouches for nothing any more");
    }

    @Test
    public void testDecisionOfAnotherDevice()
    {
        SigningKeyPair oldHost = SigningKeyPair.generate();
        SigningKeyPair newHost = SigningKeyPair.generate();
        ServerResolver resolver = new ServerResolver(name -> List.of());
        DnsRecord first = record(oldHost);
        resolver.verify(DOMAIN, first, information(DOMAIN, first, oldHost, List.of()));

        DnsRecord renewed = record(newHost);
        resolver.addAccepted(DOMAIN, record(SigningKeyPair.generate()).keys());
        assertVerification(VerificationException.Reason.HOST_KEY_CHANGED, () -> resolver.verify(DOMAIN, renewed, information(DOMAIN, renewed, newHost, List.of())));

        resolver.addAccepted(DOMAIN, renewed.keys());
        assertEquals(first.keys(), resolver.getHostKeyStore().getPinnedKeys(DOMAIN), "nothing changes until the domain presents them");
        resolver.verify(DOMAIN, first, information(DOMAIN, first, oldHost, List.of()));
        resolver.verify(DOMAIN, renewed, information(DOMAIN, renewed, newHost, List.of()));
        assertEquals(renewed.keys(), resolver.getHostKeyStore().getPinnedKeys(DOMAIN));
    }

    @Test
    public void testFormerKeysVouchForOldStatementsOnly()
    {
        SigningKeyPair oldHost = SigningKeyPair.generate();
        SigningKeyPair newHost = SigningKeyPair.generate();
        SigningKeyPair stranger = SigningKeyPair.generate();
        ServerResolver resolver = new ServerResolver(name -> List.of());
        DnsRecord record = record(newHost);
        resolver.addMock(DOMAIN, record.toString());
        long replaced = System.currentTimeMillis() - 60_000;
        resolver.verify(DOMAIN, record, information(DOMAIN, record, newHost, List.of(HostKeyEndorsement.former(DOMAIN, oldHost.publicKey(), replaced, newHost),
                HostKeyEndorsement.former(DOMAIN, stranger.publicKey(), replaced, stranger), HostKeyEndorsement.former("example.org", stranger.publicKey(), replaced, newHost))));

        assertTrue(resolver.wasTrustedKey(DOMAIN, newHost.publicKey(), System.currentTimeMillis()));
        assertTrue(resolver.wasTrustedKey(DOMAIN, oldHost.publicKey(), 1));
        assertFalse(resolver.wasTrustedKey(DOMAIN, oldHost.publicKey(), replaced + 1), "a stolen key could date what it signs later as it likes");
        assertFalse(resolver.wasTrustedKey(DOMAIN, stranger.publicKey(), 1));
        assertFalse(resolver.isTrustedKey(DOMAIN, oldHost.publicKey()), "a former key signs nothing new");
        assertVerification(VerificationException.Reason.DNS_MISMATCH, () -> resolver.verify(DOMAIN, record, information(DOMAIN, record, oldHost, List.of())));

        resolver.verify(DOMAIN, record, information(DOMAIN, record, newHost, List.of()));
        assertFalse(resolver.wasTrustedKey(DOMAIN, oldHost.publicKey(), 1));
    }

    @Test
    public void testRecordCount()
    {
        String txt = record(SigningKeyPair.generate()).toString();
        assertError(StandardError.SERVER_UNAVAILABLE, () -> new ServerResolver(name -> List.of()).resolveRecord(DOMAIN));
        assertError(StandardError.SERVER_UNAVAILABLE, () -> new ServerResolver(name -> List.of(txt, record(SigningKeyPair.generate()).toString()))
                .resolveRecord(DOMAIN));
        assertError(StandardError.SERVER_UNAVAILABLE, () -> new ServerResolver(name -> List.of(txt)).resolveRecord("not a domain"));
        assertEquals(1, new ServerResolver(name -> List.of(txt, "v=spf1 -all")).resolveRecord(DOMAIN).keys().size());
    }

    @Test
    public void testLimits()
    {
        SigningKeyPair host = SigningKeyPair.generate();
        DnsRecord record = record(host);
        ServerResolver resolver = new ServerResolver(name -> List.of());

        Map<String, Object> custom = new HashMap<>(ServerProperty.defaults());
        custom.put("p2p_max_participants", 50L);
        custom.remove("session_lifetime");
        custom.put("some_future_property", 123L);
        ServerInfo information = ServerInfo.create(DOMAIN, record.crypto(), List.of(new HostKey(host.publicKey(), 0)), List.of(TransportType.TCP), List.of(), custom, null, host, List.of());
        resolver.verify(DOMAIN, record, information);
        assertEquals(50, information.getProperty(ServerProperty.P2P_MAX_PARTICIPANTS));
        assertEquals(ServerProperty.SESSION_LIFETIME.getDefault(), information.getProperty(ServerProperty.SESSION_LIFETIME));

        Map<String, Object> outside = new HashMap<>(ServerProperty.defaults());
        outside.put("p2p_max_participants", ServerProperty.P2P_MAX_PARTICIPANTS.getMaximum() + 1);
        ServerInfo tooLarge = ServerInfo.create(DOMAIN, record.crypto(), List.of(new HostKey(host.publicKey(), 0)), List.of(TransportType.TCP), List.of(), outside, null, host, List.of());
        assertThrows(IllegalArgumentException.class, () -> resolver.verify(DOMAIN, record, tooLarge));

        Map<String, Object> wrongType = new HashMap<>(ServerProperty.defaults());
        wrongType.put("registration", 1L);
        ServerInfo mistyped = ServerInfo.create(DOMAIN, record.crypto(), List.of(new HostKey(host.publicKey(), 0)), List.of(TransportType.TCP), List.of(), wrongType, null, host, List.of());
        Assertions.assertThrows(IllegalArgumentException.class, () -> resolver.verify(DOMAIN, record, mistyped));

        ServerInfo changed = new ServerInfo(information.domain(), information.protocol(), information.crypto(), information.keys(),
                information.transports(), information.capabilities(), Map.of("p2p_max_participants", 64L), information.picture(), information.issued(),
                information.hostKey(), information.signature(), information.endorsements());
        assertVerification(VerificationException.Reason.DNS_MISMATCH, () -> resolver.verify(DOMAIN, record, changed));
    }

    @Test
    public void testLoadMocks(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("dns-mocks.txt");
        Files.writeString(file, "# Test servers\n\n" + DOMAIN + " " + record(SigningKeyPair.generate()) + "\n");
        ServerResolver resolver = new ServerResolver(name -> List.of());
        assertEquals(1, resolver.loadMocks(file));
        assertEquals(7700, resolver.resolveRecord(DOMAIN).port());
    }

    private static DnsRecord record(SigningKeyPair host)
    {
        return new DnsRecord("127.0.0.1", 7700, false, CryptographyParameters.DEFAULT, List.of(HostKeyFingerprint.of(new HostKey(host.publicKey(), 0))));
    }

    private static ServerInfo information(String domain, DnsRecord record, SigningKeyPair host, List<HostKeyEndorsement> endorsements)
    {
        return ServerInfo.create(domain, record.crypto(), List.of(new HostKey(host.publicKey(), 0)), List.of(TransportType.TCP, TransportType.HTTP), List.of(), ServerProperty.defaults(), null, host, endorsements);
    }
}
