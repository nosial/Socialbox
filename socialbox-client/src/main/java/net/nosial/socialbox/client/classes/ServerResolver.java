package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.client.classes.resolvers.JndiDnsResolver;
import net.nosial.socialbox.client.classes.stores.MemoryHostKeyStore;
import net.nosial.socialbox.client.interfaces.DnsResolverInterface;
import net.nosial.socialbox.client.interfaces.HostKeyStoreInterface;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.server.DnsRecord;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.objects.server.HostKeyEndorsement;
import net.nosial.socialbox.objects.server.ServerInfo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ServerResolver
{
    public static final String DNS_SERVER_ENVIRONMENT = "SOCIALBOX_DNS_SERVER";
    private static final long CACHE_TTL = 600_000L;
    private static final int LOCK_STRIPES = 64;
    private static final int MAX_HOST_KEYS = 4;
    private static volatile ServerResolver defaultResolver;
    private final DnsResolverInterface dnsResolver;
    private final Map<String, String> mocks;
    private final Map<String, CachedRecord> cache;
    private final Object[] locks;
    private volatile HostKeyStoreInterface hostKeyStore;

    /**
     * Creates a resolver that pins host keys in memory.
     *
     * @param dnsResolver The DNS resolver.
     */
    public ServerResolver(DnsResolverInterface dnsResolver)
    {
        this(dnsResolver, new ConcurrentHashMap<>(), new MemoryHostKeyStore());
    }

    /**
     * Creates a resolver with the specified DNS resolver, mock TXT records, and host key store.
     *
     * @param dnsResolver The DNS resolver used for TXT record lookups.
     * @param mocks The mock records used instead of DNS for matching domains.
     * @param hostKeyStore The store used to keep pinned host keys.
     */
    private ServerResolver(DnsResolverInterface dnsResolver, Map<String, String> mocks, HostKeyStoreInterface hostKeyStore)
    {
        this.dnsResolver = dnsResolver;
        this.mocks = mocks;
        this.cache = new ConcurrentHashMap<>();
        this.locks = new Object[LOCK_STRIPES];
        for(int i = 0; i < LOCK_STRIPES; i++)
        {
            this.locks[i] = new Object();
        }

        this.hostKeyStore = hostKeyStore;
    }

    /**
     * Returns a resolver that asks the same DNS (and shares this one's mocks) but pins host keys in another store, for
     * a client that keeps its pins apart.
     *
     * @param hostKeyStore The store.
     * @return The resolver.
     */
    public ServerResolver withHostKeyStore(HostKeyStoreInterface hostKeyStore)
    {
        return new ServerResolver(this.dnsResolver, this.mocks, hostKeyStore);
    }

    /**
     * Returns the shared default resolver, which uses the nameserver of {@value #DNS_SERVER_ENVIRONMENT} if set and
     * the system's nameservers otherwise.
     *
     * @return The default resolver.
     */
    public static ServerResolver getDefault()
    {
        if(defaultResolver == null)
        {
            synchronized(ServerResolver.class)
            {
                if(defaultResolver == null)
                {
                    String nameserver = System.getProperty(DNS_SERVER_ENVIRONMENT, System.getenv(DNS_SERVER_ENVIRONMENT));
                    defaultResolver = new ServerResolver(new JndiDnsResolver(nameserver));
                }
            }
        }

        return defaultResolver;
    }

    /**
     * Returns where pinned host keys are kept.
     *
     * @return The store.
     */
    public HostKeyStoreInterface getHostKeyStore()
    {
        return this.hostKeyStore;
    }

    /**
     * Replaces where pinned host keys are kept (in memory by default).
     *
     * @param hostKeyStore The store.
     */
    public void setHostKeyStore(HostKeyStoreInterface hostKeyStore)
    {
        this.hostKeyStore = hostKeyStore;
    }

    /**
     * Adds a mock record that is used instead of DNS for a domain.
     *
     * @param domain The domain.
     * @param txt The record text.
     */
    public void addMock(String domain, String txt)
    {
        String key = domain.toLowerCase(Locale.ROOT);
        this.mocks.put(key, txt);
        this.cache.remove(key);
    }

    /**
     * Loads mock records from a file with one {@code <domain> <TXT record>} per line; blank lines and lines starting
     * with {@code #} are skipped.
     *
     * @param path The file.
     * @return The number of mocks loaded.
     * @throws SocialboxException If the file cannot be read or a line is malformed.
     */
    public int loadMocks(Path path)
    {
        List<String> lines;
        try
        {
            lines = Files.readAllLines(path);
        }
        catch(IOException e)
        {
            throw new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, "Failed to read " + path, e);
        }

        int loaded = 0;
        for(String line : lines)
        {
            String trimmed = line.strip();
            if(trimmed.isEmpty() || trimmed.startsWith("#"))
            {
                continue;
            }

            int separator = trimmed.indexOf(' ');
            if(separator <= 0)
            {
                throw new SocialboxException(StandardError.BAD_REQUEST, String.format("Malformed DNS mock line in %s: %s", path, line));
            }

            this.addMock(trimmed.substring(0, separator), trimmed.substring(separator + 1).strip());
            loaded++;
        }

        return loaded;
    }

    /**
     * Forgets the cached record of a domain, for example after a handshake was signed by an unknown key.
     *
     * @param domain The domain.
     */
    public void invalidate(String domain)
    {
        this.cache.remove(domain.toLowerCase(Locale.ROOT));
    }

    /**
     * Resolves the DNS record of a domain.
     *
     * @param domain The domain.
     * @return The record.
     * @throws SocialboxException If the domain has no valid record, or more than one.
     */
    public DnsRecord resolveRecord(String domain)
    {
        if(!Validate.domain(domain))
        {
            throw new TransportException(StandardError.SERVER_UNAVAILABLE, String.format("Invalid domain '%s'", domain));
        }

        String mock = this.mocks.get(domain);
        if(mock != null)
        {
            return parse(domain, mock);
        }

        CachedRecord cached = this.cache.get(domain);
        if(cached != null && cached.expires() > System.currentTimeMillis())
        {
            return cached.record();
        }

        List<String> records = this.dnsResolver.resolveTxt(Protocol.DNS_PREFIX + domain).stream()
                .map(String::strip)
                .filter(txt -> txt.replace(" ", "").startsWith("v=" + Protocol.DNS_VERSION + ";"))
                .distinct()
                .toList();

        if(records.isEmpty())
        {
            throw new TransportException(StandardError.SERVER_UNAVAILABLE, String.format("%s does not publish a Socialbox DNS record", domain));
        }

        if(records.size() > 1)
        {
            throw new TransportException(StandardError.SERVER_UNAVAILABLE, String.format("%s publishes more than one Socialbox DNS record", domain));
        }

        DnsRecord record = parse(domain, records.getFirst());
        this.cache.put(domain, new CachedRecord(record, System.currentTimeMillis() + CACHE_TTL));
        return record;
    }

    /**
     * Parses a domain's record; a malformed one means the server cannot be reached safely.
     */
    private static DnsRecord parse(String domain, String text)
    {
        try
        {
            return DnsRecord.parse(text);
        }
        catch(IllegalArgumentException e)
        {
            throw new TransportException(StandardError.SERVER_UNAVAILABLE, String.format("The DNS record of %s is malformed: %s", domain, e.getMessage()), e);
        }
    }

    /**
     * Verifies that a server's signed information matches its domain's DNS record and a trusted host key.
     *
     * @param domain The domain the client resolved.
     * @param record The DNS record of the domain.
     * @param information The information the server presented.
     * @throws SocialboxException If anything differs or the signature is not made by a trusted key.
     */
    public void verify(String domain, DnsRecord record, ServerInfo information)
    {
        if(information == null)
        {
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, "The server did not present its information");
        }

        if(!domain.equals(information.domain()))
        {
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, String.format("The server at the address of %s claims to serve %s", domain, information.domain()));
        }

        if(!Protocol.isCompatible(information.protocol()))
        {
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, String.format("The server of %s speaks protocol version %s", domain, information.protocol()));
        }

        if(!record.crypto().equals(information.crypto()))
        {
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, String.format("The algorithms the server of %s requires differ from its DNS record", domain));
        }

        if(!record.publishesExactly(information.keys()))
        {
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, String.format("The host keys the server of %s presents differ from its DNS record", domain));
        }

        if(!isActiveKey(record, information.hostKey()))
        {
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, String.format("The server information of %s is not signed by a key published in DNS", domain));
        }

        if(!information.verifySignature())
        {
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, String.format("The server information of %s has an invalid signature", domain));
        }

        if(!information.hasPropertiesWithinBounds())
        {
            throw new IllegalArgumentException(String.format("The server of %s publishes properties outside the protocol's bounds", domain));
        }

        if(information.issued() > System.currentTimeMillis() + ProtocolConstant.MAX_CLOCK_SKEW.getValue())
        {
            throw new IllegalArgumentException(String.format("The server information of %s is issued in the future", domain));
        }

        // An old signed copy replayed over a plain connection could hold back properties or capabilities
        if(System.currentTimeMillis() - information.issued() > ProtocolConstant.SERVER_INFO_MAX_AGE.getValue())
        {
            throw new IllegalArgumentException(String.format("The server information of %s is older than the protocol allows", domain));
        }

        // Each endorsement costs a signature check, and a domain publishes at most four keys to endorse
        if(information.endorsements() != null && information.endorsements().size() > MAX_HOST_KEYS)
        {
            throw new IllegalArgumentException(String.format("The server information of %s carries too many endorsements", domain));
        }

        if(!this.isTrusted(domain, record, information.hostKey(), information.endorsements()))
        {
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, String.format("The host key of %s changed without an endorsement by a pinned key", domain));
        }
    }

    /**
     * Returns whether this resolver trusts a host key of a domain: the record publishes it (by fingerprint) and it is
     * pinned, or endorsed by a pinned key, in which case it is pinned too. A domain seen for the first time, or whose
     * pinned keys all expired, has the record's fingerprints pinned.
     *
     * @param domain The domain.
     * @param record The domain's DNS record.
     * @param key The host key.
     * @param endorsements Endorsements the domain's server presented, may be null.
     * @return True if trusted.
     */
    public boolean isTrusted(String domain, DnsRecord record, TypedKey key, List<HostKeyEndorsement> endorsements)
    {
        long now = System.currentTimeMillis();
        HostKeyFingerprint published = key == null ? null : record.getActiveKey(key, now);
        if(published == null)
        {
            return false;
        }

        synchronized(this.locks[(domain.hashCode() & 0x7fffffff) % LOCK_STRIPES])
        {
            List<HostKeyFingerprint> pinned = this.hostKeyStore.getPinnedKeys(domain).stream().filter(pin -> !pin.isExpired(now)).toList();
            if(pinned.isEmpty())
            {
                // First contact, or every pinned key expired: nothing is left to check the record against
                this.hostKeyStore.setPinnedKeys(domain, record.getActiveKeys(now));
                return true;
            }

            if(pinned.stream().anyMatch(pin -> pin.matches(key)))
            {
                return true;
            }

            for(HostKeyEndorsement endorsement : endorsements == null ? List.<HostKeyEndorsement>of() : endorsements)
            {
                if(endorsement != null && domain.equals(endorsement.domain()) && key.equals(endorsement.key()) &&
                        pinned.stream().anyMatch(pin -> pin.matches(endorsement.endorser())) && endorsement.verifySignature())
                {
                    List<HostKeyFingerprint> updated = new ArrayList<>(this.hostKeyStore.getPinnedKeys(domain));
                    updated.add(published);
                    this.hostKeyStore.setPinnedKeys(domain, updated);
                    return true;
                }
            }

            return false;
        }
    }

    /**
     * Returns whether a host key of a domain is trusted: published in its DNS record and pinned.
     *
     * @param domain The domain.
     * @param key The key.
     * @return True if trusted.
     * @throws SocialboxException If the domain has no valid record.
     */
    public boolean isTrustedKey(String domain, TypedKey key)
    {
        return key != null && this.isTrusted(domain, this.resolveRecord(domain), key, List.of());
    }

    /**
     * Returns whether a key is one of a record's active host keys.
     *
     * @param record The DNS record.
     * @param key The key.
     * @return True if the key is published and not expired.
     */
    public static boolean isActiveKey(DnsRecord record, TypedKey key)
    {
        return key != null && record.getActiveKey(key, System.currentTimeMillis()) != null;
    }

    /**
     * A cached DNS record.
     *
     * @param record The record.
     * @param expires When the entry expires, in milliseconds.
     */
    private record CachedRecord(DnsRecord record, long expires)
    {
    }
}
