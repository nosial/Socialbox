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

package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.p2p.P2pMediaType;
import net.nosial.socialbox.enums.p2p.P2pPolicy;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.p2p.P2pCallSettings;
import net.nosial.socialbox.objects.p2p.P2pControl;
import net.nosial.socialbox.objects.p2p.P2pPayload;

/**
 * The rules of group calls, one set for the origin of a public scope, the members of a private scope
 * and every receiver, decided with the scope's shared governance. Whether an account is a member
 * and may post is the scope's own rule ({@code ChatRules}, {@code BoardRules}), which callers decide and pass in.
 */
public final class P2pRules
{
    private P2pRules()
    {
    }

    /**
     * Decides a join of a group call.
     *
     * @param state The scope's governance.
     * @param account The joining account.
     * @param member Whether the account is a member of the scope that may join.
     * @param mayPost Whether the account may post in the scope, which starting a call needs.
     * @param starts Whether the scope has no call, so the join starts one.
     * @param payload The join's payload.
     * @return Why it is refused, null if allowed.
     */
    public static String checkJoin(SpaceStateInterface state, PeerAddress account, boolean member, boolean mayPost, boolean starts, P2pPayload payload)
    {
        if(account == null || account.isHost() || !member || state.getBannedBy(account) != null)
        {
            return "Only members of the scope join its call";
        }

        if(state.isDeleted())
        {
            return "The scope was deleted";
        }

        if(starts && payload.settings() == null)
        {
            return "A join that starts a call carries its settings";
        }

        if(!starts && payload.settings() != null)
        {
            return "Only the join that starts a call carries settings";
        }

        if(starts && !mayPost)
        {
            return "Only members who may post start a call";
        }

        if(state.getMutedBy(account) != null && payload.capacity() != null && payload.capacity().send())
        {
            return "A muted account joins only as a listener";
        }

        return null;
    }

    /**
     * Decides a change of a group call's settings.
     *
     * @param state The scope's governance.
     * @param actor The account that changes them.
     * @return Why it is refused, null if allowed.
     */
    public static String checkSettings(SpaceStateInterface state, PeerAddress actor)
    {
        return actor != null && SpaceRoles.has(state, actor, SpacePermission.SETTINGS) ? null : "Changing a call's settings needs the settings permission";
    }

    /**
     * Decides a moderator's control of a group call's participant. It needs {@code moderate} and acts only on
     * accounts the actor may moderate, never on the actor itself.
     *
     * @param state The scope's governance.
     * @param actor The moderating account.
     * @param control The control.
     * @return Why it is refused, null if allowed.
     */
    public static String checkControl(SpaceStateInterface state, PeerAddress actor, P2pControl control)
    {
        if(actor == null || control == null || !control.isWellFormed() || actor.equals(control.target()))
        {
            return "A control acts on another participant";
        }

        if(!SpaceRoles.has(state, actor, SpacePermission.MODERATE) || !SpaceRoles.canModerate(state, actor, control.target()))
        {
            return "Moderating a call needs the moderate permission over its target";
        }

        return null;
    }

    /**
     * Returns whether a call's settings let an account send a kind of media, regardless of controls on it.
     *
     * @param state The scope's governance.
     * @param settings The call's settings.
     * @param account The account.
     * @param media The kind of media.
     * @return True if allowed.
     */
    public static boolean maySend(SpaceStateInterface state, P2pCallSettings settings, PeerAddress account, P2pMediaType media)
    {
        if(settings == null || account == null || state.getMutedBy(account) != null)
        {
            return false;
        }

        P2pPolicy policy = switch(media)
        {
            case AUDIO -> settings.speak();
            case VIDEO -> settings.video();
            case SCREEN -> settings.screen();
            case DATA -> P2pPolicy.EVERYONE;
            default -> P2pPolicy.OFF;
        };
        SpaceRole role = state.roleOf(account);
        return switch(policy)
        {
            case EVERYONE -> true;
            case ADMINS -> role == SpaceRole.OWNER || role == SpaceRole.ADMIN;
            default -> false;
        };
    }
}
