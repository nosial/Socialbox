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

package net.nosial.socialbox.server.classes;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.protocol.PeerAttestation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

public final class PeerAttestations
{
    private static final Logger log = LoggerFactory.getLogger(PeerAttestations.class);

    private static final ScopedValue<Attested> CURRENT = ScopedValue.newInstance();
    private static final Cache<String, Boolean> TRUSTED = Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(Duration.ofMinutes(10)).build();
    private static final Cache<String, String> ADDRESSES = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(Duration.ofMinutes(15)).build();

    /**
     * An attested caller.
     *
     * @param domain The domain that forwarded the request.
     * @param client That domain's pseudonym of the user.
     */
    public record Attested(String domain, String client)
    {
    }

    /**
     * Makes this server's attestation for a request it forwards for one of its users.
     *
     * @param target The target domain.
     * @param account The user's account.
     * @param method The method.
     * @param path The path.
     * @param body The body, may be null.
     * @return The {@code Socialbox-Peer} header value.
     */
    public static String attest(String target, UUID account, String method, String path, byte[] body)
    {
        byte[] pseudonym = Cryptography.hmac(ServerIdentity.getInternalKey(), LpWriter.label(DomainLabel.PEER_ATTESTATION)
                .str(account.toString()).str(target.toLowerCase(Locale.ROOT)).toByteArray());
        return PeerAttestation.create(ServerIdentity.getDomain(), target, HexFormat.of().formatHex(pseudonym, 0, 16), method, path, body,
                Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_CLOCK_SKEW), ServerIdentity.getHostKeyPair()).toHeader();
    }

    /**
     * Checks a request's attestation.
     *
     * @param header The {@code Socialbox-Peer} header, may be null.
     * @param method The request's method.
     * @param path The request's path.
     * @param body The request's body, may be null (bulk data binds no body).
     * @param connection The address the request came from.
     * @return The attested caller, or null if there is no valid attestation.
     */
    public static Attested verify(String header, String method, String path, byte[] body, InetAddress connection)
    {
        if(header == null)
        {
            return null;
        }

        PeerAttestation attestation = PeerAttestation.fromHeader(header);
        if(attestation == null || attestation.domain().equalsIgnoreCase(ServerIdentity.getDomain()))
        {
            return null;
        }

        String domain = attestation.domain().toLowerCase(Locale.ROOT);
        String trustKey = domain + "|" + attestation.hostKey();
        Boolean trusted = TRUSTED.getIfPresent(trustKey);
        if(Boolean.FALSE.equals(trusted) || !Admission.admit(() -> attestation.verify(ServerIdentity.getDomain(), method, path, body,
                System.currentTimeMillis(), Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_CLOCK_SKEW))))
        {
            return null;
        }

        if(trusted == null)
        {
            try
            {
                RateLimiter.acquireNetwork("attestations", connection, Configuration.getRateLimitsConfiguration().remoteSessionsPerMinute(), 60);
                trusted = Federation.isTrustedHostKey(domain, attestation.hostKey());
            }
            catch(SocialboxException e)
            {
                return null;
            }
            catch(RuntimeException e)
            {
                log.debug("Cannot check the host key of {} for an attestation", domain, e);
                trusted = false;
            }

            TRUSTED.put(trustKey, trusted);
        }

        if(!trusted)
        {
            return null;
        }

        if(connection != null)
        {
            ADDRESSES.put(connection.getHostAddress(), domain);
        }

        return new Attested(domain, attestation.client());
    }

    /**
     * Runs work as an attested caller.
     *
     * @param attested The caller, may be null for none.
     * @param work The work.
     * @param <T> The result type.
     * @return The work's result.
     */
    public static <T> T within(Attested attested, Supplier<T> work)
    {
        return attested == null ? work.get() : ScopedValue.where(CURRENT, attested).call(work::get);
    }

    /**
     * Returns the attested caller of the current request.
     *
     * @return The caller, or null.
     */
    public static Attested current()
    {
        return CURRENT.isBound() ? CURRENT.get() : null;
    }

    /**
     * Returns the domain a network address recently forwarded attested requests for. Such an address is a peer
     * server, held to the peer connection limits instead of one network's.
     *
     * @param address The address.
     * @return The domain, or null.
     */
    public static String peerOf(InetAddress address)
    {
        return address == null ? null : ADDRESSES.getIfPresent(address.getHostAddress());
    }

    /**
     * Returns how many times a single network's budget a whole peer domain gets.
     *
     * @return The factor.
     */
    public static int peerScale()
    {
        return Configuration.getRateLimitsConfiguration().peerScale();
    }

    /**
     * Returns the key a caller is counted under for budgets by network, which is the attested user of a peer domain or
     * the network address (an IPv6 /64).
     *
     * @param ipKey The key the address alone would be counted under, may be null (exempt).
     * @return The key, or null for an exempt or unknown caller.
     */
    static String networkKey(String ipKey)
    {
        Attested attested = current();
        return attested != null ? "peer/" + attested.domain() + "/" + attested.client() : ipKey;
    }

    /**
     * Returns the key of the budget an attested caller's whole domain shares, or null if the caller is not attested.
     *
     * @return The key.
     */
    static String domainKey()
    {
        Attested attested = current();
        return attested == null ? null : "peer/" + attested.domain();
    }
}
