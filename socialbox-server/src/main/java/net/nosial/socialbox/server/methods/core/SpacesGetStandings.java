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

package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.enums.DatabaseTable;
import net.nosial.socialbox.server.classes.SpaceIds;
import net.nosial.socialbox.server.classes.SpaceSigners;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.SPACES_GET_STANDINGS, requireAuthentication = false)
public final class SpacesGetStandings implements MethodInterface<CoreMethods.SpacesGetStandings, List<Standing>>
{
    @Override
    public List<Standing> execute(RequestContext context, CoreMethods.SpacesGetStandings parameters)
    {
        SpaceAddressInterface space = Spaces.requireHosted(parameters.space());
        if(space.isPrivate())
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "The members of a private space hold its standings");
        }

        if(space instanceof BoardAddress board)
        {
            BoardManager.require(board);
            return SpaceSigners.list(SpaceIds.of(DatabaseTable.BOARDS, board), parameters.signers());
        }

        ChatManager.require((ChatAddress) space);
        return SpaceSigners.list(SpaceIds.of(DatabaseTable.CHATS, space), parameters.signers());
    }
}
