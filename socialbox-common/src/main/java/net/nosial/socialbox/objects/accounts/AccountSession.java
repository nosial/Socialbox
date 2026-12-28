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

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * A session of an account as its account log describes it. Whether a session is still alive by use is not in the
 * log: sessions prove their activity to each other with sealed heartbeats, and exclude inactive ones from the next
 * root secret generation.
 *
 * @param signingKey The session's signing key, which identifies it.
 * @param kexKey The session's key exchange key, which its key boxes are sealed to.
 * @param added When the session was added (ms).
 * @param revoked When the session was revoked (ms), 0 if it was not.
 * @param status ACTIVE or REVOKED.
 * @param blocksHead The block list head its revocation named, null while active or if the list was empty: entries it
 *                   signed are valid only up to there.
 * @param revocationsHead The grant revocation list head its revocation named, likewise.
 * @param compromised Whether its revocation said the session was taken.
 * @param spaceHeads The space log heads its revocation vouched for, empty unless it was taken.
 */
public record AccountSession(TypedKey signingKey, TypedKey kexKey, long added, long revoked, SessionStatus status, RelationshipHead blocksHead,
                             RelationshipHead revocationsHead, boolean compromised, List<byte[]> spaceHeads)
{
    /**
     * Normalizes a missing list to an empty one.
     */
    public AccountSession
    {
        spaceHeads = spaceHeads == null ? List.of() : List.copyOf(spaceHeads);
    }

    /**
     * Returns whether the session is active (added and not revoked).
     *
     * @return True if active.
     */
    public boolean isActive()
    {
        return this.status == SessionStatus.ACTIVE;
    }

    /**
     * Returns whether this session vouches for something it signed. A session signs nothing dated before
     * the log added it. A retired session's signatures count when dated at or before its revocation. The signed time
     * is the signer's word, so a compromised session's count only where the verifier stored the object before the
     * revocation, by its own clock.
     *
     * @param time The signed time (ms).
     * @param arrival When this verifier first stored the object, by its own clock (ms); now for an object it sees now.
     * @return True if the signature counts.
     */
    public boolean vouchesFor(long time, long arrival)
    {
        if(this.added > time + ProtocolConstant.MAX_CLOCK_SKEW.getValue())
        {
            return false;
        }

        if(this.isActive())
        {
            return true;
        }

        return this.compromised ? arrival < this.revoked : time <= this.revoked;
    }
}
