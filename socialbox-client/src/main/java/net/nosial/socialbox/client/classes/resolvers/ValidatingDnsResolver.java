/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.client.classes.resolvers;

import net.nosial.socialbox.client.enums.DnsSecurity;
import net.nosial.socialbox.client.interfaces.DnsResolverInterface;
import net.nosial.socialbox.client.objects.DnsAnswer;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xbill.DNS.DClass;
import org.xbill.DNS.DNSKEYRecord;
import org.xbill.DNS.DNSSEC;
import org.xbill.DNS.DSRecord;
import org.xbill.DNS.ExtendedResolver;
import org.xbill.DNS.Flags;
import org.xbill.DNS.Message;
import org.xbill.DNS.Name;
import org.xbill.DNS.RRSIGRecord;
import org.xbill.DNS.Rcode;
import org.xbill.DNS.Record;
import org.xbill.DNS.Resolver;
import org.xbill.DNS.ResolverConfig;
import org.xbill.DNS.Section;
import org.xbill.DNS.SimpleResolver;
import org.xbill.DNS.TXTRecord;
import org.xbill.DNS.Type;
import org.xbill.DNS.dnssec.ValidatingResolver;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

public final class ValidatingDnsResolver implements DnsResolverInterface
{
    private static final List<DSRecord> ROOT_ANCHORS = List.of(
            anchor(Name.root, 20326, DNSSEC.Algorithm.RSASHA256, DNSSEC.Digest.SHA256, "E06D44B80B8F1D39A95C0B0D7C65D08458E880409BBC683457104237C7F8EC8D"),
            anchor(Name.root, 38696, DNSSEC.Algorithm.RSASHA256, DNSSEC.Digest.SHA256, "683D2D0ACB8C9B712A1948B27F741219298D0A450D612C483AF444A4C0FB2B16"));
    private static final String ANCHORS_URL = "https://data.iana.org/root-anchors/root-anchors.xml";
    private static final int ANCHORS_MAX_BYTES = 1 << 16;
    private static final long ANCHORS_RETRY_NANOS = TimeUnit.DAYS.toNanos(1);
    private static final Duration QUERY_TIMEOUT = Duration.ofSeconds(2);
    private static final long TIMEOUT_SECONDS = 8;
    private static final int DNS_PORT = 53;

    private final DnsResolverInterface plain;
    private final HeadSource head;
    private final AnchorSource source;
    private volatile List<DSRecord> anchors;
    private Long loaded;

    /**
     * Creates a resolver.
     *
     * @param nameserver The nameserver as {@code host[:port]}, or null to use the system's nameservers.
     */
    public ValidatingDnsResolver(String nameserver)
    {
        this(new JndiDnsResolver(nameserver), () -> connect(nameserver == null || nameserver.isBlank() ? null : nameserver.strip()), ROOT_ANCHORS, ValidatingDnsResolver::download);
    }

    /**
     * Creates a resolver with other parts, for tests.
     *
     * @param plain Answers lookups that are not checked.
     * @param head Makes the resolver signed answers come from.
     * @param anchors The trusted keys, all of one zone.
     * @param source Loads the zone's current keys, for when none of the trusted ones is among them.
     */
    ValidatingDnsResolver(DnsResolverInterface plain, HeadSource head, List<DSRecord> anchors, AnchorSource source)
    {
        this.plain = plain;
        this.head = head;
        this.anchors = anchors;
        this.source = source;
    }

    @Override
    public List<String> resolveTxt(String name)
    {
        return this.plain.resolveTxt(name);
    }

