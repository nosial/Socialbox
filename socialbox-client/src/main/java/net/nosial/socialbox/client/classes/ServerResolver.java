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

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.client.objects.DnsAnswer;
import net.nosial.socialbox.client.enums.DnsSecurity;
import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.client.classes.resolvers.ValidatingDnsResolver;
import net.nosial.socialbox.client.classes.stores.MemoryHostKeyStore;
import net.nosial.socialbox.client.interfaces.DnsResolverInterface;
import net.nosial.socialbox.client.interfaces.HostKeyStoreInterface;
import net.nosial.socialbox.enums.EndorsementRole;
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
    public static final int MAX_ENDORSEMENTS = 16;

    private static volatile ServerResolver defaultResolver;
    private final DnsResolverInterface dnsResolver;
    private final Map<String, String> mocks;
    private final Map<String, CachedRecord> cache;
    private final Map<String, DnsSecurity> security;
    private final Map<String, List<HostKeyEndorsement>> former;
    private final Map<String, List<HostKeyFingerprint>> accepted;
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
        this.security = new ConcurrentHashMap<>();
        this.former = new ConcurrentHashMap<>();
        this.accepted = new ConcurrentHashMap<>();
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
                    defaultResolver = new ServerResolver(new ValidatingDnsResolver(nameserver));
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
     * @throws VerificationException With DNS_MISMATCH if nothing is pinned for the domain and its DNSSEC signatures do not fit.
     */
    public DnsRecord resolveRecord(String domain)
    {
        long now = System.currentTimeMillis();
        return this.resolveRecord(domain, this.hostKeyStore.getPinnedKeys(domain).stream().anyMatch(pin -> !pin.isExpired(now)));
    }

    /**
     * Resolves the DNS record of a domain, using DNSSEC signatures only if the domain is known to have a pinned key.
     *
     * @param domain The domain.
     * @param known Whether the domain has a pinned key.
     * @return The record.
     * @throws SocialboxException If the domain has no valid record, or more than one.
     * @throws VerificationException With DNS_MISMATCH if nothing is pinned for the domain and its DNSSEC signatures do not fit.
     */
    private DnsRecord resolveRecord(String domain, boolean known)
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

        List<String> records = (known ? this.dnsResolver.resolveTxt(Protocol.DNS_PREFIX + domain) : this.resolveSigned(domain)).stream()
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
     * Resolves a domain's record using DNSSEC signatures, which is only done when the domain has no pinned key.
     *
     * @param domain The domain.
     * @return The records.
     * @throws VerificationException With DNS_MISMATCH if the signatures do not fit.
     */
    private List<String> resolveSigned(String domain)
    {
        DnsAnswer answer = this.dnsResolver.resolveSigned(Protocol.DNS_PREFIX + domain);
        this.security.put(domain, answer.security());
        if(answer.security() == DnsSecurity.BOGUS && !answer.records().isEmpty())
        {
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, String.format("The DNS answer for %s is not what the domain signed", domain));
        }

        return answer.records();
    }

    /**
     * Returns what DNSSEC said about a domain's record when its host keys were pinned, for clients that show it.
     *
     * @param domain The domain.
     * @return The state, null if this resolver did not make first contact with it.
     */
    public DnsSecurity getDnsSecurity(String domain)
    {
        return this.security.get(domain.toLowerCase(Locale.ROOT));
    }

    /**
     * Parses a DNS record text into a record object, throwing a transport exception if it is malformed.
     *
     * @param domain The domain.
     * @param text The record text.
     * @return The record.
     * @throws TransportException If the record is malformed.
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
     * @throws VerificationException With DNS_MISMATCH if anything differs, or HOST_KEY_CHANGED if all of it holds but no known
     *                               key endorses the domain's new ones, which {@link #acceptHostKeys} settles.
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

        // Each endorsement costs a signature check
        if(information.endorsements() != null && information.endorsements().size() > MAX_ENDORSEMENTS)
        {
            throw new IllegalArgumentException(String.format("The server information of %s carries too many endorsements", domain));
        }

        if(!this.isTrusted(domain, record, information.hostKey(), information.endorsements()))
        {
            throw VerificationException.hostKeyChanged(domain, this.hostKeyStore.getPinnedKeys(domain), record.getActiveKeys(System.currentTimeMillis()));
        }

        this.former.put(domain, information.endorsements() == null ? List.of() : information.endorsements().stream().filter(endorsement -> endorsement != null &&
                domain.equals(endorsement.domain()) && endorsement.role() == EndorsementRole.FORMER && information.hostKey().equals(endorsement.endorser())).toList());
    }

    /**
     * Returns whether a domain signed with a host key at some time, for a statement it made back then (core section 17.1).
     * That is a trusted key, or a former one the domain's trusted key vouched for up to a later time when this resolver last
     * verified the domain's server information. A former key never signs anything new, so nothing but old statements goes by
     * this.
     *
     * @param domain The domain.
     * @param key The key.
     * @param issued When the statement says it was signed (ms).
     * @return True if it did.
     * @throws SocialboxException If the domain has no valid record.
     */
    public boolean wasTrustedKey(String domain, TypedKey key, long issued)
    {
        return this.isTrustedKey(domain, key) || this.former.getOrDefault(domain, List.of()).stream()
                .anyMatch(endorsement -> issued <= endorsement.until() && endorsement.key().equals(key) && this.isTrustedKey(domain, endorsement.endorser()) && endorsement.verifySignature());
    }

    /**
     * Returns whether this resolver trusts a host key of a domain: the record publishes it (by fingerprint) and it is
     * pinned, or a chain of successors leads to it from a pinned key, in which case it is pinned too. A domain seen for the
     * first time has the record's fingerprints pinned. An expired pin is still one, so a domain whose pinned keys all
     * expired without a successor is one that starts over (core section 4.4).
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
            List<HostKeyFingerprint> pinned = new ArrayList<>(this.hostKeyStore.getPinnedKeys(domain));
            if(pinned.isEmpty())
            {
                // First contact, nothing is there to check the record against
                this.hostKeyStore.setPinnedKeys(domain, record.getActiveKeys(now));
                return true;
            }

            if(pinned.stream().anyMatch(pin -> pin.matches(key)))
            {
                return true;
            }

            // Every round pins what the pinned keys name as successors, until the chain ends
            List<HostKeyEndorsement> successors = new ArrayList<>(endorsements == null ? List.of() : endorsements);
            successors.removeIf(endorsement -> endorsement == null || endorsement.role() != EndorsementRole.SUCCESSOR || !domain.equals(endorsement.domain()));
            while(pinned.stream().noneMatch(pin -> pin.matches(key)))
            {
                HostKeyEndorsement next = successors.stream().filter(endorsement -> record.getActiveKey(endorsement.key(), now) != null &&
                        pinned.stream().noneMatch(pin -> pin.matches(endorsement.key())) && pinned.stream().anyMatch(pin ->
                        pin.matches(endorsement.endorser()) && !pin.isExpired(endorsement.issued())) && endorsement.verifySignature()).findFirst().orElse(null);
                if(next == null)
                {
                    break;
                }

                pinned.add(record.getActiveKey(next.key(), now));
            }

            if(pinned.stream().anyMatch(pin -> pin.matches(key)))
            {
                this.hostKeyStore.setPinnedKeys(domain, pinned);
                return true;
            }

            // Another device of the account accepted these keys already
            List<HostKeyFingerprint> decided = this.accepted.getOrDefault(domain, List.of());
            if(decided.stream().noneMatch(accepted -> accepted.matches(key)))
            {
                return false;
            }

            this.hostKeyStore.setPinnedKeys(domain, decided);
            return true;
        }
    }

    /**
     * Accepts the new host keys of a domain whose server started over, once the user knows the change is genuine, for
     * example from an announcement elsewhere. The earlier keys are forgotten. This trusts the new server only. Accounts,
     * boards and chats the domain held before are not those it holds now.
     *
     * @param domain The domain.
     * @param keys The fingerprints the user was shown ({@link VerificationException#getPresentedKeys()}).
     * @throws VerificationException With DNS_MISMATCH if the domain publishes other keys by now.
     */
    public void acceptHostKeys(String domain, List<HostKeyFingerprint> keys)
    {
        this.invalidate(domain);
        // Taking new keys is a first contact again, whatever is pinned
        List<HostKeyFingerprint> published = this.resolveRecord(domain, false).getActiveKeys(System.currentTimeMillis());
        if(published.isEmpty() || published.size() != keys.size() || !published.containsAll(keys))
        {
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, String.format("%s publishes other host keys than the ones accepted", domain));
        }

        synchronized(this.locks[(domain.hashCode() & 0x7fffffff) % LOCK_STRIPES])
        {
            this.hostKeyStore.setPinnedKeys(domain, published);
            this.former.remove(domain);
        }
    }

    /**
     * Takes in keys the user accepted for a domain on another device. They count only once the domain publishes them and
     * its known keys do not vouch for what it presents.
     *
     * @param domain The domain.
     * @param keys The accepted fingerprints.
     */
    public void addAccepted(String domain, List<HostKeyFingerprint> keys)
    {
        this.accepted.put(domain, List.copyOf(keys));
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
