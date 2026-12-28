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

package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.classes.BoardRules;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.spaces.SpaceMembership;
import net.nosial.socialbox.objects.spaces.SpaceState;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class BoardState extends SpaceState<BoardSettings, BoardEntry, BoardState>
{
    private final BoardType type;
    private final Set<String> locked;

    private BoardState(BoardAddress board, BoardType type, BoardSettings settings, SpaceMembership membership, Set<String> pinned, Set<String> locked,
                       Set<String> removed, boolean deleted, long seq, byte[] hash, long time, long clock)
    {
        super(board, settings, membership, pinned, removed, deleted, seq, hash, time, clock);
        this.type = type;
        this.locked = locked;
    }

    /**
     * Returns the state of a board whose log is empty, nothing exists until its CREATE entry.
     *
     * @param board The board.
     * @param type The type (COMMUNITY or PRIVATE).
     * @return The state.
     */
    public static BoardState empty(BoardAddress board, BoardType type)
    {
        return new BoardState(board, type, null, SpaceMembership.EMPTY, Set.of(), Set.of(), Set.of(), false, -1, null, 0, 0);
    }

    /**
     * Returns the state of a personal board before its first entry, it exists implicitly, owned by its account, with
     * the personal settings. Its log starts with the owner's first change, at seq 0, without a CREATE.
     *
     * @param board The board.
     * @return The state.
     */
    public static BoardState personal(BoardAddress board)
    {
        PeerAddress owner = board.ownerIfPersonal();
        return new BoardState(board, BoardType.PERSONAL, BoardSettings.personal(owner.toString()), SpaceMembership.owned(owner), Set.of(), Set.of(),
                Set.of(), false, -1, null, 0, 0);
    }

    @Override
    protected String check(BoardState at, BoardEntry entry)
    {
        return BoardRules.checkEntry(at, entry);
    }

    @Override
    protected boolean keepsMembers()
    {
        return true;
    }

    @Override
    protected BoardState next(BoardSettings settings, SpaceMembership membership, Set<String> pinned, Set<String> removed, boolean deleted, long seq,
                              byte[] hash, long time, long clock, BoardEntry entry)
    {
        Set<String> locked = this.locked;
        if(entry != null && entry.itemUuid() != null && (entry.type() == BoardEntryType.LOCK ||
                entry.type() == BoardEntryType.UNLOCK))
        {
            Set<String> changed = new HashSet<>(locked);
            if(entry.type() == BoardEntryType.LOCK)
            {
                changed.add(entry.itemUuid().toString());
            }
            else
            {
                changed.remove(entry.itemUuid().toString());
            }

            locked = Collections.unmodifiableSet(changed);
        }

        return new BoardState((BoardAddress) this.space, this.type, settings, membership, pinned, locked, removed, deleted, seq, hash, time, clock);
    }

    @Override
    public boolean isPrivate()
    {
        return this.type == BoardType.PRIVATE;
    }

    /**
     * Returns whether a post is locked.
     *
     * @param itemUuid The item.
     * @return True if locked.
     */
    public boolean isLocked(UUID itemUuid)
    {
        return this.locked.contains(itemUuid.toString());
    }

    /**
     * Returns the board.
     *
     * @return The board.
     */
    public BoardAddress getBoard()
    {
        return (BoardAddress) this.space;
    }

    /**
     * Returns the type.
     *
     * @return The type.
     */
    public BoardType getType()
    {
        return this.type;
    }
}
