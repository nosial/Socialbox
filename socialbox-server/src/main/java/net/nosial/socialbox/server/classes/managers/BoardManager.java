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

package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.objects.CursorPage;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.classes.BoardRules;
import net.nosial.socialbox.classes.SpaceRoles;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.enums.notifications.NotificationCommand;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.management.ManagementSpaceInfo;
import net.nosial.socialbox.objects.boards.BoardChanges;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardCursor;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardInfo;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardNotice;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.boards.BoardState;
import net.nosial.socialbox.objects.boards.BoardVote;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.inbox.NotificationDetails;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.server.SocialboxServer;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.ContainerRefs;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.EventJournal;
import net.nosial.socialbox.server.classes.Notifications;
import net.nosial.socialbox.server.classes.SpaceSigners;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.SpacePictures;
import net.nosial.socialbox.server.classes.SpaceIds;
import net.nosial.socialbox.server.classes.SpaceReads;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.enums.DatabaseTable;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.SessionRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class BoardManager
{
    private static final String ERROR_NOT_FOUND = "No such board";
    private static final String WITHHELD = "withheld";
    private static final int MAX_DEPTH = 128;
    private static final int MAX_MENTIONS = 10;
    private static final Logger log = LoggerFactory.getLogger(BoardManager.class);
    private static final int HOT_WINDOW = 1000;
    private static final String CLEANUP_CURSOR = "board_cleanup_cursor";
    private static final int CLEANUP_BATCH = 500;
    private static final ToLongFunction<Row> ROW_BYTES = row -> 256L + (row.content() == null ? 0 : row.content().length);
    private static final Cache<String, BoardState> STATES = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterAccess(Duration.ofMinutes(30))
            .build();

    /**
     * Returns whether a public board, or the personal board of an account, uses a name on this server.
     *
     * @param name The name.
     * @return True if taken by a board.
     */
    public static boolean exists(String name)
    {
        return DatabaseConnection.count("SELECT COUNT(*) FROM boards WHERE name=? AND type<>?", name.toLowerCase(Locale.ROOT), BoardType.PRIVATE.getName()) > 0;
    }

    /**
     * Returns the state of a public or personal board of this server, replayed from its log.
     *
     * @param board The board.
     * @return The state, null if there is no such board.
     */
    public static BoardState state(BoardAddress board)
    {
        if(board.isPrivate() || !board.domain().equals(ServerIdentity.getDomain()))
        {
            return null;
        }

        // Loaded within the cache's own lock, so a load under way while the board is withheld is dropped with the rest
        return STATES.get(board.toString(), key -> load(board));
    }

    /**
     * Reads a public or personal board's state, null if there is none or this server withheld it.
     *
     * @param board The board.
     * @return The state, null if there is no such board or it is withheld.
     */
    private static BoardState load(BoardAddress board)
    {
        String type = DatabaseConnection.queryOne("SELECT type, withheld FROM boards WHERE address=?",
                resultSet -> resultSet.getBoolean("withheld") ? WITHHELD : resultSet.getString("type"), board);
        if(WITHHELD.equals(type))
        {
            return null;
        }

        if(type == null)
        {
            PeerAddress owner = board.ownerIfPersonal();
            if(owner == null || owner.isBot() || AccountManager.getAccountByUsername(board.name()) == null)
            {
                return null;
            }

            return BoardState.personal(board);
        }

        BoardType boardType = NamedEnumInterface.fromName(BoardType.class, type);
        BoardState base = boardType == BoardType.PERSONAL ? BoardState.personal(board) : BoardState.empty(board, BoardType.COMMUNITY);
        return base.apply(getLog(board, -1, Integer.MAX_VALUE));
    }

    /**
     * Returns the state of a board that must exist, for a writer holding its row lock. It catches the cached state up
     * with the log entries committed after it (one indexed query) instead of replaying the whole log.
     *
     * @param board The board.
     * @return The state.
     */
    private static BoardState current(BoardAddress board)
    {
        BoardState cached = STATES.getIfPresent(board.toString());
        if(cached == null)
        {
            return require(board);
        }

        BoardState state = cached.apply(getLog(board, cached.getSeq(), Integer.MAX_VALUE));
        if(!state.exists())
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
        }

        return state;
    }

    /**
     * Caches a state unless a newer one is cached already, so a reader that replayed an older log never overwrites a
     * writer's newer state.
     *
     * @param board The board.
     * @param state The state.
     * @return The cached state.
     */
    private static BoardState cache(BoardAddress board, BoardState state)
    {
        return STATES.asMap().merge(board.toString(), state, (cached, fresh) -> fresh.getSeq() >= cached.getSeq() ? fresh : cached);
    }

    /**
     * Returns the state of a board that must exist.
     *
     * @param board The board.
     * @return The state.
     * @throws SocialboxException With NOT_FOUND if there is no such board, SPACE_WITHHELD if the server withheld it.
     */
    public static BoardState require(BoardAddress board)
    {
        BoardState state = state(board);
        if(state == null && isWithheld(board))
        {
            throw new SocialboxException(StandardError.SPACE_WITHHELD, "This server withheld the board");
        }

        if(state == null || !state.exists())
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
        }

        return state;
    }

    /**
     * Returns whether an account may read a board. Anyone may, but the accounts it banned read nothing of it, not
     * even its log. Nobody joins a public or personal board, so there is nothing else to check, except for bots. A bot
     * reads (and follows) a board only as one of its administrators, or to accept its invitation as one.
     *
     * @param state The board's state.
     * @param viewer The reading account, null if anonymous.
     * @return True if it may read.
     */
    public static boolean canRead(BoardState state, PeerAddress viewer)
    {
        if(viewer == null)
        {
            return true;
        }

        if(state.getBannedBy(viewer) != null)
        {
            return false;
        }

        return !viewer.isBot() || SpaceRoles.mayBotRead(state, viewer);
    }

    /**
     * Requires an account to be allowed to read a board ({@link #canRead}).
     *
     * @param board The board.
     * @param viewer The reading account, null if anonymous.
     * @return The board's state.
     * @throws SocialboxException With NOT_FOUND if there is no such board, FORBIDDEN if the viewer is banned (or is a
     *                             bot that is not one of its administrators).
     */
    public static BoardState requireReader(BoardAddress board, PeerAddress viewer)
    {
        BoardState state = require(board);
        if(!canRead(state, viewer))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, viewer.isBot() && state.getBannedBy(viewer) == null ?
                    "A bot reads only the boards it administers" : "Banned from this board");
        }

        return state;
    }

    /**
     * Creates a community board from its signed CREATE entry.
     *
     * @param session The creating session.
     * @param entry The entry.
     * @return The board's information.
     */
    public static BoardInfo create(SessionRow session, BoardEntry entry)
    {
        BoardAddress board = entry.board();
        if(entry.settings() != null)
        {
            Spaces.requireCleanup(entry.settings().cleanup());
            SpacePictures.requireNone(entry.settings());
        }

        if(entry.type() != BoardEntryType.CREATE || board.isPrivate() || !board.domain().equals(ServerIdentity.getDomain()))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A community board of this server is created by a CREATE entry");
        }

        Spaces.requireCreator(session, entry);
        if(!ServerIdentity.isLocal(entry.actor()) && !Configuration.getLimitsConfiguration().getFlag(ServerProperty.BOARDS_REMOTE_CREATE))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "This server creates boards for its own accounts only");
        }

        Spaces.claimOwnership(() -> Spaces.claimName(board.name(), () ->
        {
            Spaces.requireNameFree(board.name(), board.domain());
            requireOwnedBelowLimit(entry.actor());
            BoardState created = BoardState.empty(board, BoardType.COMMUNITY).apply(entry);
            DatabaseConnection.transaction(() ->
            {
                if(!insertBoard(board, BoardType.COMMUNITY))
                {
                    throw new SocialboxException(StandardError.NAME_TAKEN, Spaces.ERROR_NAME_TAKEN);
                }

                store(board, created, List.of(entry));
            });
            return null;
        }));

        SpaceSigners.record(id(board), session);
        return info(board);
    }

    /**
     * Appends signed entries to a board's log, each by the session's own account.
     *
     * @param session The session.
     * @param board The board.
     * @param entries The entries.
     * @param picture The image of the new picture an entry names, null if none.
     * @return The board's new state.
     */
    public static BoardState append(SessionRow session, BoardAddress board, List<BoardEntry> entries, byte[] picture)
    {
        Spaces.requireAppendable(session, entries);
        BoardState before = require(board);
        Spaces.requireCurrentHolder(before, session);
        // New pictures are checked before the lock, because a check may decode an image
        SpacePictures.verifyNew(board.toString(), before, session.getAddress(), entries.stream().filter(entry -> entry.type() == BoardEntryType.SETTINGS)
                .map(BoardEntry::settings).filter(Objects::nonNull).toList(), picture);

        Supplier<BoardState> change = () -> DatabaseConnection.withBoardLock(board, () ->
        {
            BoardState state = current(board);
            for(BoardEntry entry : entries)
            {
                if(entry.type() == BoardEntryType.CREATE || entry.type() == BoardEntryType.REKEY || entry.type() == BoardEntryType.PURGE)
                {
                    throw new SocialboxException(StandardError.SPACE_LOG_INVALID, "Not an entry of an existing public board");
                }

                if(BoardRules.actsOnItem(entry.type()))
                {
                    Row row = getRow(board, entry.itemUuid());
                    String refusal = BoardRules.checkItemEntry(entry, row == null ? null : new BoardRules.Target(row.item().author(),
                            row.item().type(), row.deleted()));
                    if(refusal != null)
                    {
                        throw new SocialboxException(StandardError.SPACE_LOG_INVALID, refusal);
                    }
                }

                if(entry.type() == BoardEntryType.TRANSFER && state.getType() == BoardType.COMMUNITY)
                {
                    requireOwnedBelowLimit(entry.target());
                }

                String refusal = BoardRules.checkPublic(state.at(entry.time()), entry);
                if(refusal != null)
                {
                    throw new SocialboxException(StandardError.FORBIDDEN, refusal);
                }

                state = state.apply(entry);
            }

            store(board, state, entries);
            if(entries.stream().anyMatch(entry -> entry.type() == BoardEntryType.SETTINGS || entry.type() == BoardEntryType.DELETE))
            {
                SpacePictures.apply(board.toString(), state.isDeleted() ? null : state.getSettings().picture(), picture);
            }

            return state;
        });
        BoardState result = entries.stream().anyMatch(entry -> entry.type() == BoardEntryType.TRANSFER) ? Spaces.claimOwnership(change) : change.get();
        SpaceSigners.record(id(board), session);

        SocialboxServer.EXECUTOR.execute(() -> entries.forEach(entry -> notifyEntry(board, entry, result)));
        if(result.isDeleted())
        {
            SocialboxServer.EXECUTOR.execute(() -> removeContent(board));
        }

        Set<PeerAddress> leaders = new HashSet<>(result.getAdmins().keySet());
        leaders.add(result.getOwner());
        for(PeerAddress leader : leaders)
        {
            if(ServerIdentity.isLocal(leader) && !leader.equals(session.getAddress()))
            {
                EventJournal.publish(leader, EventType.BOARD_CHANGED, new BoardNotice(board, session.getAddress(), null, null));
            }
        }

        return result;
    }

    /**
     * Returns a board's log entries after a seq.
     *
     * @param board The board.
     * @param after The seq after which to start, -1 for the whole log.
     * @param limit The most entries.
     * @return The entries, oldest first.
     */
    public static List<BoardEntry> getLog(BoardAddress board, long after, int limit)
    {
        return DatabaseConnection.query("SELECT entry FROM space_log WHERE space_id=? AND seq>? ORDER BY seq LIMIT ?",
                resultSet -> Codec.decode(Encoding.MSGPACK, resultSet.getBytes("entry"), BoardEntry.class), id(board), after, limit);
    }

    /**
     * Stores applied entries and the resulting state's summary. Runs inside the board's lock.
     *
     * @param board The board.
     * @param state The resulting state.
     * @param entries The applied entries.
     */
    private static void store(BoardAddress board, BoardState state, List<BoardEntry> entries)
    {
        DatabaseConnection.afterCommit(() -> cache(board, state));
        insertBoard(board, state.getType());
        long modseq = nextModseq(board, entries.size());
        for(BoardEntry entry : entries)
        {
            DatabaseConnection.update("INSERT INTO space_log (space_id, seq, entry, modseq) VALUES (?, ?, ?, ?)", id(board), entry.seq(),
                    Codec.encode(Encoding.MSGPACK, entry), ++modseq);
            if(entry.itemUuid() != null)
            {
                DatabaseConnection.update("UPDATE board_items SET modseq=? WHERE board_id=? AND item_uuid=?", modseq, id(board), entry.itemUuid());
            }
        }

        BoardSettings settings = state.getSettings();
        DatabaseConnection.update("""
                UPDATE boards
                SET settings=?, log_seq=?, log_hash=?, owner=?, admins=?, listed=?, modseq=?
                WHERE address=?
                """, Codec.encode(Encoding.MSGPACK, settings), state.getSeq(), state.getHash(), state.isDeleted() ? null : state.getOwner(),
                state.getAdmins().size(), state.getType() == BoardType.COMMUNITY && settings.listed() && !state.isDeleted(), modseq, board);
    }

    /**
     * Submits a post, comment, edit or deletion.
     *
     * @param session The author's session.
     * @param board The board.
     * @param item The signed item.
     * @param content The encoded content, null for deletions.
     * @return The item as served.
     */
    public static BoardItemView submit(SessionRow session, BoardAddress board, BoardItem item, byte[] content)
    {
        if(!item.board().equals(board) || !item.verifySignature())
        {
            throw new SocialboxException(StandardError.INVALID_SIGNATURE, "The item is malformed or not signed");
        }

        Spaces.requireAuthor(session, item.author(), item);
        ServerIdentity.requireCurrent(item.time());
        byte[] encoded = item.type() == BoardItemType.DELETE ? new byte[0] : content;
        if(encoded == null || !item.matches(encoded))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The content does not match the signed hash");
        }

        BoardState state = require(board);
        Spaces.requireCurrentHolder(state, session);
        Row target = item.parentUuid() == null ? null : getRow(board, item.parentUuid());
        Row root = item.rootUuid() == null ? null : getRow(board, item.rootUuid());
        BoardItemType shape = item.type() == BoardItemType.EDIT && target != null ? target.item().type() : item.type();
        BoardContent decoded = item.type() == BoardItemType.DELETE ? null : decodeContent(board, shape, encoded);
        if(decoded != null)
        {
            Spaces.requireLogHead(decoded.logHead(), state, after -> getLog(board, after, 1));
        }

        BotPolicy.requireAliasAllowed(item.author(), decoded == null ? null : decoded.alias());
        requireAllowed(state, item, decoded, target);

        if(decoded != null && state.getSettings().newcomerWait() > 0)
        {
            Long first = DatabaseConnection.queryOne("SELECT MIN(created) AS first FROM board_items WHERE board_id=? AND author=?", resultSet ->
            {
                long value = resultSet.getLong("first");
                return resultSet.wasNull() ? null : value;
            }, id(board), item.author());
            long left = BoardRules.newcomerWait(state, item.author(), decoded, first, System.currentTimeMillis());
            if(left > 0)
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "Newcomers wait before their items carry links or shared items",
                        Map.of(SocialboxException.RETRY_AFTER, (left + 999) / 1000));
            }
        }

        if(item.type() != BoardItemType.POST)
        {
            boolean rootType = root != null && root.item().type() == BoardItemType.POST;
            if(!rootType || (target != null && !Objects.equals(target.root() == null ? target.item().itemUuid() : target.root(), item.rootUuid())))
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The item names a thread it does not belong to");
            }
        }

        boolean stored = DatabaseConnection.withBoardLock(board, () ->
        {
            BoardState live = current(board);
            insertBoard(board, state.getType());
            Row existing = getRow(board, item.itemUuid());
            if(existing != null)
            {
                if(!Arrays.equals(existing.item().signature(), item.signature()))
                {
                    throw new SocialboxException(StandardError.CONFLICT, "Another item has this identifier");
                }

                return false;
            }

            // Decided again under the lock, because a ban, deletion or takedown may have come in between
            Row parent = item.parentUuid() == null ? null : getRow(board, item.parentUuid());
            requireAllowed(live, item, decoded, parent);
            if(item.type() == BoardItemType.EDIT && parent != null && parent.edit() != null && parent.edit().time() >= item.time())
            {
                // The newest edit counts, so an older one another device retries late changes nothing
                return false;
            }

            long modseq = nextModseq(board, 2);
            switch(item.type())
            {
                case POST ->
                {
                    DatabaseConnection.update("""
                            INSERT INTO board_items (board_id, item_uuid, type, author, item, content, created, modseq)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                            """, id(board), item.itemUuid(), item.type().getName(), item.author(), Codec.encode(Encoding.MSGPACK, item), encoded, item.time(),
                            modseq + 1);
                    DatabaseConnection.update("UPDATE boards SET posts=posts+1 WHERE address=?", board);
                }
                case COMMENT ->
                {
                    int depth = target.depth() + 1;
                    if(depth > MAX_DEPTH)
                    {
                        throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "Threads nest at most " + MAX_DEPTH + " levels");
                    }

                    DatabaseConnection.update("""
                            INSERT INTO board_items (board_id, item_uuid, type, parent_uuid, root_uuid, author, item, content, depth, created, modseq)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                            """, id(board), item.itemUuid(), item.type().getName(), item.parentUuid(), item.rootUuid(), item.author(),
                            Codec.encode(Encoding.MSGPACK, item), encoded, depth, item.time(), modseq + 1);
                    DatabaseConnection.update("UPDATE board_items SET comments=comments+1, modseq=? WHERE board_id=? AND item_uuid=?", modseq + 2, id(board),
                            item.rootUuid());
                }
                case EDIT -> DatabaseConnection.update("UPDATE board_items SET content=?, edit=?, modseq=? WHERE board_id=? AND item_uuid=?", encoded,
                        Codec.encode(Encoding.MSGPACK, item), modseq + 1, id(board), item.parentUuid());
                case DELETE ->
                {
                    DatabaseConnection.update("UPDATE board_items SET content=NULL, edit=?, deleted=1, modseq=? WHERE board_id=? AND item_uuid=?",
                            Codec.encode(Encoding.MSGPACK, item), modseq + 1, id(board), item.parentUuid());
                    if(target.item().type() == BoardItemType.POST)
                    {
                        uncountPost(board);
                    }
                }
                default -> throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Unknown item type");
            }

            UUID thread = item.type() == BoardItemType.POST ? item.itemUuid() : item.rootUuid();
            touch(board, thread, item.time());
            UUID owner = item.type() == BoardItemType.EDIT || item.type() == BoardItemType.DELETE ? item.parentUuid() : item.itemUuid();
            ContainerRefs.attach(board.container(), owner, Spaces.fileUuids(board, decoded == null ? null : decoded.media()), item.author());
            setModseq(board, modseq + 2);
            return true;
        });

        if(stored)
        {
            SpaceSigners.record(id(board), session);
        }

        if(stored && (item.type() == BoardItemType.POST || item.type() == BoardItemType.COMMENT))
        {
            Row post = item.type() == BoardItemType.POST ? null : root;
            SocialboxServer.EXECUTOR.execute(() -> notifyItem(board, item, decoded, target, post));
        }

        boolean standalone = item.type() == BoardItemType.POST || item.type() == BoardItemType.COMMENT;
        UUID shown = standalone ? item.itemUuid() : item.parentUuid();
        return view(getRow(board, shown), state, session.getAddress());
    }

    /**
     * Submits a vote; a newer vote of the same account replaces the older one.
     *
     * @param session The voter's session.
     * @param board The board.
     * @param vote The signed vote.
     * @return The item with its new counts.
     */
    public static BoardItemView vote(SessionRow session, BoardAddress board, BoardVote vote)
    {
        if(!vote.board().equals(board) || !vote.verifySignature())
        {
            throw new SocialboxException(StandardError.INVALID_SIGNATURE, "The vote is malformed or not signed");
        }

        Spaces.requireAuthor(session, vote.voter(), vote);
        ServerIdentity.requireCurrent(vote.time());
        BoardState state = require(board);
        Spaces.requireCurrentHolder(state, session);
        requireVotable(state, vote);
        DatabaseConnection.withBoardLock(board, () ->
        {
            // Decided again under the lock, because a ban, deletion or takedown may have come in between
            requireVotable(current(board), vote);
            BoardVote stored = DatabaseConnection.queryOne("SELECT vote FROM board_votes WHERE board_id=? AND item_uuid=? AND voter=?",
                    resultSet -> Codec.decode(Encoding.MSGPACK, resultSet.getBytes("vote"), BoardVote.class), id(board), vote.itemUuid(), vote.voter());
            if(stored != null && stored.time() >= vote.time())
            {
                return null;
            }

            DatabaseConnection.update("""
                    INSERT INTO board_votes (board_id, item_uuid, voter, value, vote)
                    VALUES (?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE value=VALUES(value), vote=VALUES(vote)
                    """, id(board), vote.itemUuid(), vote.voter(), vote.value(), Codec.encode(Encoding.MSGPACK, vote));
            long modseq = nextModseq(board, 1) + 1;
            int old = stored == null ? 0 : stored.value();
            int up = (vote.value() == 1 ? 1 : 0) - (old == 1 ? 1 : 0);
            int down = (vote.value() == -1 ? 1 : 0) - (old == -1 ? 1 : 0);
            DatabaseConnection.update("""
                    UPDATE board_items
                    SET upvotes=upvotes+?, downvotes=downvotes+?, modseq=?
                    WHERE board_id=? AND item_uuid=?
                    """, up, down, modseq, id(board), vote.itemUuid());
            Row voted = getRow(board, vote.itemUuid());
            touch(board, voted == null || voted.root() == null ? vote.itemUuid() : voted.root(), vote.time());
            setModseq(board, modseq);
            return null;
        });

        return view(getRow(board, vote.itemUuid()), state, session.getAddress());
    }

    /**
     * Returns a voter's own votes on items.
     *
     * @param board The board.
     * @param voter The voter.
     * @param itemUuids The items.
     * @return The votes.
     */
    public static List<BoardVote> getVotes(BoardAddress board, PeerAddress voter, List<UUID> itemUuids)
    {
        requireIdCount(itemUuids);
        if(itemUuids.isEmpty())
        {
            return new ArrayList<>();
        }

        return DatabaseConnection.query("SELECT vote FROM board_votes WHERE board_id=? AND voter=? AND item_uuid IN (?)",
                resultSet -> Codec.decode(Encoding.MSGPACK, resultSet.getBytes("vote"), BoardVote.class), id(board), voter, itemUuids);
    }

    /**
     * Returns what the server holds of a board.
     *
     * @param board The board.
     * @return The information.
     */
    public static BoardInfo info(BoardAddress board)
    {
        return info(board, require(board));
    }

    /**
     * Returns how a board is described to readers, from its state.
     *
     * @param board The board.
     * @param state Its state.
     * @return The information.
     */
    public static BoardInfo info(BoardAddress board, BoardState state)
    {
        Long[] counts = DatabaseConnection.queryOne("SELECT posts, created FROM boards WHERE address=?",
                resultSet -> new Long[]{resultSet.getLong("posts"), resultSet.getLong("created")}, board);
        AccountLogHead head = state.getHead();
        return new BoardInfo(board, state.getType(), state.getSettings(), state.getOwner(), state.getAdmins().size(),
                counts == null ? 0 : counts[0], head, counts == null ? 0 : counts[1], state.isDeleted());
    }

    /**
     * Lists the posts and comments of a board that carry files, newest first.
     *
     * @param board The board.
     * @param viewer The reading account, null if anonymous.
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<BoardItemView> listFiles(BoardAddress board, PeerAddress viewer, int page, int size)
    {
        BoardState state = requireReader(board, viewer);
        boolean moderator = SpaceRoles.has(state, viewer, SpacePermission.MODERATE);
        return visible(DatabaseConnection.queryPage("""
                SELECT *
                FROM board_items
                WHERE board_id=? AND deleted=0 AND item_uuid IN (SELECT item_uuid FROM container_refs WHERE container=?)
                ORDER BY created DESC, item_uuid DESC
                """, BoardManager::mapRow, page, size, id(board), board.container()), state, viewer, moderator);
    }

    /**
     * Lists a board's posts.
     *
     * @param board The board.
     * @param viewer The reading account, null if anonymous.
     * @param sort The order.
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<BoardItemView> listPosts(BoardAddress board, PeerAddress viewer, BoardSort sort, int page, int size)
    {
        BoardState state = requireReader(board, viewer);
        boolean moderator = SpaceRoles.has(state, viewer, SpacePermission.MODERATE);
        if(sort == BoardSort.HOT)
        {
            List<Row> recent = new ArrayList<>(DatabaseConnection.query("""
                    SELECT *
                    FROM board_items
                    WHERE board_id=? AND type=? AND deleted=0
                    ORDER BY created DESC LIMIT ?
                    """, BoardManager::mapRow, id(board), BoardItemType.POST.getName(), HOT_WINDOW));
            Set<String> seen = new HashSet<>();
            recent.forEach(row -> seen.add(row.item().itemUuid().toString()));
            for(String pinned : state.getPinned())
            {
                Row row = seen.contains(pinned) ? null : getRow(board, UUID.fromString(pinned));
                if(row != null && !row.deleted() && row.item().type() == BoardItemType.POST)
                {
                    recent.add(row);
                }
            }

            List<BoardItemView> views = recent.stream().map(row -> view(row, state, viewer)).filter(view -> moderator || !view.removed())
                    .sorted(BoardRules.order(BoardSort.HOT)).toList();
            int from = (int) Math.min(views.size(), DatabaseConnection.offset(page, size));
            return Page.of(views.subList(from, Math.min(views.size(), from + size + 1)), page, size);
        }

        String sql = sort == BoardSort.TOP ?
                "SELECT * FROM board_items WHERE board_id=? AND type=? AND deleted=0 ORDER BY score DESC, created DESC, item_uuid DESC" :
                "SELECT * FROM board_items WHERE board_id=? AND type=? AND deleted=0 ORDER BY created DESC, item_uuid DESC";
        return visible(DatabaseConnection.queryPage(sql, BoardManager::mapRow, page, size, id(board), BoardItemType.POST.getName()), state, viewer, moderator);
    }

    /**
     * Builds a page of what a viewer may see. Whether more follow is told by the rows read, one more than the page size,
     * so a removed item never makes a page look like the last one.
     *
     * @param rows The rows read.
     * @param state The board's state.
     * @param viewer The reading account, null if anonymous.
     * @param moderator True if the viewer may see removed items.
     * @return The page.
     */
    private static Page<BoardItemView> visible(Page<Row> rows, BoardState state, PeerAddress viewer, boolean moderator)
    {
        return new Page<>(rows.items().stream().map(row -> view(row, state, viewer)).filter(view -> moderator || !view.removed()).toList(), rows.page(), rows.more());
    }

    /**
     * Returns the comments of a post in the order they were written; clients build the tree from their parents.
     *
     * @param board The board.
     * @param post The post.
     * @param viewer The reading account, null if anonymous.
     * @param after The creation time after which to start, 0 for all.
     * @param afterUuid The last comment seen, which breaks ties of the same time, may be null.
     * @param limit The most comments.
     * @return The comments.
     */
    public static List<BoardItemView> comments(BoardAddress board, UUID post, PeerAddress viewer, long after, UUID afterUuid, int limit)
    {
        BoardState state = requireReader(board, viewer);
        // Without the last comment, those of the same time are left out, as a cursor of a time alone asks
        List<Row> rows = afterUuid == null ?
                DatabaseConnection.query("""
                        SELECT *
                        FROM board_items
                        WHERE board_id=? AND root_uuid=? AND created>?
                        ORDER BY created, item_uuid LIMIT ?
                        """, BoardManager::mapRow, id(board), post, after, limit) :
                DatabaseConnection.query("""
                        SELECT *
                        FROM board_items
                        WHERE board_id=? AND root_uuid=? AND (created>? OR (created=? AND item_uuid>?))
                        ORDER BY created, item_uuid LIMIT ?
                        """, BoardManager::mapRow, id(board), post, after, after, afterUuid, limit);
        return rows.stream().map(row -> view(row, state, viewer)).toList();
    }

    /**
     * Returns items by identifier.
     *
     * @param board The board.
     * @param itemUuids The items.
     * @param viewer The reading account, null if anonymous.
     * @return The items found.
     */
    public static List<BoardItemView> items(BoardAddress board, List<UUID> itemUuids, PeerAddress viewer)
    {
        requireIdCount(itemUuids);
        BoardState state = requireReader(board, viewer);
        List<BoardItemView> views = new ArrayList<>();
        for(UUID itemUuid : itemUuids)
        {
            Row row = getRow(board, itemUuid);
            if(row != null)
            {
                views.add(view(row, state, viewer));
            }
        }

        return views;
    }

    /**
     * Returns a board's current position, which is its newest modseq.
     *
     * @param board The board.
     * @return The position.
     */
    public static long modseq(BoardAddress board)
    {
        Long modseq = DatabaseConnection.queryOne("SELECT modseq FROM boards WHERE address=?", resultSet -> resultSet.getLong("modseq"), board);
        return modseq == null ? 0 : modseq;
    }

    /**
     * Returns the log entries and items that changed on boards after cursors, oldest change first.
     *
     * @param cursors The boards and their cursors.
     * @param viewer The reading account, null if anonymous.
     * @param limit The most changes per board.
     * @return The changes, one per board that exists.
     */
    public static List<BoardChanges> changes(List<BoardCursor> cursors, PeerAddress viewer, int limit)
    {
        Map<BoardCursor, BoardState> states = new LinkedHashMap<>();
        for(BoardCursor cursor : cursors)
        {
            BoardState state = state(cursor.board());
            // Banned accounts, and bots that do not administer it, follow nothing of it
            if(state != null && state.exists() && canRead(state, viewer))
            {
                states.put(cursor, state);
            }
        }

        Map<String, Long> afters = new LinkedHashMap<>();
        states.keySet().forEach(cursor -> afters.put(cursor.board().toString(), cursor.after()));
        Map<String, ChangeRows> together = afters.size() > 1 ? changeRows(afters, limit) : Map.of();
        List<BoardChanges> changes = new ArrayList<>();
        long budget = Configuration.getLimitsConfiguration().getPageBytes();
        boolean first = true;
        for(Map.Entry<BoardCursor, BoardState> followed : states.entrySet())
        {
            BoardCursor cursor = followed.getKey();
            BoardState state = followed.getValue();
            String board = cursor.board().toString();
            ChangeRows read = together.containsKey(board) ? together.get(board) :
                    SpaceReads.read(board, cursor.after() + "/" + limit, () -> changeRows(board, cursor.after(), limit));
            List<Object[]> entries = read.entries();
            List<Row> rows = read.rows();
            boolean more = entries.size() > limit || rows.size() > limit;
            long through = Long.MAX_VALUE;
            if(entries.size() > limit)
            {
                through = Math.min(through, (long) entries.get(limit - 1)[1]);
            }

            if(rows.size() > limit)
            {
                through = Math.min(through, rows.get(limit - 1).modseq());
            }

            int candidates = 0;
            while(candidates < rows.size() && rows.get(candidates).modseq() <= through)
            {
                candidates++;
            }

            int fits = CursorPage.fitting(rows, candidates, ROW_BYTES, budget, first);
            if(fits < candidates)
            {
                more = true;
                through = fits == 0 ? cursor.after() : rows.get(fits - 1).modseq();
            }

            for(int i = 0; i < fits; i++)
            {
                budget -= ROW_BYTES.applyAsLong(rows.get(i));
            }

            first = false;

            long last = through;
            List<BoardEntry> keptEntries = entries.stream().filter(entry -> (long) entry[1] <= last).map(entry -> (BoardEntry) entry[0]).toList();
            List<BoardItemView> keptItems = rows.stream().filter(row -> row.modseq() <= last).map(row -> view(row, state, viewer)).toList();
            long cursorValue = more ? through : Math.max(cursor.after(), Math.max(entries.isEmpty() ? 0 : (long) entries.getLast()[1],
                    rows.isEmpty() ? 0 : rows.getLast().modseq()));
            changes.add(new BoardChanges(cursor.board(), keptEntries, keptItems, cursorValue, more));
        }

        return changes;
    }

    /**
     * The log entries and items of a board changed after a position, read together.
     *
     * @param entries The log entries, each with its modseq.
     * @param rows The board item rows.
     */
    private record ChangeRows(List<Object[]> entries, List<Row> rows)
    {
    }

    /**
     * Retrieves change log entries and board item rows for the specified board with a modification
     * sequence greater than the given value, up to the requested limit plus one row to allow callers
     * to determine whether additional changes are available.
     *
     * @param board the board identifier whose changes should be read
     * @param after the exclusive modification sequence threshold
     * @param limit the maximum number of changes requested, with one additional row queried for pagination detection
     * @return the collected change log entries and board item rows for the requested board
     */
    private static ChangeRows changeRows(String board, long after, int limit)
    {
        List<ChangeRows> read = new ArrayList<>(1);
        DatabaseConnection.transaction(() ->
        {
            // The position first, since nothing committed after it may be half in what follows
            long through = DatabaseConnection.count("SELECT modseq FROM boards WHERE address=?", board);
            List<Object[]> entries = DatabaseConnection.query("""
                    SELECT entry, modseq
                    FROM space_log
                    WHERE space_id=? AND modseq>?
                    ORDER BY modseq LIMIT ?
                    """, resultSet -> new Object[]{Codec.decode(Encoding.MSGPACK, resultSet.getBytes("entry"), BoardEntry.class), resultSet.getLong("modseq")},
                    id(board), after, limit + 1);
            List<Row> rows = DatabaseConnection.query("SELECT * FROM board_items WHERE board_id=? AND modseq>? ORDER BY modseq LIMIT ?", BoardManager::mapRow,
                    id(board), after, limit + 1);
            read.add(new ChangeRows(SpaceReads.upTo(entries, entry -> (long) entry[1], through), SpaceReads.upTo(rows, Row::modseq, through)));
        });
        return read.getFirst();
    }

    /**
     * Reads many boards' changes after their positions, as {@link #changeRows(String, long, int)}
     * does for one, in a few statements for all of them.
     *
     * @param afters Each board's position.
     * @param limit The most changes of each type per board.
     * @return Each board's changes.
     */
    private static Map<String, ChangeRows> changeRows(Map<String, Long> afters, int limit)
    {
        Map<String, ChangeRows> read = new HashMap<>();
        DatabaseConnection.transaction(() ->
        {
            Map<Long, String> addresses = new HashMap<>();
            Map<Long, Long> idAfters = new HashMap<>();
            afters.forEach((board, after) ->
            {
                long id = id(board);
                if(id != SpaceIds.NONE)
                {
                    addresses.put(id, board);
                    idAfters.put(id, after);
                }
            });
            Map<String, Long> throughs = new HashMap<>();
            DatabaseConnection.query("SELECT id, modseq FROM boards WHERE id IN (?)",
                    resultSet -> throughs.put(addresses.get(resultSet.getLong("id")), resultSet.getLong("modseq")), idAfters.keySet());
            Map<String, List<Object[]>> entries = new HashMap<>();
            for(Object[] entry : DatabaseConnection.queryPages("SELECT space_id, entry, modseq FROM space_log", "space_id", idAfters, limit + 1,
                    resultSet -> new Object[]{addresses.get(resultSet.getLong("space_id")), Codec.decode(Encoding.MSGPACK, resultSet.getBytes("entry"), BoardEntry.class),
                            resultSet.getLong("modseq")}))
            {
                entries.computeIfAbsent((String) entry[0], ignored -> new ArrayList<>()).add(new Object[]{entry[1], entry[2]});
            }

            Map<String, List<Row>> rows = new HashMap<>();
            for(Map.Entry<String, Row> row : DatabaseConnection.queryPages("SELECT * FROM board_items", "board_id", idAfters, limit + 1,
                    resultSet -> Map.entry(addresses.get(resultSet.getLong("board_id")), mapRow(resultSet))))
            {
                rows.computeIfAbsent(row.getKey(), ignored -> new ArrayList<>()).add(row.getValue());
            }

            afters.keySet().forEach(board ->
            {
                long through = throughs.getOrDefault(board, 0L);
                List<Object[]> boardEntries = new ArrayList<>(entries.getOrDefault(board, List.of()));
                boardEntries.sort(Comparator.comparingLong(entry -> (long) entry[1]));
                List<Row> boardRows = new ArrayList<>(rows.getOrDefault(board, List.of()));
                boardRows.sort(Comparator.comparingLong(Row::modseq));
                read.put(board, new ChangeRows(SpaceReads.upTo(boardEntries, entry -> (long) entry[1], through), SpaceReads.upTo(boardRows, Row::modseq, through)));
            });
        });

        return read;
    }

    /**
     * Lists the listed community boards, optionally matching a query.
     *
     * @param query Text the name or title contains, may be null.
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<BoardInfo> directory(String query, int page, int size)
    {
        String like = Spaces.likePattern(query);
        Page<String> addresses = DatabaseConnection.queryPage("""
                SELECT address
                FROM boards
                WHERE listed=1 AND withheld=0 AND type=? AND (name LIKE ? OR LOWER(CAST(settings AS CHAR)) LIKE ?)
                ORDER BY posts DESC, address
                """, resultSet -> resultSet.getString("address"), page, size, BoardType.COMMUNITY.getName(), like, like);
        return new Page<>(addresses.items().stream().map(address -> info(BoardAddress.parse(address))).toList(), page, addresses.more());
    }

    /**
     * Returns whether this server withheld a board (management function set).
     *
     * @param board The board.
     * @return True if withheld.
     */
    public static boolean isWithheld(BoardAddress board)
    {
        return !board.isPrivate() && DatabaseConnection.count("SELECT COUNT(*) FROM boards WHERE address=? AND withheld=1", board) > 0;
    }

    /**
     * Withholds a public or personal board of this server. It takes and serves nothing from then on, and its posts,
     * comments, votes and files are removed. Its log and name stay, so nobody takes the name over, and readers learn
     * why it went quiet from SPACE_WITHHELD.
     *
     * @param board The board.
     * @throws SocialboxException With NOT_FOUND if this server holds nothing of it, SPACE_WITHHELD if it was withheld before.
     */
    public static void withhold(BoardAddress board)
    {
        require(board);
        int updated = DatabaseConnection.withBoardLock(board, () ->
        {
            int count = DatabaseConnection.update("UPDATE boards SET withheld=1, listed=0 WHERE address=? AND type<>? AND withheld=0", board,
                    BoardType.PRIVATE.getName());
            PictureManager.clear(board.toString());
            DatabaseConnection.afterCommit(() -> STATES.invalidate(board.toString()));
            UpdateHub.changedAfterCommit(board.toString());
            return count;
        });

        if(updated == 0)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "The board holds nothing to withhold");
        }

        DatabaseConnection.afterCommit(() -> removeContent(board));
    }

    /**
     * Withholds one post or comment of a public or personal board. Its content and files are removed
     * and readers see it as withheld, never as deleted by its author, because its author signed no deletion.
     *
     * @param board The board.
     * @param itemUuid The item.
     * @throws SocialboxException With NOT_FOUND if there is no such item, or it was deleted or withheld before.
     */
    public static void withholdItem(BoardAddress board, UUID itemUuid)
    {
        require(board);
        DatabaseConnection.withBoardLock(board, () ->
        {
            Row row = getRow(board, itemUuid);
            if(row == null || row.deleted())
            {
                throw new SocialboxException(StandardError.NOT_FOUND, "No such item");
            }

            long modseq = nextModseq(board, 1) + 1;
            DatabaseConnection.update("""
                    UPDATE board_items
                    SET content=NULL, edit=NULL, deleted=1, withheld=1, modseq=?
                    WHERE board_id=? AND item_uuid=?
                    """, modseq, id(board), itemUuid);
            if(row.item().type() == BoardItemType.POST)
            {
                uncountPost(board);
            }

            ContainerRefs.release(board.container(), List.of(itemUuid));
            return null;
        });

    }

    /**
     * Removes an account's personal board entirely, its log included, once its server deleted the account. Whoever
     * registers the name later starts a new board and inherits nothing.
     *
     * @param account The deleted account.
     */
    public static void removePersonal(PeerAddress account)
    {
        BoardAddress board = BoardAddress.personal(account);
        removeContent(board);
        DatabaseConnection.withBoardLock(board, () ->
        {
            DatabaseConnection.update("DELETE FROM space_log WHERE space_id=?", id(board));
            DatabaseConnection.update("DELETE FROM space_signers WHERE space_id=?", id(board));
            DatabaseConnection.update("DELETE FROM boards WHERE address=?", board);
            PictureManager.clear(board.toString());
            SpaceIds.forget(DatabaseTable.BOARDS, board);
            DatabaseConnection.afterCommit(() -> STATES.invalidate(board.toString()));
            UpdateHub.changedAfterCommit(board.toString());
            return null;
        });
    }

    /**
     * Lists the public and personal boards this server hosts, withheld ones included, newest first.
     *
     * @param query Text the name contains, may be null.
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<ManagementSpaceInfo> hosted(String query, int page, int size)
    {
        return DatabaseConnection.queryPage("""
                SELECT address, owner, listed, posts, bytes, withheld, created
                FROM boards
                WHERE type<>? AND name LIKE ?
                ORDER BY created DESC, address
                """, BoardManager::mapHosted, page, size, BoardType.PRIVATE.getName(), Spaces.likePattern(query));
    }

    /**
     * Ensures that the specified account owns fewer community boards than the
     * configured server limit allows.
     *
     * @param account the peer address of the account whose owned community board count is checked
     * @throws SocialboxException if the account already owns the maximum allowed number of community boards
     */
    private static void requireOwnedBelowLimit(PeerAddress account)
    {
        long owned = DatabaseConnection.count("SELECT COUNT(*) FROM boards WHERE type=? AND owner=?", BoardType.COMMUNITY.getName(), account);
        if(owned >= Configuration.getLimitsConfiguration().get(ServerLimit.BOARDS_MAX_OWNED))
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The account owns as many boards as this server allows");
        }
    }

    /**
     * Updates the last activity timestamp for the specified board item when a thread identifier is provided.
     * The stored value is constrained to be no later than the current system time and no earlier than the
     * existing last activity or creation timestamp.
     *
     * @param board the board address used to identify the board containing the item
     * @param thread the UUID of the board item to update; if null, no update is performed
     * @param time the requested activity timestamp in milliseconds
     */
    private static void touch(BoardAddress board, UUID thread, long time)
    {
        if(thread != null)
        {
            DatabaseConnection.update("UPDATE board_items SET last_activity=GREATEST(last_activity, created, ?) WHERE board_id=? AND item_uuid=?",
                    Math.min(time, System.currentTimeMillis()), id(board), thread);
        }
    }

    /**
     * Applies a public board's Auto Cleanup. Threads (a post with its comments, votes, watchers and files) with no
     * activity for longer than the board's {@code cleanup} setting are removed; pinned posts stay. Readers keep the
     * copies they archived.
     *
     * @return The threads removed.
     */
    public static int cleanup()
    {
        long now = System.currentTimeMillis();
        int removed = 0;
        List<String> addresses = Spaces.nextCleanupBatch(CLEANUP_CURSOR, CLEANUP_BATCH, after -> DatabaseConnection.query("""
                SELECT address
                FROM boards
                WHERE modseq>0 AND type<>? AND address>?
                ORDER BY address LIMIT ?
                """, resultSet -> resultSet.getString("address"), BoardType.PRIVATE.getName(), after, CLEANUP_BATCH), address -> address);
        for(String address : addresses)
        {
            BoardAddress board;
            BoardState state;
            try
            {
                board = BoardAddress.parse(address);
                state = state(board);
            }
            catch(RuntimeException e)
            {
                continue;
            }

            if(state == null)
            {
                if(isWithheld(board))
                {
                    // Usually gone already, unless the removal failed when it was withheld
                    removed += removeContent(board);
                }

                continue;
            }

            if(state.isDeleted())
            {
                removed += removeContent(board);
                continue;
            }

            long cleanup = state.getSettings() == null ? 0 : state.getSettings().cleanup();
            if(cleanup <= 0)
            {
                continue;
            }

            List<UUID> threads = DatabaseConnection.query("""
                    SELECT item_uuid
                    FROM board_items
                    WHERE board_id=? AND type=? AND GREATEST(created, last_activity)<?
                    ORDER BY created LIMIT 200
                    """, resultSet -> DatabaseConnection.uuid(resultSet, "item_uuid"), id(address), BoardItemType.POST.getName(), now - cleanup);
            for(UUID thread : threads)
            {
                if(!state.isPinned(thread))
                {
                    removeThread(board, thread);
                    removed++;
                }
            }
        }

        return removed;
    }

    /**
     * Removes every thread of a board its owner deleted, pinned ones too, with their comments, votes and files, in
     * batches. The log stays, so readers can still verify the deletion, and the name stays taken.
     *
     * @param board The deleted board.
     * @return The threads removed.
     */
    private static int removeContent(BoardAddress board)
    {
        int removed = 0;
        Set<UUID> seen = new HashSet<>();
        try
        {
            while(true)
            {
                List<UUID> threads = DatabaseConnection.query("SELECT item_uuid FROM board_items WHERE board_id=? AND root_uuid IS NULL LIMIT 200",
                        resultSet -> DatabaseConnection.uuid(resultSet, "item_uuid"), id(board));
                if(threads.isEmpty() || !seen.addAll(threads))
                {
                    return removed;
                }

                for(UUID thread : threads)
                {
                    removeThread(board, thread);
                    removed++;
                }
            }
        }
        catch(RuntimeException e)
        {
            log.warn("Failed to remove the content of deleted board {}", board, e);
            return removed;
        }
    }

    /**
     * Removes the specified thread and all of its associated items from the given board.
     *
     * @param board the board from which the thread should be removed
     * @param thread the UUID of the thread to remove
     */
    private static void removeThread(BoardAddress board, UUID thread)
    {
        DatabaseConnection.withBoardLock(board, () ->
        {
            List<UUID> items = DatabaseConnection.query("SELECT item_uuid FROM board_items WHERE board_id=? AND (item_uuid=? OR root_uuid=?)",
                    resultSet -> DatabaseConnection.uuid(resultSet, "item_uuid"), id(board), thread, thread);
            boolean post = DatabaseConnection.count("SELECT COUNT(*) FROM board_items WHERE board_id=? AND item_uuid=? AND type=? AND deleted=0", id(board),
                    thread, BoardItemType.POST.getName()) > 0;
            DatabaseConnection.update("DELETE FROM board_items WHERE board_id=? AND (item_uuid=? OR root_uuid=?)", id(board), thread, thread);
            if(!items.isEmpty())
            {
                DatabaseConnection.update("DELETE FROM board_votes WHERE board_id=? AND item_uuid IN (?)", id(board), items);
            }

            DatabaseConnection.update("DELETE FROM board_watchers WHERE board_id=? AND post_uuid=?", id(board), thread);
            if(post)
            {
                uncountPost(board);
            }

            ContainerRefs.release(board.container(), items);
            return null;
        });
    }

    /**
     * Refuses a list of item identifiers longer than a page ({@code max_page}), since each one costs a read.
     *
     * @param itemUuids The identifiers.
     * @throws SocialboxException With LIMIT_EXCEEDED.
     */
    private static void requireIdCount(List<UUID> itemUuids)
    {
        if(itemUuids.size() > ProtocolConstant.MAX_PAGE.getInt())
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "Ask for at most max_page items at once");
        }
    }

    /**
     * Checks that an item is allowed on the board as it stands.
     *
     * @param state the current state of the board
     * @param item the board item to check for permission
     * @param content the content of the board item, or null if not applicable
     * @param target the target row of the board item, or null if not applicable
     */
    private static void requireAllowed(BoardState state, BoardItem item, BoardContent content, Row target)
    {
        String refusal = BoardRules.checkItem(state, item, target == null ? null : new BoardRules.Target(target.item().author(), target.item().type(),
                target.deleted()), content == null ? 0 : content.media().size());
        if(refusal != null)
        {
            throw new SocialboxException(item.type() == BoardItemType.COMMENT && !state.getSettings().comments() ||
                    content != null && !content.media().isEmpty() && !state.getSettings().media() ? StandardError.FEATURE_DISABLED :
                    StandardError.FORBIDDEN, refusal);
        }
    }

    /**
     * Checks that a vote is allowed on the board as it stands.
     *
     * @param state the current state of the board
     * @param vote the board vote to check for permission
     */
    private static void requireVotable(BoardState state, BoardVote vote)
    {
        if(!state.getSettings().votes())
        {
            throw new SocialboxException(StandardError.FEATURE_DISABLED, "The board does not take votes");
        }

        if(!BoardRules.canVote(state, vote.voter()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Not allowed to vote on this board");
        }

        Row target = getRow(vote.board(), vote.itemUuid());
        if(target == null || target.deleted() || state.isRemoved(vote.itemUuid()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "No such item");
        }
    }

    /**
     * Decodes the encoded board content and validates it against the required board item shape,
     * configured content limits, and uploaded board media requirements.
     *
     * @param board the board address used to verify that referenced media files have been uploaded
     * @param shape the expected board item type that the decoded content must fit
     * @param encoded the encoded board content bytes to decode
     * @return the decoded and validated board content
     * @throws SocialboxException if the decoded content does not fit the expected shape, exceeds configured limits,
     *         or references media files that are not available on the board
     */
    private static BoardContent decodeContent(BoardAddress board, BoardItemType shape, byte[] encoded)
    {
        BoardContent content = Spaces.decode(encoded, BoardContent.class);

        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        if(!content.fits(shape, limits.get(ProtocolConstant.BOARDS_MAX_TITLE), limits.get(ProtocolConstant.BOARDS_MAX_TEXT),
                limits.get(ProtocolConstant.BOARDS_MAX_MEDIA)))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Posts have a title, comments a text, " +
                    "well formed shareables, within the limits");
        }

        Spaces.requireFiles(board, content.media(), "Files of a post are uploaded to the board first");

        return content;
    }

    /**
     * Creates a view representation of a board row for the specified viewer.
     *
     * @param row the row containing the board item data to convert
     * @param state the board state used to determine removal, pin, lock, and permission-related visibility
     * @param viewer the address of the peer viewing the item
     * @return the board item view for the specified row and viewer
     */
    private static BoardItemView view(Row row, BoardState state, PeerAddress viewer)
    {
        boolean removed = state.isRemoved(row.item().itemUuid());
        boolean visible = !row.deleted() && (!removed || SpaceRoles.has(state, viewer, SpacePermission.MODERATE));
        BoardContent content = !visible || row.content() == null ? null : Spaces.decode(row.content(), BoardContent.class);
        return new BoardItemView(row.item(), content, row.edit(), row.upvotes() - row.downvotes(), row.upvotes(), row.downvotes(), row.comments(),
                row.depth(), state.isPinned(row.item().itemUuid()), state.isLocked(row.item().itemUuid()), removed, row.deleted() && !row.withheld(), row.modseq(),
                row.withheld());
    }

    /**
     * Advances the modification sequence value for the specified board by the given count and
     * schedules a change notification after the database commit.
     *
     * @param board the address of the board whose modification sequence is updated
     * @param count the amount to add to the current modification sequence
     * @return the modification sequence value before it was advanced, or 0 if no current value exists
     */
    private static long nextModseq(BoardAddress board, int count)
    {
        long base = DatabaseConnection.count("SELECT modseq FROM boards WHERE address=?", board);
        setModseq(board, base + count);
        UpdateHub.changedAfterCommit(board.toString());
        return base;
    }

    /**
     * Returns the id that a board's child rows key on.
     *
     * @param board The board or its address.
     * @return The id, {@link SpaceIds#NONE} if there is no such board.
     */
    private static long id(Object board)
    {
        return SpaceIds.of(DatabaseTable.BOARDS, board);
    }

    /**
     * Stores a board's row if it has none.
     *
     * @param board The board.
     * @param type The board's type.
     * @return True if the row is new.
     */
    private static boolean insertBoard(BoardAddress board, BoardType type)
    {
        return DatabaseConnection.update("""
                INSERT IGNORE INTO boards (id, address, name, type, created)
                VALUES (NEXT VALUE FOR space_ids, ?, ?, ?, ?)
                """, board, board.name(), type.getName(), System.currentTimeMillis()) > 0;
    }

    /**
     * Stores a board's change position. Runs inside the board's lock.
     *
     * @param board The board.
     * @param modseq The position.
     */
    private static void setModseq(BoardAddress board, long modseq)
    {
        DatabaseConnection.update("UPDATE boards SET modseq=? WHERE address=?", modseq, board);
    }

    /**
     * Counts one post less on a board.
     *
     * @param board The board.
     */
    private static void uncountPost(BoardAddress board)
    {
        DatabaseConnection.update("UPDATE boards SET posts=GREATEST(0, posts-1) WHERE address=?", board);
    }

    /**
     * Maps a row of {@code boards} to what administrators see of it.
     *
     * @param resultSet The row.
     * @return The board.
     * @throws SQLException If reading fails.
     */
    private static ManagementSpaceInfo mapHosted(ResultSet resultSet) throws SQLException
    {
        String owner = resultSet.getString("owner");
        return new ManagementSpaceInfo(resultSet.getString("address"), false, owner == null ? null : PeerAddress.parse(owner), resultSet.getBoolean("listed"),
                resultSet.getLong("posts"), resultSet.getLong("bytes"), resultSet.getBoolean("withheld"), resultSet.getLong("created"));
    }

    /**
     * Retrieves the board item row for the specified board and item UUID.
     *
     * @param board the board address used to identify the board
     * @param itemUuid the UUID of the item to retrieve
     * @return the matching row, or null if no matching board item exists
     */
    private static Row getRow(BoardAddress board, UUID itemUuid)
    {
        return DatabaseConnection.queryOne("SELECT * FROM board_items WHERE board_id=? AND item_uuid=?", BoardManager::mapRow, id(board), itemUuid);
    }

    /**
     * Maps the current row of the specified result set to a {@code Row} instance.
     *
     * @param resultSet the result set positioned at the row to map
     * @return the mapped row containing decoded item data, content, edit data, hierarchy information, counters, and status flags
     * @throws SQLException if an error occurs while reading values from the result set
     */
    private static Row mapRow(ResultSet resultSet) throws SQLException
    {
        byte[] edit = resultSet.getBytes("edit");
        return new Row(Codec.decode(Encoding.MSGPACK, resultSet.getBytes("item"), BoardItem.class), resultSet.getBytes("content"),
                edit == null ? null : Codec.decode(Encoding.MSGPACK, edit, BoardItem.class), DatabaseConnection.uuid(resultSet, "root_uuid"), resultSet.getInt("depth"),
                resultSet.getLong("upvotes"), resultSet.getLong("downvotes"), resultSet.getLong("comments"), resultSet.getBoolean("deleted"),
                resultSet.getLong("modseq"), resultSet.getBoolean("withheld"));
    }

    /**
     * Queues notifications for a board item and registers the item's author as a watcher of the related post.
     * If the item is not associated with an existing post, only the watch registration is performed.
     * Notifications are sent to the parent author, post author, and post watchers when they are eligible to follow
     * the board state. Duplicate notifications are avoided, and notification failures are logged without being propagated.
     *
     * @param board the board address containing the item and related post
     * @param item the board item that triggered notification processing
     * @param content the optional content used to build the notification excerpt
     * @param parent the parent row of the item, used to determine reply or comment notification targets
     * @param post the post row associated with the item, or null when the item itself is not attached to an existing post
     */
    private static void notifyItem(BoardAddress board, BoardItem item, BoardContent content, Row parent, Row post)
    {
        try
        {
            UUID postUuid = post == null ? item.itemUuid() : post.item().itemUuid();
            watch(board, postUuid, item.author());
            BoardState state = require(board);
            String topic = board.thread(postUuid);
            String title = titleOf(board, post == null ? getRow(board, postUuid) : post);
            String text = content == null ? null : NotificationContent.excerpt(content.text());
            Hotlink link = Hotlink.item(board, postUuid);
            List<NotificationAction> actions = List.of(NotificationAction.open());
            List<PeerAddress> participants = List.of(item.author());
            Set<PeerAddress> notified = new HashSet<>();
            notified.add(item.author());

            if(post == null)
            {
                notifyMentions(board, state, item, content, notified, topic, title, text);
                return;
            }

            PeerAddress parentAuthor = parent.item().author();
            if(notified.add(parentAuthor) && mayFollow(state, parentAuthor) && !RelationshipManager.isBlocked(parentAuthor, item.author()))
            {
                boolean onPost = parent.item().type() == BoardItemType.POST;
                Notifications.notify(parentAuthor, participants, topic, onPost ? NotificationCategory.BOARD_COMMENT : NotificationCategory.BOARD_REPLY, title, text, link, actions, null);
            }

            PeerAddress postAuthor = post.item().author();
            if(notified.add(postAuthor) && mayFollow(state, postAuthor) && !RelationshipManager.isBlocked(postAuthor, item.author()))
            {
                Notifications.notify(postAuthor, participants, topic, NotificationCategory.BOARD_COMMENT, title, text, link, actions, null);
            }

            notifyMentions(board, state, item, content, notified, topic, title, text);
            List<PeerAddress> watchers = watchers(board, postUuid);
            Notifications.preloadMutes(watchers, topic);
            for(PeerAddress watcher : watchers)
            {
                if(notified.add(watcher) && mayFollow(state, watcher) && !RelationshipManager.isBlocked(watcher, item.author()))
                {
                    Notifications.notify(watcher, participants, topic, NotificationCategory.BOARD_COMMENT, title, text, link, actions, null);
                }
            }
        }
        catch(RuntimeException e)
        {
            log.warn("Failed to queue notifications for {}", board, e);
        }
    }

    /**
     * Notifies the accounts a post or comment names. Only those that hold a role on the board or already wrote there are
     * told, and only the first few, so nobody can use a board to reach strangers.
     *
     * @param notified The accounts already told about the item, which the ones told here join.
     */
    private static void notifyMentions(BoardAddress board, BoardState state, BoardItem item, BoardContent content, Set<PeerAddress> notified, String topic, String title, String text)
    {
        if(content == null || content.text() == null)
        {
            return;
        }

        Hotlink link = Hotlink.item(board, item.itemUuid());
        Markup.mentions(content.text(), TextFormat.RICH).stream().filter(account -> !account.isBot()).limit(MAX_MENTIONS).forEach(account ->
        {
            if(!notified.contains(account) && mayFollow(state, account) && (state.roleOf(account) != SpaceRole.VISITOR || hasWritten(board, account)) &&
                    !RelationshipManager.isBlocked(account, item.author()))
            {
                notified.add(account);
                Notifications.notify(account, List.of(item.author()), topic, NotificationCategory.BOARD_MENTION, title, text, link, List.of(NotificationAction.open()), null);
            }
        });
    }

    private static boolean hasWritten(BoardAddress board, PeerAddress account)
    {
        return DatabaseConnection.queryOne("SELECT 1 FROM board_items WHERE board_id=? AND author=? LIMIT 1", resultSet -> true, id(board), account) != null;
    }

    /**
     * Queues a notification for the target of a board entry when the entry represents
     * a user-visible board event, such as an invitation, role change, ownership
     * transfer, ban, mute, or moderation action on an item.
     *
     * @param board the address of the board associated with the entry
     * @param entry the board entry describing the event and its actor, target, type, role, item, or expiration details
     * @param state the current board state used to resolve display settings such as the board title
     */
    private static void notifyEntry(BoardAddress board, BoardEntry entry, BoardState state)
    {
        try
        {
            PeerAddress target = entry.target();
            if(target == null || target.equals(entry.actor()))
            {
                return;
            }

            String name = state.getSettings() == null ? board.toString() : state.getSettings().title();
            Hotlink boardLink = Hotlink.of(board);
            List<NotificationAction> open = List.of(NotificationAction.open());
            List<PeerAddress> actor = List.of(entry.actor());
            switch(entry.type())
            {
                case INVITE -> Notifications.notify(target, actor, board.topic(), NotificationCategory.BOARD_INVITED, name, null, boardLink, List.of(
                        NotificationAction.accept(NotificationCommand.BOARD_JOIN), NotificationAction.decline(NotificationCommand.BOARD_DECLINE), NotificationAction.open()),
                        NotificationDetails.role(entry.role()));
                case ROLE -> Notifications.notify(target, actor, board.topic(), NotificationCategory.BOARD_ROLE, name, null, boardLink, open, NotificationDetails.role(entry.role()));
                case TRANSFER -> Notifications.notify(target, actor, board.topic(), NotificationCategory.BOARD_TRANSFER, name, null, boardLink, open, null);
                case BAN -> Notifications.notify(target, actor, board.topic(), NotificationCategory.BOARD_BANNED, name, null, boardLink, open, NotificationDetails.until(entry.until()));
                case UNBAN -> Notifications.notify(target, actor, board.topic(), NotificationCategory.BOARD_UNBANNED, name, null, boardLink, open, null);
                case MUTE -> Notifications.notify(target, actor, board.topic(), NotificationCategory.BOARD_MUTED, name, null, boardLink, open, NotificationDetails.until(entry.until()));
                case UNMUTE -> Notifications.notify(target, actor, board.topic(), NotificationCategory.BOARD_UNMUTED, name, null, boardLink, open, null);
                case REMOVE_ITEM, RESTORE_ITEM ->
                {
                    Row row = getRow(board, entry.itemUuid());
                    if(row == null)
                    {
                        return;
                    }

                    UUID postUuid = row.root() == null ? row.item().itemUuid() : row.root();
                    Row post = row.root() == null ? row : getRow(board, postUuid);
                    boolean removed = entry.type() == BoardEntryType.REMOVE_ITEM;
                    Notifications.notify(target, actor, board.thread(postUuid), removed ? NotificationCategory.BOARD_REMOVED : NotificationCategory.BOARD_RESTORED,
                            post == null ? name : titleOf(board, post), null, Hotlink.item(board, postUuid), open,
                            new NotificationDetails(null, 0, row.item().type(), null));
                }
                default ->
                {
                }
            }
        }
        catch(RuntimeException e)
        {
            log.warn("Failed to queue a notification for {}", board, e);
        }
    }

    /**
     * Determines whether the specified account is allowed to follow the board represented by the given state.
     *
     * @param state the board state used to evaluate the account's role and participation
     * @param account the peer address of the account to evaluate
     * @return true if the account is not banned and participates in the board; false otherwise
     */
    private static boolean mayFollow(BoardState state, PeerAddress account)
    {
        return state.roleOf(account) != SpaceRole.BANNED && BoardRules.participates(state, account);
    }

    /**
     * Registers the specified peer address as a watcher for a post on the given board.
     * If the watcher entry already exists, the existing record is left unchanged.
     *
     * @param board the board containing the watched post
     * @param postUuid the unique identifier of the watched post
     * @param address the peer address to register as a watcher
     */
    private static void watch(BoardAddress board, UUID postUuid, PeerAddress address)
    {
        DatabaseConnection.update("INSERT IGNORE INTO board_watchers (board_id, post_uuid, address, since) VALUES (?, ?, ?, ?)", id(board), postUuid, address,
                System.currentTimeMillis());
    }

    /**
     * Retrieves the peer addresses watching the specified post on the specified board.
     *
     * @param board the board address used to identify the board
     * @param postUuid the UUID of the post whose watchers are retrieved
     * @return the list of peer addresses watching the specified post
     */
    private static List<PeerAddress> watchers(BoardAddress board, UUID postUuid)
    {
        return DatabaseConnection.query("SELECT address FROM board_watchers WHERE board_id=? AND post_uuid=? LIMIT 10000",
                resultSet -> PeerAddress.parse(resultSet.getString("address")), id(board), postUuid);
    }

    /**
     * Resolves the display title for a board from the content stored in the given post.
     *
     * @param board the board address used as the fallback title when the post content is unavailable, invalid, or does not contain a title
     * @param post the row containing the encoded board content to inspect
     * @return the title from the decoded board content, or the board address string if no title can be resolved
     */
    private static String titleOf(BoardAddress board, Row post)
    {
        try
        {
            BoardContent content = post.content() == null ? null : Spaces.decode(post.content(), BoardContent.class);
            return content == null || content.title() == null ? board.toString() : content.title();
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return board.toString();
        }
    }

    private record Row(BoardItem item, byte[] content, BoardItem edit, UUID root, int depth, long upvotes, long downvotes, long comments,
                       boolean deleted, long modseq, boolean withheld)
    {
    }
}
