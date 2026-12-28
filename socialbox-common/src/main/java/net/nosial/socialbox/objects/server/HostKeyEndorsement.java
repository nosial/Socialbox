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

package net.nosial.socialbox.objects.server;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.EndorsementRole;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * What a host key of a domain says of another one.
 *
 * @param domain The domain.
 * @param key The key it is about.
 * @param role Whether the key follows the endorser or is a former one.
 * @param until The time up to which the domain vouches for what a former key signed (ms), 0 for a successor.
 * @param issued When it was issued (ms).
 * @param endorser The key that signed it.
 * @param signature The signature.
 */
public record HostKeyEndorsement(String domain, TypedKey key, EndorsementRole role, long until, long issued, TypedKey endorser,
                                 byte[] signature) implements SignedInterface
{
    /**
     * Names the key that follows another one, signed by the earlier key.
     *
     * @param domain The domain.
     * @param key The new key.
     * @param issued When the endorser was still in use (ms), since a key endorses nobody after it expired.
     * @param endorser The key pair used before.
     * @return The endorsement.
     */
    public static HostKeyEndorsement successor(String domain, TypedKey key, long issued, SigningKeyPair endorser)
    {
        return create(domain, key, EndorsementRole.SUCCESSOR, 0, issued, endorser);
    }

    /**
     * Vouches for what a former key signed, signed by the key in use.
     *
     * @param domain The domain.
     * @param key The former key.
     * @param until When it was replaced (ms).
     * @param endorser The key pair in use.
     * @return The endorsement.
     */
    public static HostKeyEndorsement former(String domain, TypedKey key, long until, SigningKeyPair endorser)
    {
        return create(domain, key, EndorsementRole.FORMER, until, System.currentTimeMillis(), endorser);
    }

    /**
     * Creates the endorsement.
     *
     * @param domain The domain.
     * @param key The key it is about.
     * @param role Whether it follows or is a former key.
     * @param until The time up to which the domain vouches for what a former key signed (ms), 0 for a successor.
     * @param issued When it was issued (ms).
     * @param endorser The key pair that signs it.
     * @return The endorsement.
     */
    private static HostKeyEndorsement create(String domain, TypedKey key, EndorsementRole role, long until, long issued, SigningKeyPair endorser)
    {
        HostKeyEndorsement unsigned = new HostKeyEndorsement(domain, key, role, until, issued, endorser.publicKey(), new byte[0]);
        return new HostKeyEndorsement(domain, key, role, until, issued, endorser.publicKey(), endorser.sign(unsigned.tbs()));
    }

    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.HOST_KEY_ENDORSEMENT).str(this.domain).key(this.key).str(this.role.getName()).integer(this.until)
                .integer(this.issued).key(this.endorser).toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        return this.key != null && this.role != null && (this.role == EndorsementRole.FORMER ? this.until > 0 : this.until == 0);
    }

    @Override
    public TypedKey signer()
    {
        return this.endorser;
    }
}
