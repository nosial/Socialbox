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
import static org.junit.jupiter.api.Assertions.assertThrows;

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
        assertVerification(VerificationException.Reason.DNS_MISMATCH, () -> resolver.verify(DOMAIN, rotated, information(DOMAIN, rotated, newHost, List.of())));

        HostKeyEndorsement endorsement = HostKeyEndorsement.create(DOMAIN, newHost.publicKey(), oldHost);
        resolver.verify(DOMAIN, rotated, information(DOMAIN, rotated, newHost, List.of(endorsement)));
        // The endorsed key is pinned now and needs no endorsement any more
        resolver.verify(DOMAIN, rotated, information(DOMAIN, rotated, newHost, List.of()));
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
        custom.put("max_page", 50L);
        custom.remove("session_lifetime");
        custom.put("some_future_property", 123L);
        ServerInfo information = ServerInfo.create(DOMAIN, record.crypto(), List.of(new HostKey(host.publicKey(), 0)), List.of(TransportType.TCP), List.of(), custom, null, host, List.of());
        resolver.verify(DOMAIN, record, information);
        assertEquals(50, information.getProperty(ServerProperty.MAX_PAGE));
        assertEquals(ServerProperty.SESSION_LIFETIME.getDefault(), information.getProperty(ServerProperty.SESSION_LIFETIME));

        Map<String, Object> outside = new HashMap<>(ServerProperty.defaults());
        outside.put("max_page", ServerProperty.MAX_PAGE.getMaximum() + 1);
        ServerInfo tooLarge = ServerInfo.create(DOMAIN, record.crypto(), List.of(new HostKey(host.publicKey(), 0)), List.of(TransportType.TCP), List.of(), outside, null, host, List.of());
        assertThrows(IllegalArgumentException.class, () -> resolver.verify(DOMAIN, record, tooLarge));

        Map<String, Object> wrongType = new HashMap<>(ServerProperty.defaults());
        wrongType.put("registration", 1L);
        ServerInfo mistyped = ServerInfo.create(DOMAIN, record.crypto(), List.of(new HostKey(host.publicKey(), 0)), List.of(TransportType.TCP), List.of(), wrongType, null, host, List.of());
        Assertions.assertThrows(IllegalArgumentException.class, () -> resolver.verify(DOMAIN, record, mistyped));

        // The properties are signed, so changing one breaks the signature
        ServerInfo changed = new ServerInfo(information.domain(), information.protocol(), information.crypto(), information.keys(),
                information.transports(), information.capabilities(), Map.of("max_page", 64L), information.picture(), information.issued(),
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

    /**
     * Returns a record publishing one host key.
     *
     * @param host The host key pair.
     * @return The record.
     */
    private static DnsRecord record(SigningKeyPair host)
    {
        return new DnsRecord("127.0.0.1", 7700, false, CryptographyParameters.DEFAULT, List.of(HostKeyFingerprint.of(new HostKey(host.publicKey(), 0))));
    }

    /**
     * Returns server information signed by a host key.
     *
     * @param domain The domain it claims.
     * @param record The record whose algorithms it lists.
     * @param host The signing host key pair.
     * @param endorsements The endorsements.
     * @return The information.
     */
    private static ServerInfo information(String domain, DnsRecord record, SigningKeyPair host, List<HostKeyEndorsement> endorsements)
    {
        return ServerInfo.create(domain, record.crypto(), List.of(new HostKey(host.publicKey(), 0)), List.of(TransportType.TCP, TransportType.HTTP), List.of(), ServerProperty.defaults(), null, host, endorsements);
    }
}
