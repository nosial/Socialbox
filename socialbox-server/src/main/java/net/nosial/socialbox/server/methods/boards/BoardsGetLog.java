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

import net.nosial.socialbox.objects.methods.BoardsMethods;
import java.util.List;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.BOARDS_GET_LOG, requireAuthentication = false)
public final class BoardsGetLog implements MethodInterface<BoardsMethods.BoardsGetLog, List<BoardEntry>>
{
    @Override
    public List<BoardEntry> execute(RequestContext context, BoardsMethods.BoardsGetLog parameters)
    {
        // Banned accounts read nothing of the board
        BoardManager.requireReader(parameters.board(), context.getSession().getAddress());
        return BoardManager.getLog(parameters.board(), parameters.after() == null ? -1 : parameters.after(),
                Configuration.getLimitsConfiguration().pageSize(parameters.limit()));
    }
}
