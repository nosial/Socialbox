package net.nosial.socialbox.client.classes.resolvers;

import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.server.DnsRecord;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.client.enums.DnsSecurity;
import net.nosial.socialbox.client.interfaces.DnsResolverInterface;
import net.nosial.socialbox.client.objects.DnsAnswer;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.xbill.DNS.DClass;
import org.xbill.DNS.DNSKEYRecord;
import org.xbill.DNS.DNSSEC;
import org.xbill.DNS.DSRecord;
import org.xbill.DNS.EDNSOption;
import org.xbill.DNS.Flags;
import org.xbill.DNS.Message;
import org.xbill.DNS.Name;
import org.xbill.DNS.RRSIGRecord;
import org.xbill.DNS.RRset;
import org.xbill.DNS.Record;
import org.xbill.DNS.Resolver;
import org.xbill.DNS.Section;
import org.xbill.DNS.TSIG;
import org.xbill.DNS.TXTRecord;
import org.xbill.DNS.Type;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

import static net.nosial.socialbox.client.support.ErrorAssert.assertError;
import static net.nosial.socialbox.client.support.ErrorAssert.assertVerification;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class ValidatingDnsResolverTest
{
    private static final String SIGNED = "_socialbox.example.com";
    private static final String UNSIGNED = "_socialbox.example.net";
    private static KeyPair keys;
    private static DNSKEYRecord zoneKey;

    @BeforeAll
    static void createZone() throws Exception
    {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        keys = generator.generateKeyPair();
        zoneKey = new DNSKEYRecord(Name.fromString("example.com."), DClass.IN, 3600, 257, 3, DNSSEC.Algorithm.ECDSAP256SHA256, keys.getPublic());
    }

    @Test
    public void testStates()
    {
        assertEquals(new DnsAnswer(List.of("v=test"), DnsSecurity.SIGNED), resolver(new Zone("v=test", "v=test", true)).resolveSigned(SIGNED));
        assertEquals(DnsSecurity.BOGUS, resolver(new Zone("v=forged", "v=test", true)).resolveSigned(SIGNED).security());
        assertEquals(new DnsAnswer(List.of("v=test"), DnsSecurity.UNSIGNED), resolver(new Zone("v=test", "v=test", true)).resolveSigned(UNSIGNED));
        assertEquals(DnsSecurity.UNCHECKED, resolver(new Zone("v=test", "v=test", false)).resolveSigned(SIGNED).security());
        ValidatingDnsResolver silent = new ValidatingDnsResolver(name -> List.of("v=test"), () ->
        {
            throw new IOException("No network");
        }, List.of(anchor(zoneKey)), ValidatingDnsResolverTest::unused);
        assertEquals(new DnsAnswer(List.of("v=test"), DnsSecurity.UNCHECKED), silent.resolveSigned(SIGNED));
    }

    @Test
    public void testOutdatedKeysAreLoadedAgain()
    {
        Instant now = Instant.now();
        byte[] current = list(now.minus(1, ChronoUnit.DAYS), null);
        assertEquals(DnsSecurity.SIGNED, outdated(new Zone("v=test", "v=test", true), () -> current).resolveSigned(SIGNED).security());
        assertEquals(DnsSecurity.BOGUS, outdated(new Zone("v=forged", "v=test", true), () -> current).resolveSigned(SIGNED).security());

        // keys that expired or are not valid yet, and what is no list at all
        for(byte[] useless : List.of(list(now.minus(2, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS)), list(now.plus(1, ChronoUnit.DAYS), null), new byte[] {'<'}))
        {
            assertEquals(DnsSecurity.UNCHECKED, outdated(new Zone("v=test", "v=test", true), () -> useless).resolveSigned(SIGNED).security());
        }
    }

    @Test
    public void testOutdatedKeysRefuseNoDomain()
    {
        AtomicInteger loads = new AtomicInteger();
        ValidatingDnsResolver resolver = outdated(new Zone("v=test", "v=test", true), () ->
        {
            loads.incrementAndGet();
            throw new IOException("No network");
        });
        assertEquals(new DnsAnswer(List.of("v=test"), DnsSecurity.UNCHECKED), resolver.resolveSigned(SIGNED));
        assertEquals(new DnsAnswer(List.of("v=test"), DnsSecurity.UNCHECKED), resolver.resolveSigned(SIGNED));
        assertEquals(1, loads.get());
    }

    @Test
    public void testForgedAnswersOnFirstContact()
    {
        HostKeyFingerprint host = HostKeyFingerprint.of(new HostKey(SigningKeyPair.generate().publicKey(), 0));
        String record = new DnsRecord("127.0.0.1", 7700, false, CryptographyParameters.DEFAULT, List.of(host)).toString();
        ServerResolver resolver = new ServerResolver(new DnsResolverInterface()
        {
            @Override
            public List<String> resolveTxt(String name)
            {
                return List.of(record);
            }

            @Override
            public DnsAnswer resolveSigned(String name)
            {
                return new DnsAnswer(List.of(record), DnsSecurity.BOGUS);
            }
        });

        assertNull(resolver.getDnsSecurity("example.com"));
        assertVerification(VerificationException.Reason.DNS_MISMATCH, () -> resolver.resolveRecord("example.com"));
        assertEquals(DnsSecurity.BOGUS, resolver.getDnsSecurity("example.com"));
        assertVerification(VerificationException.Reason.DNS_MISMATCH, () -> resolver.acceptHostKeys("example.com", List.of(host)));

        resolver.getHostKeyStore().setPinnedKeys("example.com", List.of(host));
        assertEquals(List.of(host), resolver.resolveRecord("example.com").keys());
    }

    @Test
    public void testUnprovenAbsenceIsNoForgery()
    {
        ServerResolver resolver = new ServerResolver(new DnsResolverInterface()
        {
            @Override
            public List<String> resolveTxt(String name)
            {
                return List.of();
            }

            @Override
            public DnsAnswer resolveSigned(String name)
            {
                return new DnsAnswer(List.of(), DnsSecurity.BOGUS);
            }
        });

        assertError(StandardError.SERVER_UNAVAILABLE, () -> resolver.resolveRecord("example.com"));
        assertEquals(List.of(), resolver.getHostKeyStore().getPinnedKeys("example.com"));
    }

    private static ValidatingDnsResolver resolver(Zone zone)
    {
        return new ValidatingDnsResolver(name -> List.of(zone.shown), () -> zone, List.of(anchor(zoneKey)), ValidatingDnsResolverTest::unused);
    }

    private static ValidatingDnsResolver outdated(Zone zone, ValidatingDnsResolver.AnchorSource source)
    {
        DNSKEYRecord former = new DNSKEYRecord(zoneKey.getName(), DClass.IN, 3600, 257, 3, DNSSEC.Algorithm.ECDSAP256SHA256, new byte[64]);
        return new ValidatingDnsResolver(name -> List.of(zone.shown), () -> zone, List.of(anchor(former)), source);
    }

    private static byte[] unused()
    {
        throw new AssertionError("The keys are not outdated");
    }

    private static DSRecord anchor(DNSKEYRecord key)
    {
        return new DSRecord(key.getName(), DClass.IN, 3600, DNSSEC.Digest.SHA256, key);
    }

    private static byte[] list(Instant from, Instant until)
    {
        DSRecord anchor = anchor(zoneKey);
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <TrustAnchor id="test" source="test">
                    <Zone>%s</Zone>
                    <KeyDigest id="test" validFrom="%s"%s>
                        <KeyTag>%d</KeyTag>
                        <Algorithm>%d</Algorithm>
                        <DigestType>%d</DigestType>
                        <Digest>%s</Digest>
                    </KeyDigest>
                </TrustAnchor>
                """.formatted(anchor.getName(), from.atOffset(ZoneOffset.UTC), until == null ? "" : " validUntil=\"" + until.atOffset(ZoneOffset.UTC) + "\"",
                anchor.getFootprint(), anchor.getAlgorithm(), anchor.getDigestID(), HexFormat.of().formatHex(anchor.getDigest())).getBytes(StandardCharsets.UTF_8);
    }

    private record Zone(String shown, String signed, boolean signatures) implements Resolver
    {
        @Override
        public CompletionStage<Message> sendAsync(Message query, Executor executor)
        {
            Record question = query.getQuestion();
            Message answer = new Message(query.getHeader().getID());
            answer.getHeader().setFlag(Flags.QR);
            answer.addRecord(question, Section.QUESTION);
            List<Record> records = new ArrayList<>();
            try
            {
                if(question.getType() == Type.TXT)
                {
                    records.add(new TXTRecord(question.getName(), DClass.IN, 3600, this.shown));
                    if(question.getName().subdomain(zoneKey.getName()))
                    {
                        records.add(sign(new TXTRecord(question.getName(), DClass.IN, 3600, this.signed)));
                    }
                }
                else if(question.getType() == Type.DNSKEY)
                {
                    DNSKEYRecord key = new DNSKEYRecord(question.getName(), DClass.IN, 3600, 257, 3, DNSSEC.Algorithm.ECDSAP256SHA256, keys.getPublic());
                    records.add(key);
                    records.add(sign(key));
                }
            }
            catch(DNSSEC.DNSSECException e)
            {
                throw new IllegalStateException(e);
            }

            records.stream().filter(record -> this.signatures || !(record instanceof RRSIGRecord)).forEach(record -> answer.addRecord(record, Section.ANSWER));
            return CompletableFuture.completedFuture(answer);
        }

        private static RRSIGRecord sign(Record record) throws DNSSEC.DNSSECException
        {
            Instant now = Instant.now();
            return DNSSEC.sign(new RRset(record), zoneKey, keys.getPrivate(), now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS));
        }

        @Override
        public CompletionStage<Message> sendAsync(Message query)
        {
            return this.sendAsync(query, Runnable::run);
        }

        @Override
        public void setPort(int port)
        {
        }

        @Override
        public void setTCP(boolean flag)
        {
        }

        @Override
        public void setIgnoreTruncation(boolean flag)
        {
        }

        @Override
        public void setEDNS(int version, int payloadSize, int flags, List<EDNSOption> options)
        {
        }

        @Override
        public void setTSIGKey(TSIG key)
        {
        }

        @Override
        public void setTimeout(Duration timeout)
        {
        }
    }
}
