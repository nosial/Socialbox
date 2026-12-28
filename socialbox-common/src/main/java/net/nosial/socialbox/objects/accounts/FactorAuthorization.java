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

package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.UUID;

/**
 * The account key's approval of one change to a second factor (setting, updating or deleting a password or one-time
 * password) after registration. Second factors guard new sessions, and only the account key adds sessions, so only it
 * may change them. A stolen session file therefore cannot add a factor its owner does not know. It names the account,
 * the method, the session that sends it and the new value it approves (the public key of the new password, or nothing), so
 * it is good for nothing else, and replaying it within its window sets nothing but what the owner chose.
 *
 * @param address The account.
 * @param method The method it approves, such as {@code settingsSetPassword}.
 * @param session The session that sends it.
 * @param time When it was made (ms).
 * @param signer The account key.
 * @param signature The signature.
 */
public record FactorAuthorization(PeerAddress address, String method, UUID session, long time, TypedKey signer, byte[] signature) implements SignedInterface
{
    private static final byte[] NONE = new byte[0];

    /**
     * Creates and signs an approval.
     *
     * @param address The account.
     * @param method The method it approves.
     * @param session The session that sends it.
     * @param value The new value it approves, the public key of the new password, or null for none.
     * @param accountKeyPair The account key pair.
     * @return The approval.
     */
    public static FactorAuthorization create(PeerAddress address, StandardMethod method, UUID session, byte[] value, SigningKeyPair accountKeyPair)
    {
        long now = System.currentTimeMillis();
        FactorAuthorization unsigned = new FactorAuthorization(address, method.getName(), session, now, accountKeyPair.publicKey(), NONE);
        return new FactorAuthorization(address, method.getName(), session, now, accountKeyPair.publicKey(), accountKeyPair.sign(unsigned.tbs(value)));
    }

    /**
     * Returns whether it approves a method with a value for an account's session and was signed by the account key within
     * a window.
     *
     * @param address The account.
     * @param method The method.
     * @param session The session.
     * @param value The new value the call sets, the public key of the new password, or null for none.
     * @param accountKey The account's current key.
     * @param now The current time (ms).
     * @param window How far its time may be from now (ms).
     * @return True if it approves exactly this.
     */
    public boolean approves(PeerAddress address, StandardMethod method, UUID session, byte[] value, TypedKey accountKey, long now, long window)
    {
        return this.isWellFormed() && address.equals(this.address) && method.getName().equals(this.method) && session.equals(this.session) &&
                accountKey.equals(this.signer) && Math.abs(now - this.time) <= window && this.signature != null &&
                Cryptography.verify(this.signer, this.tbs(value), this.signature);
    }

    @Override
    public byte[] tbs()
    {
        return this.tbs(NONE);
    }

    /**
     * Returns the signed bytes, which end with the value the approval binds.
     *
     * @param value The value, null for none.
     * @return The bytes.
     */
    public byte[] tbs(byte[] value)
    {
        return LpWriter.label(DomainLabel.FACTOR_CHANGE)
                .str(this.address)
                .str(this.method)
                .uuid(this.session)
                .integer(this.time)
                .lp(value == null ? NONE : value)
                .key(this.signer)
                .toByteArray();
    }

    @Override
    public boolean isWellFormed()
    {
        return this.address != null && this.method != null && this.session != null && this.signer != null;
    }
}
