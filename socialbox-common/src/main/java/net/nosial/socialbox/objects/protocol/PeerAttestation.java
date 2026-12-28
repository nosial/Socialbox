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

package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.Arrays;
import net.nosial.socialbox.classes.encoding.Base64Url;

/**
 * A server's statement that it forwards one request for one of its users. Many users reach another
 * server through their home server (the {@code proxy} function set), so they all arrive from the home server's network
 * address; the attestation lets the receiving server tell them apart and hold the home server to a budget of its own,
 * instead of throttling a whole domain as one network.
 * <p>
 * It is bound to one request (its target, method, path and body hash) and lives at most {@code max_clock_skew} on each
 * side, so it cannot be lifted onto another request. It can never raise anyone's limits without the domain's host key,
 * and it grants nothing else, because what the request may do is still decided by its session. {@code client} is the
 * home server's pseudonym for the user, different for every target, so the target learns no more than that two requests
 * came from the same user of that domain.
 *
 * @param domain The forwarding server's domain.
 * @param target The domain the request is for.
 * @param client The forwarding server's pseudonym of the user, for that target.
 * @param method The HTTP method.
 * @param path The path.
 * @param bodyHash The hash of the body (of the empty body if none).
 * @param issued When it was made (ms).
 * @param expires When it stops being accepted (ms).
 * @param hostKey The forwarding server's host key.
 * @param signature The host key's signature.
 */
public record PeerAttestation(String domain, String target, String client, String method, String path, byte[] bodyHash, long issued, long expires,
                              TypedKey hostKey, byte[] signature) implements SignedInterface
{
    public static final long MAX_LIFETIME = 120_000;
    public static final int MAX_HEADER_LENGTH = 10_240;
    public static final int MAX_CLIENT = 64;

    /**
     * Makes an attestation for a request.
     *
     * @param domain The forwarding server's domain.
     * @param target The target domain.
     * @param client The user's pseudonym for that target.
     * @param method The method.
     * @param path The path.
     * @param body The body, may be null.
     * @param lifetime How long it is valid (ms), at most {@link #MAX_LIFETIME}.
     * @param hostKeyPair The host key pair.
     * @return The signed attestation.
     */
    public static PeerAttestation create(String domain, String target, String client, String method, String path, byte[] body, long lifetime,
                                         SigningKeyPair hostKeyPair)
    {
        long issued = System.currentTimeMillis();
        byte[] bodyHash = Cryptography.hash(body == null ? new byte[0] : body);
        PeerAttestation unsigned = new PeerAttestation(domain, target, client, method, path, bodyHash, issued, issued + Math.min(lifetime, MAX_LIFETIME),
                hostKeyPair.publicKey(), new byte[0]);
        return new PeerAttestation(domain, target, client, method, path, bodyHash, unsigned.issued, unsigned.expires, hostKeyPair.publicKey(),
                hostKeyPair.sign(unsigned.tbs()));
    }

    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.PEER_ATTESTATION)
                .str(this.domain)
                .str(this.target)
                .str(this.client)
                .str(this.method)
                .str(this.path)
                .lp(this.bodyHash)
                .integer(this.issued)
                .integer(this.expires)
                .key(this.hostKey)
                .toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        return this.domain != null && !this.domain.isEmpty() && this.domain.length() <= Validate.MAX_DOMAIN_LENGTH && this.target != null && this.client != null &&
                this.client.length() <= MAX_CLIENT && this.method != null && this.path != null && this.bodyHash != null && this.bodyHash.length == Cryptography.HASH_LENGTH &&
                this.hostKey != null && this.signature != null && this.expires > this.issued && this.expires - this.issued <= MAX_LIFETIME;
    }

    /**
     * Checks the attestation for one request. It must be well formed, current, for this target and exactly this
     * request, and signed by its host key. The caller still checks that the host key is trusted for {@link #domain()}.
     *
     * @param target This server's domain.
     * @param method The request's method.
     * @param path The request's path.
     * @param body The request's body, may be null.
     * @param nowMillis The current time.
     * @param maxClockSkew The verifier's {@code max_clock_skew}.
     * @return True if it holds.
     */
    public boolean verify(String target, String method, String path, byte[] body, long nowMillis, long maxClockSkew)
    {
        return this.isWellFormed() && this.target.equalsIgnoreCase(target) && this.method.equalsIgnoreCase(method) && this.path.equals(path) &&
                this.issued <= nowMillis + maxClockSkew && this.expires + maxClockSkew > nowMillis &&
                Arrays.equals(this.bodyHash, Cryptography.hash(body == null ? new byte[0] : body)) && this.verifySignature();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public TypedKey signer()
    {
        return this.hostKey;
    }

    /**
     * Encodes the attestation for the {@code Socialbox-Peer} header.
     *
     * @return The header value.
     */
    public String toHeader()
    {
        return Base64Url.encode(Codec.encode(Encoding.MSGPACK, this));
    }

    /**
     * Decodes a {@code Socialbox-Peer} header.
     *
     * @param header The header value.
     * @return The attestation, or null if it does not decode.
     */
    public static PeerAttestation fromHeader(String header)
    {
        if(header == null || header.length() > MAX_HEADER_LENGTH)
        {
            return null;
        }

        try
        {
            return Codec.decode(Encoding.MSGPACK, Base64Url.decode(header.strip()), PeerAttestation.class);
        }
        catch(RuntimeException e)
        {
            return null;
        }
    }
}