    @Override
    public DnsAnswer resolveSigned(String name)
    {
        try
        {
            while(true)
            {
                List<DSRecord> trusted = this.anchors;
                // Made anew each time, since a device changes networks and with them its DNS servers
                Resolver source = this.head.open();
                ValidatingResolver validating = new ValidatingResolver(source);
                validating.loadTrustAnchors(new ByteArrayInputStream(trusted.stream().map(anchor -> anchor + "\n").collect(Collectors.joining()).getBytes(StandardCharsets.US_ASCII)));
                Message answer = send(validating, new Name(name, Name.root), Type.TXT);
                int code = answer.getRcode();
                if(code == Rcode.NOERROR || code == Rcode.NXDOMAIN)
                {
                    return new DnsAnswer(texts(answer), answer.getHeader().getFlag(Flags.AD) ? DnsSecurity.SIGNED : DnsSecurity.UNSIGNED);
                }

                // Without signatures even at the root, the DNS server left them out and nothing speaks against the domain
                List<Record> keys = send(source, trusted.getFirst().getName(), Type.DNSKEY).getSection(Section.ANSWER);
                List<Integer> signers = keys.stream().filter(RRSIGRecord.class::isInstance).map(signature -> ((RRSIGRecord) signature).getFootprint()).toList();
                if(signers.isEmpty())
                {
                    break;
                }

                // A key that was replaced stays published for a while and signs nothing any more, so it does not count
                if(keys.stream().anyMatch(key -> key instanceof DNSKEYRecord dnskey && signers.contains(dnskey.getFootprint()) &&
                        trusted.stream().anyMatch(anchor -> matches(anchor, dnskey))))
                {
                    return new DnsAnswer(this.plain.resolveTxt(name), DnsSecurity.BOGUS);
                }

                // The trusted keys are outdated, which is no fault of the domain
                if(!this.refresh(trusted))
                {
                    break;
                }
            }
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
        catch(IOException | ExecutionException | TimeoutException e)
        {
            // Whoever can hold answers back could leave the signatures out as well
        }

        return new DnsAnswer(this.plain.resolveTxt(name), DnsSecurity.UNCHECKED);
    }

    /**
     * Loads the zone's current keys, at most once a day.
     *
     * @param outdated The keys the caller used.
     * @return True if there are other keys now.
     */
    private synchronized boolean refresh(List<DSRecord> outdated) throws InterruptedException
    {
        if(this.anchors != outdated)
        {
            return true; // another lookup loaded them meanwhile
        }

        if(this.loaded != null && System.nanoTime() - this.loaded < ANCHORS_RETRY_NANOS)
        {
            return false;
        }

        this.loaded = System.nanoTime();
        try
        {
            List<DSRecord> current = parse(this.source.load(), outdated.getFirst().getName());
            if(current.isEmpty())
            {
                return false;
            }

            this.anchors = current;
            return true;
        }
        catch(IOException e)
        {
            return false;
        }
    }

    /**
     * Reads a list of trust anchors in the format of RFC 9718.
     *
     * @param xml The list.
     * @param zone The zone whose keys are wanted.
     * @return The zone's keys that are valid now.
     * @throws IOException If the list is malformed.
     */
    private static List<DSRecord> parse(byte[] xml, Name zone) throws IOException
    {
        try
        {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            Element root = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml)).getDocumentElement();
            List<DSRecord> anchors = new ArrayList<>();
            if(!zone.equals(Name.fromString(text(root, "Zone"), Name.root)))
            {
                return anchors;
            }

            OffsetDateTime now = OffsetDateTime.now();
            NodeList digests = root.getElementsByTagName("KeyDigest");
            for(int i = 0; i < digests.getLength(); i++)
            {
                Element digest = (Element) digests.item(i);
                String until = digest.getAttribute("validUntil");
                int type = Integer.parseInt(text(digest, "DigestType"));
                if((type == DNSSEC.Digest.SHA256 || type == DNSSEC.Digest.SHA384) && !OffsetDateTime.parse(digest.getAttribute("validFrom")).isAfter(now) &&
                        (until.isEmpty() || OffsetDateTime.parse(until).isAfter(now)))
                {
                    anchors.add(anchor(zone, Integer.parseInt(text(digest, "KeyTag")), Integer.parseInt(text(digest, "Algorithm")), type, text(digest, "Digest")));
                }
            }

            return List.copyOf(anchors);
        }
        catch(Exception e)
        {
            throw new IOException("Malformed trust anchors", e);
        }
    }

    /**
     * Retrieves and returns the textual content of the first XML element with a specified tag name
     * within a given parent element.
     *
     * @param parent The parent XML element to search within.
     * @param name The tag name of the XML element whose text content is to be extracted.
     * @return The text content of the first matching XML element, with leading and trailing whitespace removed.
     */
    private static String text(Element parent, String name)
    {
        return parent.getElementsByTagName(name).item(0).getTextContent().strip();
    }

    /**
     * Creates a DSRecord (Delegation Signer record) using the provided parameters.
     *
     * @param zone The DNS zone to which the DSRecord belongs.
     * @param tag The key tag associated with the DNSKEY record.
     * @param algorithm The cryptographic algorithm used with the DNSKEY record.
     * @param type The digest type used to generate the digest.
     * @param digest The hexadecimal representation of the digest value.
     * @return A {@code DSRecord} constructed with the given parameters.
     */
    private static DSRecord anchor(Name zone, int tag, int algorithm, int type, String digest)
    {
        return new DSRecord(zone, DClass.IN, 0, tag, algorithm, type, HexFormat.of().parseHex(digest));
    }

    /**
     * Determines whether the provided {@code DNSKEYRecord} matches the given {@code DSRecord}
     * based on their algorithm and digest values.
     *
     * @param anchor The {@code DSRecord} to compare against.
     * @param key The {@code DNSKEYRecord} to be matched with the {@code DSRecord}.
     * @return {@code true} if the algorithm and digest of the {@code DNSKEYRecord} match
     *         those of the {@code DSRecord}; otherwise {@code false}.
     */
    private static boolean matches(DSRecord anchor, DNSKEYRecord key)
    {
        return anchor.getAlgorithm() == key.getAlgorithm() &&
                Arrays.equals(anchor.getDigest(), new DSRecord(key.getName(), DClass.IN, 0, anchor.getDigestID(), key).getDigest());
    }

    /**
     * Downloads a byte array from the specified URL with a timeout and size limit.
     *
     * @return A byte array representing the response body from the server at the specified URL.
     * @throws IOException If an I/O error occurs during the HTTP transaction or if the response status code is not 200.
     * @throws InterruptedException If the operation is interrupted while waiting for the HTTP response.
     */
    private static byte[] download() throws IOException, InterruptedException
    {
        try(HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(TIMEOUT_SECONDS)).build())
        {
            HttpResponse<byte[]> response = client.send(HttpRequest.newBuilder(URI.create(ANCHORS_URL)).timeout(Duration.ofSeconds(TIMEOUT_SECONDS)).build(),
                    HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), ANCHORS_MAX_BYTES));
            if(response.statusCode() != 200)
            {
                throw new IOException("HTTP " + response.statusCode());
            }

            return response.body();
        }
    }

    /**
     * Sends a DNS query asynchronously using the provided {@code Resolver} and waits for the response.
     *
     * @param resolver The {@code Resolver} instance used to send the DNS query.
     * @param name The {@code Name} object representing the DNS name being queried.
     * @param type The record type of the DNS query (e.g., A, AAAA, TXT, etc.).
     * @return The {@code Message} object containing the response from the DNS server.
     * @throws InterruptedException If the thread is interrupted while waiting for the response.
     * @throws ExecutionException If the asynchronous computation throws an exception.
     * @throws TimeoutException If the request times out while waiting for the response.
     */
    private static Message send(Resolver resolver, Name name, int type) throws InterruptedException, ExecutionException, TimeoutException
    {
        return resolver.sendAsync(Message.newQuery(Record.newRecord(name, type, DClass.IN))).toCompletableFuture().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * Extracts all TXT record text content from the given DNS {@code Message} object.
     *
     * @param answer The DNS {@code Message} containing potential TXT records in its ANSWER section.
     * @return A {@code List} of strings where each string represents the concatenated text
     *         of a TXT record found in the ANSWER section of the provided {@code Message}.
     */
    private static List<String> texts(Message answer)
    {
        return answer.getSection(Section.ANSWER).stream().filter(TXTRecord.class::isInstance).map(record ->
        {
            ByteArrayOutputStream text = new ByteArrayOutputStream();
            ((TXTRecord) record).getStringsAsByteArrays().forEach(text::writeBytes);
            return text.toString(StandardCharsets.UTF_8);
        }).toList();
    }

    /**
     * Creates a {@code Resolver} for DNS queries. If a nameserver is specified,
     * the method attempts to connect to the provided server. If no nameserver is
     * specified, the system's default nameservers are used.
     *
     * @param nameserver The nameserver specified as {@code host[:port]}, or {@code null}
     *                   to use the system's default nameservers.
     * @return A {@code Resolver} instance for handling DNS queries.
     * @throws UnknownHostException If the specified nameserver is unresolved and cannot be connected to.
     */
    private static Resolver connect(String nameserver) throws UnknownHostException
    {
        Resolver resolver;
        if(nameserver == null)
        {
            ResolverConfig.refresh();
            resolver = new ExtendedResolver();
        }
        else
        {
            // host, host:port, [v6]:port or a bare v6 address
            int colon = nameserver.lastIndexOf(':');
            boolean port = colon > 0 && (nameserver.indexOf(':') == colon || nameserver.charAt(colon - 1) == ']');
            String host = (port ? nameserver.substring(0, colon) : nameserver).replace("[", "").replace("]", "");
            InetSocketAddress address = new InetSocketAddress(host, port ? Integer.parseInt(nameserver.substring(colon + 1)) : DNS_PORT);
            if(address.isUnresolved())
            {
                throw new UnknownHostException(host);
            }

            resolver = new SimpleResolver(address);
        }

        resolver.setTimeout(QUERY_TIMEOUT);
        return resolver;
    }

    @FunctionalInterface
    interface HeadSource
    {
        Resolver open() throws IOException;
    }

    @FunctionalInterface
    interface AnchorSource
    {
        byte[] load() throws IOException, InterruptedException;
    }
}
