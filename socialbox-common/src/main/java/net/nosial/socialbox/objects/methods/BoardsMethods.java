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

package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardChanges;
import net.nosial.socialbox.objects.boards.BoardCursor;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardInfo;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardVote;

import java.util.List;
import java.util.UUID;

public final class BoardsMethods
{
    /**
     * The parameters of {@code boardsAppend}.
     *
     * @param board The board.
     * @param entries The signed entries.
     * @param picture The image of the new picture a settings entry names, null if none does.
     */
    public record BoardsAppend(@Param("board") BoardAddress board,
                               @Param(value = "entries", maxItems = 64) List<BoardEntry> entries,
                               @Param(value = "picture", required = false) byte[] picture)
            implements MethodParametersInterface<BoardInfo>
    {
    }

    /**
     * The parameters of {@code boardsCreate}.
     *
     * @param entry The signed CREATE entry.
     */
    public record BoardsCreate(@Param("entry") BoardEntry entry) implements MethodParametersInterface<BoardInfo>
    {
    }

    /**
     * The parameters of {@code boardsGetItems}.
     *
     * @param board The board.
     * @param itemUuids The items.
     */
    public record BoardsGetItems(@Param("board") BoardAddress board,
                                 @Param(value = "item_uuids", maxItems = 5000) List<UUID> itemUuids)
            implements MethodParametersInterface<List<BoardItemView>>
    {
    }

    /**
     * The parameters of {@code boardsGetLog}.
     *
     * @param board The board.
     * @param after The seq after which to start, -1 or omitted for the whole log.
     * @param limit The page size.
     */
    public record BoardsGetLog(@Param("board") BoardAddress board,
                               @Param(value = "after", required = false, min = -1) Long after,
                               @Param(value = "limit", required = false, min = 1) Integer limit)
            implements MethodParametersInterface<List<BoardEntry>>
    {
    }

    /**
     * The parameters of {@code boardsGetMyVotes}.
     *
     * @param board The board.
     * @param itemUuids The items.
     */
    public record BoardsGetMyVotes(@Param("board") BoardAddress board,
                                   @Param(value = "item_uuids", maxItems = 5000) List<UUID> itemUuids)
            implements MethodParametersInterface<List<BoardVote>>
    {
    }

    /**
     * The parameters of {@code boardsListChanges}.
     *
     * @param cursors The boards and their cursors.
     * @param limit The most changes per board.
     */
    public record BoardsListChanges(@Param(value = "cursors", maxItems = 1000) List<BoardCursor> cursors,
                                    @Param(value = "limit", required = false, min = 1) Integer limit)
            implements MethodParametersInterface<List<BoardChanges>>
    {
    }

    /**
     * The parameters of {@code boardsListComments}.
     *
     * @param board The board.
     * @param postUuid The post.
     * @param after The creation time after which to start, omitted for the first comments.
     * @param limit The page size.
     * @param afterUuid The last comment seen, which breaks ties among comments written in the same millisecond.
     */
    public record BoardsListComments(@Param("board") BoardAddress board,
                                     @Param("post_uuid") UUID postUuid,
                                     @Param(value = "after", required = false, min = 0) Long after,
                                     @Param(value = "limit", required = false, min = 1) Integer limit,
                                     @Param(value = "after_uuid", required = false) UUID afterUuid)
            implements MethodParametersInterface<List<BoardItemView>>
    {
    }

    /**
     * The parameters of {@code boardsListDirectory}.
     *
     * @param query Text the name or title contains, omitted for all.
     * @param page The page.
     */
    public record BoardsListDirectory(@Param(value = "query", required = false, maxLength = 100) String query,
                                      PageQuery page) implements MethodParametersInterface<Page<BoardInfo>>
    {
    }

    /**
     * The parameters of {@code boardsListFiles}.
     *
     * @param board The board.
     * @param page The page.
     */
    public record BoardsListFiles(@Param("board") BoardAddress board,
                                  PageQuery page) implements MethodParametersInterface<Page<BoardItemView>>
    {
    }

    /**
     * The parameters of {@code boardsListPosts}.
     *
     * @param board The board.
     * @param sort The order, newest first if omitted.
     * @param page The page.
     */
    public record BoardsListPosts(@Param("board") BoardAddress board,
                                  @Param(value = "sort", required = false) BoardSort sort,
                                  PageQuery page) implements MethodParametersInterface<Page<BoardItemView>>
    {
    }

    /**
     * The parameters of {@code boardsResolve}.
     *
     * @param board The board.
     */
    public record BoardsResolve(@Param("board") BoardAddress board)
            implements MethodParametersInterface<BoardInfo>
    {
    }

    /**
     * The parameters of {@code boardsSend}.
     *
     * @param board The board.
     * @param item The signed item.
     * @param content The encoded content (MessagePack), omitted for deletions.
     */
    public record BoardsSend(@Param("board") BoardAddress board,
                             @Param("item") BoardItem item,
                             @Param(value = "content", required = false, maxLength = 4194304) byte[] content)
            implements MethodParametersInterface<BoardItemView>
    {
    }

    /**
     * The parameters of {@code boardsVote}.
     *
     * @param board The board.
     * @param vote The signed vote.
     */
    public record BoardsVote(@Param("board") BoardAddress board,
                             @Param("vote") BoardVote vote) implements MethodParametersInterface<BoardItemView>
    {
    }
}
