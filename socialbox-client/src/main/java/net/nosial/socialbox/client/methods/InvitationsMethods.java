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

package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.objects.accounts.InvitationAllowance;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.accounts.Invitation;
import net.nosial.socialbox.objects.accounts.InvitationCreated;

import java.util.List;
import java.util.UUID;

public final class InvitationsMethods extends AbstractMethods
{
    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public InvitationsMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Creates an invitation for one account, whose code works for as long as the server chooses.
     *
     * @return The invitation and its code, which is shown only here.
     */
    public InvitationCreated create()
    {
        return this.create(null, null);
    }

    /**
     * Creates an invitation.
     *
     * @param maxUses How many accounts may register with it, null for 1, 0 for any number.
     * @param expires When its code stops working in milliseconds, null for the server's lifetime, 0 for never.
     * @return The invitation and its code, which is shown only here.
     */
    public InvitationCreated create(Long maxUses, Long expires)
    {
        return this.call(StandardMethod.INVITATIONS_CREATE, parameters("max_uses", maxUses, "expires", expires), InvitationCreated.class);
    }

    /**
     * Lists this account's invitations, newest first.
     *
     * @return The invitations.
     */
    public List<Invitation> list()
    {
        return this.call(StandardMethod.INVITATIONS_LIST, null, new TypeReference<>() {});
    }

    /**
     * Deletes one of this account's invitations, which ends its code.
     *
     * @param invitationUuid The invitation.
     * @return True if it existed.
     */
    public boolean delete(UUID invitationUuid)
    {
        return this.callBoolean(StandardMethod.INVITATIONS_DELETE, parameters("invitation_uuid", invitationUuid));
    }

    /**
     * Returns what this account may still invite, so an app can say so before anyone tries.
     *
     * @return The allowance.
     */
    public InvitationAllowance getAllowance()
    {
        return this.call(StandardMethod.INVITATIONS_GET_ALLOWANCE, null, InvitationAllowance.class);
    }
}
