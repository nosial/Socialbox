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

package net.nosial.socialbox.objects.contacts;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.contacts.GrantStatus;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;
import java.util.UUID;

/**
 * A trust grant is the grantor's signed statement that it trusts the grantee, which makes trust a capability (section
 * 14). It is handed to the grantee sealed in a {@code core.grant} message. No server stores who trusts whom; the
 * grantee keeps the grant and presents it when it acts on the trust, and the grantor's server only says whether the
 * grantor revoked it since.
 *
 * @param grantUuid The grant, a UUIDv7.
 * @param grantor The account that trusts.
 * @param grantee The account trusted.
 * @param scopes What the grant lets the grantee do, by {@link TrustScope} name.
 * @param issued When it was signed (ms).
 * @param expires When it lapses (ms), 0 for never.
 * @param signer The signing key of the grantor's session that signed it.
 * @param signature The signature.
 */
public record TrustGrant(UUID grantUuid, PeerAddress grantor, PeerAddress grantee, List<String> scopes, long issued, long expires, TypedKey signer, byte[] signature) implements SignedInterface
{
    public static final int MAX_SCOPES = 16;
    public static final int MAX_SCOPE = 64;

    public TrustGrant
    {
        scopes = scopes == null ? List.of() : List.copyOf(scopes);
    }

    /**
     * Signs a grant.
     *
     * @param grantor The account that trusts.
     * @param grantee The account trusted.
     * @param scopes What it lets the grantee do.
     * @param expires When it lapses (ms), 0 for never.
     * @param sessionKeyPair The grantor's session's key pair.
     * @return The grant.
     */
    public static TrustGrant create(PeerAddress grantor, PeerAddress grantee, List<TrustScope> scopes, long expires, SigningKeyPair sessionKeyPair)
    {
        UUID grantUuid = Uuids.generate();
        List<String> names = scopes.stream().map(TrustScope::getName).distinct().toList();
        long issued = System.currentTimeMillis();
        TrustGrant unsigned = new TrustGrant(grantUuid, grantor, grantee, names, issued, expires, sessionKeyPair.publicKey(), new byte[0]);
        return new TrustGrant(grantUuid, grantor, grantee, names, issued, expires, sessionKeyPair.publicKey(), sessionKeyPair.sign(unsigned.tbs()));
    }

    @Override
    public byte[] tbs()
    {
        LpWriter writer = LpWriter.label(DomainLabel.TRUST_GRANT)
                .uuid(this.grantUuid)
                .str(this.grantor)
                .str(this.grantee)
                .integer(this.scopes.size());
        for(String scope : this.scopes)
        {
            writer.str(scope);
        }

        return writer.integer(this.issued).integer(this.expires).key(this.signer).toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        return this.grantUuid != null && Uuids.isValid(this.grantUuid) && this.grantor != null && !this.grantor.isHost() && this.grantee != null &&
                !this.grantor.equals(this.grantee) && !this.scopes.isEmpty() && this.scopes.size() <= MAX_SCOPES &&
                this.scopes.stream().allMatch(scope -> scope != null && !scope.isEmpty() && scope.length() <= MAX_SCOPE) &&
                this.scopes.stream().distinct().count() == this.scopes.size() && this.issued > 0 && (this.expires == 0 || this.expires > this.issued) &&
                this.signer != null && this.signer.isAlgorithm(Algorithm.ML_DSA_65) && this.signature != null;
    }

    /**
     * Returns whether the grant carries a scope.
     *
     * @param scope The scope.
     * @return True if it does.
     */
    public boolean has(TrustScope scope)
    {
        return this.scopes.contains(scope.getName());
    }

    /**
     * Checks the grant against the grantor's verified account log. The grant must be well-formed, signed by a session
     * the log lists as active (a revoked session's grants lapse, since a stolen key could backdate one), issued no
     * later than now and not expired. Revocations are not part of this check; the grantor's server answers those.
     *
     * @param grantorState The grantor's verified account state.
     * @param now The current time (ms).
     * @param maxClockSkew The allowed clock skew (ms).
     * @return VALID, EXPIRED or INVALID.
     */
    public GrantStatus check(AccountState grantorState, long now, long maxClockSkew)
    {
        if(grantorState == null || !this.isWellFormed() || !this.grantor.equals(grantorState.getAddress()) || this.issued > now + maxClockSkew)
        {
            return GrantStatus.INVALID;
        }

        AccountSession session = grantorState.getSession(this.signer);
        if(session == null || !session.isActive() || session.added() > this.issued + maxClockSkew || !this.verifySignature())
        {
            return GrantStatus.INVALID;
        }

        return this.expires != 0 && this.expires <= now ? GrantStatus.EXPIRED : GrantStatus.VALID;
    }
}
