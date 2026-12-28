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

package net.nosial.socialbox.objects.transparency;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * A signed head of a domain's transparency log. It commits to the current map of every account's
 * log head ({@code map_root}) and to the history of every earlier map ({@code history_root}, a Merkle log of
 * {@code size} map roots, the last of which is {@code map_root}). A domain that signs two heads that are not
 * consistent with each other has proven its own equivocation.
 *
 * @param domain The domain.
 * @param size How many maps the history holds.
 * @param historyRoot The history's root.
 * @param mapRoot The current map's root.
 * @param time When it was signed (ms).
 * @param hostKey The signing host key.
 * @param signature The signature.
 */
public record TransparencyHead(String domain, long size, byte[] historyRoot, byte[] mapRoot, long time, TypedKey hostKey, byte[] signature) implements SignedInterface
{
    /**
     * Signs a head.
     *
     * @param domain The domain.
     * @param size How many maps the history holds.
     * @param historyRoot The history's root.
     * @param mapRoot The current map's root.
     * @param hostKeyPair The host key pair.
     * @return The head.
     */
    public static TransparencyHead create(String domain, long size, byte[] historyRoot, byte[] mapRoot, SigningKeyPair hostKeyPair)
    {
        long time = System.currentTimeMillis();
        TransparencyHead unsigned = new TransparencyHead(domain, size, historyRoot, mapRoot, time, hostKeyPair.publicKey(), new byte[0]);
        return new TransparencyHead(domain, size, historyRoot, mapRoot, time, hostKeyPair.publicKey(), hostKeyPair.sign(unsigned.tbs()));
    }

    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.TRANSPARENCY_HEAD).str(this.domain).integer(this.size).lp(this.historyRoot).lp(this.mapRoot)
                .integer(this.time).key(this.hostKey).toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        return Validate.domain(this.domain) && this.size >= 1 && this.historyRoot != null && this.historyRoot.length == 32 && this.mapRoot != null &&
                this.mapRoot.length == 32 && this.time > 0;
    }

    @Override
    public TypedKey signer()
    {
        return this.hostKey;
    }
}
