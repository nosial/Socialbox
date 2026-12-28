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

package net.nosial.socialbox.server.classes.streams;

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardChanges;
import net.nosial.socialbox.objects.boards.BoardCursor;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.interfaces.UpdateStreamProviderInterface;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class BoardStream implements UpdateStreamProviderInterface
{
    @Override
    public boolean accepts(String stream)
    {
        return stream != null && !stream.isEmpty() && stream.charAt(0) == BoardAddress.PREFIX;
    }

    @Override
    public String open(SessionRow session, UpdateCursor cursor, String method)
    {
        BoardAddress board = BoardAddress.parse(cursor.stream());
        if(!board.domain().equals(ServerIdentity.getDomain()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "This server hosts no such board");
        }

        if(board.isPrivate())
        {
            PrivateSpaceManager.requireAccess(session, board, method, SpaceCryptography.digestContainer(board.toString()), cursor.proof(), false);
        }
        else
        {
            // Banned accounts follow nothing of it; bots follow only the boards they administer
            BoardManager.requireReader(board, session.getAddress());
        }

        return board.toString();
    }

    @Override
    public long head(SessionRow session, String stream)
    {
        BoardAddress board = BoardAddress.parse(stream);
        return board.isPrivate() ? PrivateSpaceManager.head(board) : BoardManager.modseq(board);
    }

    @Override
    public UpdatePage read(SessionRow session, String stream, long after, int limit, Set<String> types)
    {
        BoardAddress board = BoardAddress.parse(stream);
        if(board.isPrivate())
        {
            return SpaceStreams.sealed(board, after, limit);
        }

        List<BoardChanges> changes = BoardManager.changes(List.of(new BoardCursor(board, after)), session.getAddress(), limit);
        BoardChanges first = changes.isEmpty() ? null : changes.getFirst();
        return first == null ? SpaceStreams.changes(stream, after, null, true, after, false) :
                SpaceStreams.changes(stream, after, first, first.entries().isEmpty() && first.items().isEmpty(), first.cursor(), first.more());
    }

    @Override
    public List<UpdatePage> reads(SessionRow session, Map<String, Long> after, int limit, Set<String> types)
    {
        List<BoardCursor> cursors = new ArrayList<>();
        after.forEach((stream, position) ->
        {
            BoardAddress board = BoardAddress.parse(stream);
            if(!board.isPrivate())
            {
                cursors.add(new BoardCursor(board, position));
            }
        });

        Map<String, BoardChanges> changes = new HashMap<>();
        if(!cursors.isEmpty())
        {
            BoardManager.changes(cursors, session.getAddress(), limit).forEach(change -> changes.put(change.board().toString(), change));
        }

        List<UpdatePage> pages = new ArrayList<>(after.size());
        after.forEach((stream, position) ->
        {
            BoardAddress board = BoardAddress.parse(stream);
            BoardChanges change = changes.get(board.toString());
            pages.add(board.isPrivate() ? SpaceStreams.sealed(board, position, limit) : change == null ?
                    SpaceStreams.changes(stream, position, null, true, position, false) :
                    SpaceStreams.changes(stream, position, change, change.entries().isEmpty() && change.items().isEmpty(), change.cursor(), change.more()));
        });
        return pages;
    }
}
