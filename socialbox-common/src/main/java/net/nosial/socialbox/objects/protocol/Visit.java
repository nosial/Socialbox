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

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * A session's statement that it came to another domain. That domain's server shows it to the session's home server, which
 * tells whether a session is still served to nobody else.
 *
 * @param address The account.
 * @param domain The domain visited.
 * @param time When the session came (ms).
 * @param signer The session's signing key.
 * @param signature The signature.
 */
public record Visit(PeerAddress address, String domain, long time, TypedKey signer, byte[] signature) implements SignedInterface
{
    /**
     * Creates a signed visit.
     *
     * @param address The account.
     * @param domain The domain visited.
     * @param session The session's signing key pair.
     * @return The visit.
     */
    public static Visit create(PeerAddress address, String domain, SigningKeyPair session)
    {
        Visit unsigned = new Visit(address, domain, System.currentTimeMillis(), session.publicKey(), null);
        return new Visit(address, domain, unsigned.time, unsigned.signer, session.sign(unsigned.tbs()));
    }

    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.VISIT).str(this.address).str(this.domain).integer(this.time).key(this.signer).toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        return this.address != null && this.domain != null;
    }

    /**
     * Returns whether the visit is recent enough to ask about its session.
     *
     * @param now The current time (ms).
     * @return True if recent.
     */
    public boolean isCurrent(long now)
    {
        return this.time <= now + ProtocolConstant.MAX_CLOCK_SKEW.getValue() && now - this.time < ProtocolConstant.VISIT_LIFETIME.getValue();
    }

    /**
     * Returns whether the visit will do for asking its session's home server, whose clock may differ by the allowed skew.
     *
     * @param now The current time (ms).
     * @return True if it can be shown.
     */
    public boolean isUsable(long now)
    {
        return this.isCurrent(now + ProtocolConstant.MAX_CLOCK_SKEW.getValue());
    }

    /**
     * Returns whether this visit lets a domain ask about a session of an account.
     *
     * @param account The account.
     * @param sessionKey The session's signing key.
     * @param visited The domain that asks.
     * @param now The current time (ms).
     * @return True if it does.
     */
    public boolean admits(PeerAddress account, TypedKey sessionKey, String visited, long now)
    {
        return this.isWellFormed() && this.address.equals(account) && this.domain.equals(visited) && this.signer != null && this.signer.equals(sessionKey) &&
                this.isCurrent(now) && this.verifySignature();
    }
}
