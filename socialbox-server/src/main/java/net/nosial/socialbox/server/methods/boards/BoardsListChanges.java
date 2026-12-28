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

package net.nosial.socialbox.server.methods.boards;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.methods.BoardsMethods;
import net.nosial.socialbox.objects.boards.BoardChanges;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.BOARDS_LIST_CHANGES, requireAuthentication = false)
public final class BoardsListChanges implements MethodInterface<BoardsMethods.BoardsListChanges, List<BoardChanges>>
{
    @Override
    public List<BoardChanges> execute(RequestContext context, BoardsMethods.BoardsListChanges parameters)
    {
        int max = ProtocolConstant.BOARDS_MAX_CHANGES.getInt();
        if(parameters.cursors().isEmpty() || parameters.cursors().size() > max)
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "Follow between 1 and boards_max_changes boards per call");
        }

        return BoardManager.changes(parameters.cursors(), context.getSession().getAddress(), Configuration.getLimitsConfiguration().pageSize(parameters.limit()));
    }
}
