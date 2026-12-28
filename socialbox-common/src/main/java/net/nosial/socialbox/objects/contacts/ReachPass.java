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
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.contacts.ReachPassType;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.enums.cryptography.DomainLabel;

import java.security.MessageDigest;
import java.util.Arrays;
import java.util.UUID;

/**
 * A pass to find an account that is not discoverable, and for contact and link passes to write to it.
 * Its token is a MAC under the account's reach key, which only the account and its home server hold, so the server
 * checks a pass without having stored it, and a pass of one type can never be shown as another.
 * <p>
 * Whoever holds a pass can make a scoped one from it, for others to write to the account in one thread. A scoped pass opens
 * the mailbox and shows the account's keys, and never its profile. The account's devices drop what comes with it in any
 * other thread.
 *
 * @param passUuid The pass, which for a contact pass is the trust grant's {@code grant_uuid}, so revoking either revokes both.
 * @param type What the pass allows.
 * @param token The MAC.
 * @param grant The trust grant of a contact pass, shown to resolve the account's CONTACTS fields; null otherwise, and
 *              always left out of a delivery, whose sender stays sealed.
 * @param scope The scope of a pass for one thread ({@link #scopeOf}), null for a whole pass.
 */
public record ReachPass(UUID passUuid, ReachPassType type, byte[] token, TrustGrant grant, UUID scope)
{
    public static final int LENGTH = Cryptography.KEY_LENGTH;

    /**
     * Makes a whole pass of its parts.
     *
     * @param passUuid The pass.
     * @param type What the pass allows.
     * @param token The MAC.
     * @param grant The trust grant of a contact pass, may be null.
     */
    public ReachPass(UUID passUuid, ReachPassType type, byte[] token, TrustGrant grant)
    {
        this(passUuid, type, token, grant, null);
    }

    /**
     * Makes a pass under an account's reach key.
     *
     * @param reachKey The account's reach key.
     * @param type What the pass allows.
     * @param passUuid The pass, the grant's {@code grant_uuid} for a contact pass.
     * @param grant The trust grant of a contact pass, null otherwise.
     * @return The pass.
     */
    public static ReachPass create(byte[] reachKey, ReachPassType type, UUID passUuid, TrustGrant grant)
    {
        return new ReachPass(passUuid, type, token(reachKey, type, passUuid), grant);
    }

    /**
     * Returns the token of a pass, {@code HMAC-SHA-256(reach_key, label("SB reach-pass") || str(type) || uuid(pass_uuid))}.
     *
     * @param reachKey The account's reach key.
     * @param type What the pass allows.
     * @param passUuid The pass.
     * @return The token.
     */
    public static byte[] token(byte[] reachKey, ReachPassType type, UUID passUuid)
    {
        return Cryptography.hmac(reachKey, LpWriter.label(DomainLabel.REACH_PASS).str(type.getName()).uuid(passUuid).toByteArray());
    }

    /**
     * Returns the scope of a thread. It names the thread to nobody who does not know it.
     *
     * @param threadUuid The thread.
     * @return The scope.
     */
    public static UUID scopeOf(UUID threadUuid)
    {
        return Uuids.of(Arrays.copyOf(Cryptography.hash(LpWriter.label(DomainLabel.REACH_SCOPE).uuid(threadUuid).toByteArray()), 16));
    }

    /**
     * Makes a pass from this one that others may use to write to the account in one thread.
     *
     * @param threadUuid The thread.
     * @return The scoped pass, without the grant.
     * @throws IllegalStateException If this pass is scoped already.
     */
    public ReachPass scoped(UUID threadUuid)
    {
        if(this.scope != null)
        {
            throw new IllegalStateException("A scoped pass makes no other");
        }

        UUID scope = scopeOf(threadUuid);
        return new ReachPass(this.passUuid, this.type, scopedToken(this.token, scope), null, scope);
    }

    /**
     * Makes the pass the members of a private space hold. Its scope comes from the pass's own random id and never from
     * the space, whose address the server hosting it knows, so no server learns from it who is a member.
     *
     * @return The scoped pass, without the grant.
     */
    public ReachPass forSpace()
    {
        return this.scoped(this.passUuid);
    }

    /**
     * Returns whether this is a pass the members of a private space hold.
     *
     * @return True for a well formed one.
     */
    public boolean isForSpace()
    {
        return this.isFor(this.passUuid);
    }

    /**
     * Returns whether the pass was made for a thread.
     *
     * @param threadUuid The thread, may be null.
     * @return True for a well formed pass of the thread's scope.
     */
    public boolean isFor(UUID threadUuid)
    {
        return threadUuid != null && this.scope != null && this.isWellFormed() && this.scope.equals(scopeOf(threadUuid));
    }

    private static byte[] scopedToken(byte[] token, UUID scope)
    {
        return Cryptography.hmac(token, LpWriter.label(DomainLabel.REACH_SHARE).uuid(scope).toByteArray());
    }

    /**
     * Returns whether the pass is well formed: a type, a token of the right length, and a grant only on a contact
     * pass, about the same uuid and with the {@code reach} scope.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        if(this.passUuid == null || this.type == null || this.token == null || this.token.length != LENGTH)
        {
            return false;
        }

        if(this.scope != null)
        {
            return this.grant == null && Uuids.isValid(this.scope);
        }

        return this.grant == null || (this.type == ReachPassType.CONTACT && this.passUuid.equals(this.grant.grantUuid()) && this.grant.has(TrustScope.REACH));
    }

    /**
     * Returns whether the pass was made under a reach key, in constant time.
     *
     * @param reachKey The account's reach key, null when it has none.
     * @return True if its token matches.
     */
    public boolean matches(byte[] reachKey)
    {
        if(reachKey == null || !this.isWellFormed())
        {
            return false;
        }

        byte[] whole = token(reachKey, this.type, this.passUuid);
        return MessageDigest.isEqual(this.token, this.scope == null ? whole : scopedToken(whole, this.scope));
    }

    /**
     * Returns the pass without its grant, as it goes with a delivery.
     *
     * @return The pass.
     */
    public ReachPass withoutGrant()
    {
        return this.grant == null ? this : new ReachPass(this.passUuid, this.type, this.token, null, this.scope);
    }
}
