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

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.classes.ContainerName;
import net.nosial.socialbox.server.enums.ContainerType;
import java.util.Set;
import net.nosial.socialbox.classes.BoardRules;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardState;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.interfaces.FileContainerProviderInterface;
import net.nosial.socialbox.server.objects.SessionRow;

public final class BoardFileProvider implements FileContainerProviderInterface
{
    @Override
    public Set<ContainerType> getTypes()
    {
        return Set.of(ContainerType.BOARD);
    }

    @Override
    public boolean canUpload(SessionRow session, String container, long sealedSize, byte[] proof)
    {
        BoardAddress board = ContainerName.board(container);
        if(board == null)
        {
            return false;
        }

        if(board.isPrivate())
        {
            return PrivateSpaceManager.hasContainerAccess(session, board, container, "filesCreate", proof);
        }

        BoardState state = BoardManager.state(board);
        return state != null && state.exists() && session.getAddress() != null && !session.isHost() && state.getSettings().media() &&
                (BoardRules.canPost(state, session.getAddress()) || BoardRules.canComment(state, session.getAddress()));
    }

    @Override
    public boolean canRead(SessionRow session, FileInfo file, byte[] proof)
    {
        BoardAddress board = ContainerName.board(file.container());
        if(board == null)
        {
            return false;
        }

        if(board.isPrivate())
        {
            return PrivateSpaceManager.hasContainerAccess(session, board, file.container(), "filesOpen", proof);
        }

        BoardState state = BoardManager.state(board);
        return state != null && state.exists() && BoardManager.canRead(state, session.getAddress());
    }

    @Override
    public boolean canContinue(SessionRow session, FileInfo file)
    {
        BoardAddress board = ContainerName.board(file.container());
        if(board == null)
        {
            return false;
        }

        return board.isPrivate() ? FileManager.wasOpened(session, file) && PrivateSpaceManager.exists(board) : this.canRead(session, file, null);
    }

    @Override
    public boolean reserve(String container, long sealedSize)
    {
        BoardAddress board = ContainerName.board(container);
        if(board == null)
        {
            return false;
        }

        if(board.isPrivate())
        {
            return PrivateSpaceManager.reserve(board, sealedSize);
        }

        long limit = this.getCapacity(container) / 10 * 11;
        return DatabaseConnection.update("UPDATE boards SET bytes=bytes+? WHERE address=? AND bytes+?<=?", sealedSize, board.toString(), sealedSize, limit) > 0;
    }

    @Override
    public long getCapacity(String container)
    {
        BoardAddress board = ContainerName.board(container);
        return board == null || board.isPrivate() ? 0 : Configuration.getLimitsConfiguration().get(ServerLimit.BOARDS_MAX_BYTES);
    }

    @Override
    public long getRemaining(String container)
    {
        return this.getCapacity(container) - DatabaseConnection.count("SELECT IFNULL(MAX(bytes), 0) FROM boards WHERE address=?", container);
    }

    @Override
    public void release(String container, long sealedSize)
    {
        BoardAddress board = ContainerName.board(container);
        if(board != null && board.isPrivate())
        {
            PrivateSpaceManager.release(board, sealedSize);
        }
        else if(board != null)
        {
            DatabaseConnection.update("UPDATE boards SET bytes=GREATEST(0, bytes-?) WHERE address=?", sealedSize, board.toString());
        }
    }
}
