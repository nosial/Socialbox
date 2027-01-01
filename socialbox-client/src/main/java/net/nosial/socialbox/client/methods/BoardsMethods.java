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

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.client.abstracts.AbstractSpaceMethods;
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.enums.notifications.NotificationCommand;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.VerificationException;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.classes.BoardRules;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.classes.PrivateBoardReplay;
import net.nosial.socialbox.client.classes.SpaceVouchers;
import net.nosial.socialbox.client.objects.boards.PrivateBoardView;
import net.nosial.socialbox.client.objects.boards.TimelineItem;
import net.nosial.socialbox.client.enums.InvitationStatus;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpacePropertyName;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardChanges;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardCursor;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardInfo;
import net.nosial.socialbox.objects.boards.BoardInvite;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardRecord;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.boards.BoardState;
import net.nosial.socialbox.objects.boards.BoardSubscription;
import net.nosial.socialbox.objects.boards.BoardVote;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import net.nosial.socialbox.objects.spaces.SpaceState;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.concurrent.ConcurrentHashMap;

public final class BoardsMethods extends AbstractSpaceMethods<BoardAddress, BoardRecord, BoardSubscription, PrivateBoardReplay>
{
    public static final String SUBSCRIPTIONS = FunctionSet.BOARDS.collection("subscriptions");

    private final Map<String, Long> cursors;
    private final Map<String, List<BoardItemView>> timeline;
    private final Map<String, Long> cleanups = new ConcurrentHashMap<>();
    private final Map<UUID, Long> threadChanges = new ConcurrentHashMap<>();
    private final Map<String, Long> pins = new ConcurrentHashMap<>();

    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public BoardsMethods(SocialboxClient client)
    {
        super(client, SUBSCRIPTIONS, BoardSubscription.class, BoardRecord.class);
        this.cursors = new ConcurrentHashMap<>();
        this.timeline = new ConcurrentHashMap<>();
    }

    /**
     * Returns what a board's origin says about it.
     *
     * @param board The board.
     * @return The information.
     */
    public BoardInfo resolve(BoardAddress board)
    {
        return this.origin(board).call(StandardMethod.BOARDS_RESOLVE, parameters("board", board), BoardInfo.class);
    }

    /**
     * Returns a board's state. Its whole log is fetched from the origin, every entry is checked against its actor's
     * account log and replayed with the shared rules, and the log is checked against the head this account pinned.
     *
     * @param board The board.
     * @return The state.
     * @throws SocialboxException With SPACE_LOG_INVALID if an entry is not genuine or the log was rewritten.
     */
    public BoardState getState(BoardAddress board)
    {
        BoardInfo info = this.resolve(board);
        BoardState state = info.type() == BoardType.PERSONAL ? BoardState.personal(board) : BoardState.empty(board, BoardType.COMMUNITY);
        BoardSubscription subscription = this.getSubscription(board);
        AccountLogHead pin = subscription == null ? null : subscription.logHead();
        SpaceVouchers vouchers = this.vouchers(board, () -> this.publicLogAfter(board, -1));
        long after = -1;
        while(true)
        {
            List<BoardEntry> page = this.publicLog(board, after);
            for(BoardEntry entry : page)
            {
                // Entries up to the pin are fixed by its hash, so an author whose account is gone since does not stop the log
                boolean pinned = pin != null && entry.seq() <= pin.seq();
                if(!pinned && !this.isGenuineIn(board, entry.actor(), entry.signer(), entry.time()) && !vouchers.covers(entry))
                {
                    throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "A log entry is not signed by a session of " + entry.actor());
                }

                state = state.apply(entry);
                if(pin != null && state.getSeq() == pin.seq() && !Arrays.equals(state.getHash(), pin.hash()))
                {
                    throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "The board's log was rewritten since this account saw it");
                }

                after = entry.seq();
            }

            if(page.isEmpty())
            {
                break;
            }
        }

        if(pin != null && state.getSeq() < pin.seq())
        {
            throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "The board's log is shorter than the one this account saw");
        }

        if(subscription != null && state.getHead() != null && (pin == null || state.getSeq() > pin.seq()))
        {
            this.putSubscription(new BoardSubscription(board, subscription.type(), subscription.added(), state.getHead(), null, null, null));
        }

        return state;
    }

    @Override
    protected List<BoardEntry> publicLog(BoardAddress board, long after)
    {
        return List.of(this.origin(board).call(StandardMethod.BOARDS_GET_LOG, parameters("board", board, "after", after), BoardEntry[].class));
    }

    @Override
    protected BoardState publicState(BoardAddress board)
    {
        return this.getState(board);
    }

    @Override
    protected List<BoardAddress> knownSpaces()
    {
        // The account has its personal board without following it
        return Stream.concat(super.knownSpaces().stream(), Stream.of(BoardAddress.personal(this.self()))).distinct().toList();
    }

    /**
     * Lists a board's posts.
     *
     * @param board The board.
     * @param sort The order.
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<BoardItemView> listPosts(BoardAddress board, BoardSort sort, int page)
    {
        return this.genuine(board, this.origin(board).call(StandardMethod.BOARDS_LIST_POSTS, parameters("board", board, "sort", sort, "page", page), new TypeReference<Page<BoardItemView>>() {}));
    }

    /**
     * Returns the comments of a post, oldest first.
     *
     * @param board The board.
     * @param post The post.
     * @return The comments.
     */
    public List<BoardItemView> listComments(BoardAddress board, UUID post)
    {
        List<BoardItemView> comments = new ArrayList<>();
        long after = 0;
        UUID last = null;
        Set<UUID> seen = new HashSet<>();
        while(true)
        {
            List<BoardItemView> page = List.of(this.origin(board).call(StandardMethod.BOARDS_LIST_COMMENTS, parameters("board", board, "post_uuid", post, "after", after, "after_uuid", last), BoardItemView[].class));
            comments.addAll(this.genuine(board, page));
            // A page that ends on a comment seen before would loop, so an origin cannot keep this client asking
            if(page.isEmpty() || !seen.add(page.getLast().item().itemUuid()))
            {
                return comments;
            }

            after = page.getLast().item().time();
            last = page.getLast().item().itemUuid();
        }
    }

    /**
     * Returns items of a public or personal board by id.
     *
     * @param board The board.
     * @param itemUuids The items.
     * @return The items found.
     */
    public List<BoardItemView> getItems(BoardAddress board, List<UUID> itemUuids)
    {
        return this.genuine(board, List.of(this.origin(board).call(StandardMethod.BOARDS_GET_ITEMS, parameters("board", board, "item_uuids", itemUuids), BoardItemView[].class)));
    }

    /**
     * Returns this account's votes on items.
     *
     * @param board The board.
     * @param itemUuids The items.
     * @return The votes.
     */
    public List<BoardVote> getMyVotes(BoardAddress board, List<UUID> itemUuids)
    {
        return List.of(this.origin(board).call(StandardMethod.BOARDS_GET_MY_VOTES, parameters("board", board, "item_uuids", itemUuids), BoardVote[].class));
    }

    /**
     * Lists a server's listed community boards.
     *
     * @param domain The server's domain.
     * @param query Text the name or title contains, may be null.
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<BoardInfo> listDirectory(String domain, String query, int page)
    {
        return this.client.forDomain(domain).call(StandardMethod.BOARDS_LIST_DIRECTORY, parameters("query", query, "page", page), new TypeReference<>() {});
    }

    /**
     * Returns what changed on a public or personal board after a change position ({@code modseq}, the board's update stream
     * position). The changes are log entries, and items new or changed (edited, deleted, voted on), oldest change first.
     *
     * @param board The board.
     * @param after The change position after which to read, 0 for everything.
     * @return The changes; {@code cursor} is where to continue, {@code more} whether more wait.
     */
    public BoardChanges listChanges(BoardAddress board, long after)
    {
        List<BoardChanges> changes = List.of(this.origin(board).call(StandardMethod.BOARDS_LIST_CHANGES, parameters("cursors",
                List.of(new BoardCursor(board, after))), BoardChanges[].class));
        BoardChanges found = changes.stream().filter(change -> board.equals(change.board())).findFirst().orElse(null);
        return found == null ? new BoardChanges(board, List.of(), List.of(), after, false) : new BoardChanges(board, found.entries(),
                this.genuine(board, found.items()), found.cursor(), found.more());
    }

    /**
     * Keeps the items of a board that verify, so an origin cannot pass off forged or altered items.
     */
    private List<BoardItemView> genuine(BoardAddress board, List<BoardItemView> views)
    {
        return views.stream().filter(view -> view != null && view.item() != null && board.equals(view.item().board())).map(this::labelled).filter(Objects::nonNull).toList();
    }

    /**
     * Labels an item with what is known of its author.
     *
     * @param view The item as served.
     * @return The labelled item, null if it is forged, altered or misplaced.
     */
    private BoardItemView labelled(BoardItemView view)
    {
        AuthorStatus status = this.statusOf(view);
        return status == null ? null : view.withAuthor(status);
    }

    /**
     * Keeps the items of a page that verify.
     */
    private Page<BoardItemView> genuine(BoardAddress board, Page<BoardItemView> page)
    {
        return page == null ? null : new Page<>(this.genuine(board, page.items()), page.page(), page.more());
    }

    /**
     * Checks a post or comment. It must be signed by its author's session (by the author's account log, or by the board's
     * standings once the account is gone), with the content it claims, and any edit must be signed by the same author.
     *
     * @param view The item.
     * @return True if genuine.
     */
    public boolean verify(BoardItemView view)
    {
        AuthorStatus status = this.statusOf(view);
        return status != null && status.isProven();
    }

    /**
     * Returns what is known of the author of a post or comment, going by the item and the edit or deletion shown with it. An
     * edit the author is not shown to have made leaves the whole item unproven, since only its content is served.
     *
     * @param view The item as served.
     * @return The status, null if it is forged, altered or misplaced.
     */
    private AuthorStatus statusOf(BoardItemView view)
    {
        BoardItem item = view.item();
        BoardItem edit = view.edit();
        boolean deleted = view.deleted() && !view.withheld();
        if(!item.verifySignature() || (deleted && edit == null))
        {
            return null;
        }

        boolean shown = !deleted && view.content() != null;
        BoardItem source = edit == null ? item : edit;
        if((shown && (!view.content().media().stream().allMatch(file -> file.isAt(item.board())) || !source.matches(BoardItem.encode(view.content())))) ||
                ((deleted || shown) && edit != null && (edit.type() != (deleted ? BoardItemType.DELETE : BoardItemType.EDIT) ||
                        !item.itemUuid().equals(edit.parentUuid()) || !item.board().equals(edit.board()) || !item.author().equals(edit.author()) ||
                        !edit.verifySignature())))
        {
            return null;
        }

        AuthorStatus status = this.authorIn(item.board(), item.author(), item.signer(), item.time(), List.of());
        status = status == null || edit == null || !(deleted || shown) ? status :
                AuthorStatus.weaker(status, this.authorIn(item.board(), edit.author(), edit.signer(), edit.time(), List.of()));
        return shown ? this.witnessed(item.board(), status, view.content().logHead()) : status;
    }

    /**
     * Creates a community board on this account's server, owned by this account.
     *
     * @param name The board's name (free among this server's accounts and boards).
     * @param settings The settings.
     * @return The board's information.
     */
    public BoardInfo create(String name, BoardSettings settings)
    {
        return this.create(new BoardAddress(name, this.client.getDomain()), settings);
    }

    /**
     * Creates a community board on any server that hosts boards for this account, either its own or a board server that
     * lets accounts of other domains create boards.
     *
     * @param board The board (its name free on its server).
     * @param settings The settings.
     * @return The board's information.
     */
    public BoardInfo create(BoardAddress board, BoardSettings settings)
    {
        this.requireNotBot();
        SocialboxClient origin = this.originForCreate(board, ServerProperty.BOARDS_REMOTE_CREATE);
        BoardEntry entry = BoardEntry.create(board, null, BoardEntryType.CREATE, this.self(), null, null, null, settings, null, this.session());
        BoardInfo info = origin.call(StandardMethod.BOARDS_CREATE, parameters("entry", entry), BoardInfo.class);
        this.follow(info);
        return info;
    }

    /**
     * Appends an entry to a public or personal board's log, signed by this session.
     *
     * @param board The board.
     * @param type The type.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param item The item acted on, may be null.
     * @return The board's information afterwards.
     */
    public BoardInfo append(BoardAddress board, BoardEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, BoardSettings settings, UUID item)
    {
        return this.append(board, type, target, role, permissions, settings, item, 0);
    }

    /**
     * Appends an entry that may end (a ban or mute until a time) to a public or personal board's log.
     *
     * @param board The board.
     * @param type The type.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param item The item acted on, may be null.
     * @param until When a ban or mute ends (ms), 0 for never.
     * @return The board's information afterwards.
     */
    public BoardInfo append(BoardAddress board, BoardEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, BoardSettings settings, UUID item, long until)
    {
        return this.append(board, type, target, role, permissions, settings, item, until, null);
    }

    /**
     * Appends an entry that may end (a ban or mute until a time) to a public or personal board's log, with a picture.
     *
     * @param board The board.
     * @param type The type.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param item The item acted on, may be null.
     * @param until When a ban or mute ends (ms), 0 for never.
     * @param picture A prepared picture, which is a bare JPEG XL codestream within the origin's limits, may be null.
     * @return The board's information afterwards.
     */
    private BoardInfo append(BoardAddress board, BoardEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, BoardSettings settings, UUID item, long until, byte[] picture)
    {
        BoardState state = this.getState(board);
        BoardEntry entry = BoardEntry.create(board, state.getSeq() < 0 ? null : state, type, this.self(), target, role, permissions, settings, item, until, this.session());
        return this.origin(board).call(StandardMethod.BOARDS_APPEND, parameters("board", board, "entries", List.of(entry), "picture", picture), BoardInfo.class);
    }

    /**
     * Changes a board's settings (the owner, and administrators allowed to).
     *
     * @param board The board.
     * @param settings The settings.
     * @return The board's information.
     */
    public BoardInfo setSettings(BoardAddress board, BoardSettings settings)
    {
        return this.append(board, BoardEntryType.SETTINGS, null, null, null, settings, null);
    }

    /**
     * Sets one property of a board, such as its topic, as the owner or an administrator allowed to change the settings.
     *
     * @param board The board.
     * @param name The property.
     * @param value The value, null to remove it. The title cannot be removed.
     */
    public void setProperty(BoardAddress board, SpacePropertyName name, String value)
    {
        BoardSettings settings = (board.isPrivate() ? this.privateState(board) : this.getState(board)).getSettings();
        this.applySettings(board, settings.withProperty(name, value));
    }

    /**
     * Sets a board's display picture, as the owner or an administrator allowed to change the settings. The image is
     * checked against the origin's rules and sent with the settings that name it. A public board's origin checks and
     * decodes it before it accepts the settings. A private board's is sealed, and its members check it.
     *
     * @param board The board.
     * @param image A prepared picture, which is a bare JPEG XL codestream within the origin's limits.
     * @return The picture.
     */
    public Picture setPicture(BoardAddress board, Path image)
    {
        SocialboxClient origin = board.isPrivate() ? this.privateSession(board).getClient() : this.origin(board);
        byte[] bytes = PicturesMethods.requireValid(image);
        BoardSettings settings = (board.isPrivate() ? this.privateState(board) : this.getState(board)).getSettings();
        if(board.isPrivate())
        {
            Picture picture = this.putPrivatePicture(board, settings.cleanup(), bytes);
            this.applySettings(board, settings.withPicture(picture));
            return picture;
        }

        Picture picture = Pictures.describe(bytes, null);
        this.append(board, BoardEntryType.SETTINGS, null, null, null, settings.withPicture(picture), null, 0, bytes);
        return picture;
    }

    /**
     * Removes a board's display picture.
     *
     * @param board The board.
     */
    public void deletePicture(BoardAddress board)
    {
        BoardSettings settings = (board.isPrivate() ? this.readPrivate(board).state() : this.getState(board)).getSettings();
        if(settings.picture() != null)
        {
            this.applySettings(board, settings.withPicture(null));
        }
    }

    /**
     * Applies settings to a board, either by appending them to its log or by sealing them for its members to replay.
     *
     * @param board The board.
     * @param settings The settings.
     */
    private void applySettings(BoardAddress board, BoardSettings settings)
    {
        if(board.isPrivate())
        {
            this.appendPrivate(board, BoardEntryType.SETTINGS, null, null, null, settings, null);
        }
        else
        {
            this.setSettings(board, settings);
        }
    }

    /**
     * Invites an account to administer a public or personal board with permissions (at most those this account may
     * grant; never PROMOTE unless this account is the owner). Accepting the invitation (its {@code join}) applies them
     * at once. Public boards have no members, so this is their only invitation.
     *
     * @param board The board.
     * @param account The account.
     * @param permissions The administrator permissions.
     * @return The board's information.
     */
    public BoardInfo invite(BoardAddress board, PeerAddress account, List<SpacePermission> permissions)
    {
        return this.append(board, BoardEntryType.INVITE, account, SpaceRole.ADMIN, permissions, null, null);
    }

    /**
     * Deletes a board this account owns. Nothing more is written to it, and its origin removes its posts and files. A
     * private board's origin is told with the owner key, after the sealed entry every member replays.
     *
     * @param board The board.
     */
    public void deleteBoard(BoardAddress board)
    {
        if(board.isPrivate())
        {
            this.appendPrivate(board, BoardEntryType.DELETE, null, null, null, null, null);
            this.privateSession(board).delete();
            return;
        }

        this.append(board, BoardEntryType.DELETE, null, null, null, null, null);
    }

    /**
     * Accepts an invitation to administer a public or personal board, which applies the role and permissions it
     * offers. Nobody else joins a public board, and {@link #subscribe} follows one on this user's devices only.
     *
     * @param board The board.
     * @return The board's information.
     */
    public BoardInfo join(BoardAddress board)
    {
        BoardInfo info = this.append(board, BoardEntryType.JOIN, null, null, null, null, null);
        this.follow(info);
        return info;
    }

    /**
     * Follows a board, which is what subscribing does on this account's devices. This is done when joining a board, and
     * when creating one.
     *
     * @param info The board's information.
     */
    private void follow(BoardInfo info)
    {
        if(this.getSubscription(info.board()) == null)
        {
            this.putSubscription(new BoardSubscription(info.board(), info.type(), System.currentTimeMillis(), info.logHead(), null, null, null));
        }
    }

    /**
     * Declines an invitation to a board.
     *
     * @param board The board.
     * @return The board's information.
     */
    public BoardInfo decline(BoardAddress board)
    {
        return this.append(board, BoardEntryType.DECLINE, null, null, null, null, null);
    }

    /**
     * Applies an action on an account (INVITE, WITHDRAW, BAN, UNBAN) or an item (REMOVE_ITEM, RESTORE_ITEM, PIN,
     * UNPIN, LOCK, UNLOCK), or leaves (LEAVE). An item action names the item's author, as the rules require; it is
     * looked up when not given.
     *
     * @param board The board.
     * @param type The action.
     * @param account The account, for account actions (the item's author for item actions, may be null).
     * @param item The item, for item actions.
     * @return The board's information.
     */
    public BoardInfo act(BoardAddress board, BoardEntryType type, PeerAddress account, UUID item)
    {
        if(BoardRules.actsOnItem(type) && account == null)
        {
            account = this.getItems(board, List.of(item)).stream().findFirst().map(view -> view.item().author()).orElseThrow(() ->
                    new SocialboxException(StandardError.NOT_FOUND, "No such item"));
        }

        return this.append(board, type, account, null, null, null, item);
    }

    /**
     * Lists the posts and comments of a public or personal board that carry files, newest first.
     *
     * @param board The board.
     * @param page The page, from 1.
     * @return The posts and comments.
     */
    public Page<BoardItemView> listFiles(BoardAddress board, int page)
    {
        return this.genuine(board, this.origin(board).call(StandardMethod.BOARDS_LIST_FILES, parameters("board", board, "page", page),
                new TypeReference<Page<BoardItemView>>() {})
        );
    }

    /**
     * Registers what boards do with the actions of their notifications, which is joining or declining the board an
     * invitation names.
     *
     * @param notifications The notifications.
     */
    public void registerCommands(NotificationsMethods notifications)
    {
        notifications.registerCommand(NotificationCommand.BOARD_JOIN.getName(), entry -> this.join(this.linked(entry, BoardAddress.class)));
        notifications.registerCommand(NotificationCommand.BOARD_DECLINE.getName(), entry -> this.decline(this.linked(entry, BoardAddress.class)));
    }

    /**
     * Posts on a public or personal board, uploading its files into the board's container on its origin first.
     *
     * @param board The board.
     * @param title The title.
     * @param text The text, may be null.
     * @param media Files to attach.
     * @return The post as served.
     */
    public BoardItemView post(BoardAddress board, String title, String text, List<Path> media)
    {
        BoardContent content = BoardContent.of(title, text, this.uploadMedia(board, media));
        return this.submit(board, BoardItemType.POST, null, null, content);
    }

    /**
     * Posts prepared content on a public or personal board, for example as a bot speaking for an alias (files already
     * in the board's container).
     *
     * @param board The board.
     * @param content The content, with a title.
     * @return The post as served.
     */
    public BoardItemView post(BoardAddress board, BoardContent content)
    {
        return this.submit(board, BoardItemType.POST, null, null, content);
    }

    /**
     * Comments on a post or answers a comment.
     *
     * @param board The board.
     * @param parent The post or comment answered.
     * @param text The text.
     * @return The comment as served.
     */
    public BoardItemView comment(BoardAddress board, BoardItemView parent, String text)
    {
        BoardContent content = BoardContent.of(null, text, null);
        UUID root = parent.item().rootUuid() == null ? parent.item().itemUuid() : parent.item().rootUuid();
        return this.submit(board, BoardItemType.COMMENT, parent.item().itemUuid(), root, content);
    }

    /**
     * Replaces the content of this account's post or comment.
     *
     * @param board The board.
     * @param target The item.
     * @param content The new content (a post keeps a title).
     * @return The item as served.
     */
    public BoardItemView edit(BoardAddress board, BoardItemView target, BoardContent content)
    {
        UUID root = target.item().rootUuid() == null ? target.item().itemUuid() : target.item().rootUuid();
        return this.submit(board, BoardItemType.EDIT, target.item().itemUuid(), root, content);
    }

    /**
     * Deletes this account's post or comment.
     *
     * @param board The board.
     * @param target The item.
     * @return The item as served.
     */
    public BoardItemView deleteItem(BoardAddress board, BoardItemView target)
    {
        UUID root = target.item().rootUuid() == null ? target.item().itemUuid() : target.item().rootUuid();
        return this.submit(board, BoardItemType.DELETE, target.item().itemUuid(), root, null);
    }

    /**
     * Votes on an item with 1 for up, -1 for down, or 0 to withdraw.
     *
     * @param board The board.
     * @param itemUuid The item.
     * @param value The vote.
     * @return The item with its new counts.
     */
    public BoardItemView vote(BoardAddress board, UUID itemUuid, int value)
    {
        BoardVote vote = BoardVote.create(board, itemUuid, this.self(), value, this.session());
        return this.origin(board).call(StandardMethod.BOARDS_VOTE, parameters("board", board, "vote", vote), BoardItemView.class);
    }

    /**
     * Signs an item and submits it with its content to the origin.
     */
    private BoardItemView submit(BoardAddress board, BoardItemType type, UUID parent, UUID root, BoardContent typed)
    {
        return this.sendWithHead(board, head ->
        {
            BoardContent content = typed == null ? null : typed.withLogHead(head);
            return this.origin(board).call(StandardMethod.BOARDS_SEND, parameters("board", board, "item", BoardItem.create(board, type, parent, root,
                    this.self(), content, this.session()), "content", content == null ? null : Capnp.encode(content)), BoardItemView.class);
        });
    }

    /**
     * Turns the board's server's notifications about a post's discussion on or off for this account. Taking part
     * in a discussion (posting, commenting) turns them on unless they were turned off.
     *
     * @param board The board (public or personal; private boards send no notifications).
     * @param postUuid The post.
     * @param on Whether to be notified.
     */
    public void setNotifications(BoardAddress board, UUID postUuid, boolean on)
    {
        UUID threadUuid = NotificationsMethods.threadUuid(board.domain(), board.thread(postUuid));
        this.client.notifications().mute(board.domain(), List.of(threadUuid), !on);
        this.client.inbox().setThreadMuted(threadUuid, PeerAddress.host(board.domain()), !on);
    }

    /**
     * Returns whether this account is notified about a post's discussion (unless it never took part in it).
     *
     * @param board The board.
     * @param postUuid The post.
     * @return False if this account turned them off.
     */
    public boolean notificationsOn(BoardAddress board, UUID postUuid)
    {
        return !this.client.inbox().isThreadMuted(NotificationsMethods.threadUuid(board.domain(), board.thread(postUuid)), PeerAddress.host(board.domain()));
    }

    /**
     * Follows a public or personal board, pinning its log's head.
     *
     * @param board The board.
     * @return The subscription.
     */
    public BoardSubscription subscribe(BoardAddress board)
    {
        if(board.isPrivate())
        {
            throw new IllegalArgumentException("Private boards are followed by accepting an invitation");
        }

        BoardState state = this.getState(board);
        BoardSubscription subscription = new BoardSubscription(board, state.getType(), System.currentTimeMillis(), state.getHead(), null, null, null);
        this.putSubscription(subscription);
        return subscription;
    }

    /**
     * Stops following a board (and, for a private board, forgets its secrets on every device).
     *
     * @param board The board.
     * @return True if it was followed.
     */
    public boolean unsubscribe(BoardAddress board)
    {
        this.timeline.remove(board.toString());
        this.cursors.remove(board.toString());
        return this.forget(board);
    }

    /**
     * Returns the combined timeline of the followed boards, newest first. Public boards are brought up to date with
     * one boardsListChanges call per origin server; private boards through their own sessions.
     *
     * @param limit The most posts.
     * @return The posts.
     */
    public List<TimelineItem> getTimeline(int limit)
    {
        Map<String, List<BoardSubscription>> byOrigin = new LinkedHashMap<>();
        List<BoardSubscription> privateBoards = new ArrayList<>();
        for(BoardSubscription subscription : this.listSubscriptions())
        {
            if(subscription.type() == BoardType.PRIVATE)
            {
                privateBoards.add(subscription);
            }
            else
            {
                byOrigin.computeIfAbsent(subscription.board().domain(), domain -> new ArrayList<>()).add(subscription);
            }
        }

        for(List<BoardSubscription> boards : byOrigin.values())
        {
            try
            {
                this.refresh(boards);
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                // An origin that cannot be reached right now leaves its boards as they were read last
            }
        }

        for(BoardSubscription subscription : privateBoards)
        {
            try
            {
                PrivateBoardView view = this.readPrivate(subscription.board());
                this.timeline.put(subscription.board().toString(), view.items());
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                // A board that cannot be reached right now is left out of this timeline
            }
        }

        List<TimelineItem> items = new ArrayList<>();
        this.timeline.forEach((address, views) ->
        {
            BoardAddress board = BoardAddress.parse(address);
            // Items of public boards are kept as served and checked here, so an author who could not be reached is asked for again
            views.stream().filter(view -> view.item().type() == BoardItemType.POST && !view.deleted()).map(view -> board.isPrivate() ? view : this.labelled(view))
                    .filter(Objects::nonNull).forEach(view -> items.add(new TimelineItem(board, view, view.author().isProven())));
        });
        items.sort(Comparator.comparingLong((TimelineItem item) -> item.view().item().time()).reversed());
        return items.size() > limit ? items.subList(0, limit) : items;
    }

    /**
     * Refreshes the local timeline and cursor state for the specified board subscriptions.
     *
     * @param boards the board subscriptions to refresh
     */
    private void refresh(List<BoardSubscription> boards)
    {
        BoardAddress first = boards.getFirst().board();
        List<BoardCursor> cursors = boards.stream().map(subscription -> new BoardCursor(subscription.board(),
                this.cursors.getOrDefault(subscription.board().toString(), 0L))).toList();
        Set<String> asked = boards.stream().map(subscription -> subscription.board().toString()).collect(Collectors.toSet());
        boolean more = true;
        while(more)
        {
            more = false;
            List<BoardChanges> changes = List.of(this.origin(first).call(StandardMethod.BOARDS_LIST_CHANGES, parameters("cursors", cursors),
                    BoardChanges[].class));
            List<BoardCursor> next = new ArrayList<>();
            for(BoardChanges change : changes)
            {
                if(change == null || change.board() == null || !asked.contains(change.board().toString()))
                {
                    // An origin speaks only for the boards it was asked for
                    continue;
                }

                String key = change.board().toString();
                List<BoardItemView> items = change.items().stream().filter(view -> view != null && view.item() != null && change.board().equals(view.item().board())).toList();
                Map<String, BoardItemView> known = new LinkedHashMap<>();
                this.timeline.getOrDefault(key, List.of()).forEach(view -> known.put(String.valueOf(view.item().itemUuid()), view));
                items.forEach(view -> known.put(String.valueOf(view.item().itemUuid()), view));
                long now = System.currentTimeMillis();
                items.forEach(view -> this.threadChanges.put(threadOf(view), now));
                change.entries().stream().filter(entry -> entry.settings() != null).forEach(entry -> this.cleanups.put(key, entry.settings().cleanup()));
                this.dropCleaned(key, known, now);
                this.timeline.put(key, List.copyOf(known.values()));
                long before = this.cursors.getOrDefault(key, 0L);
                this.cursors.put(key, change.cursor());
                // An origin that says there is more without moving the cursor is not asked again, so it cannot loop this client
                if(change.more() && change.cursor() > before)
                {
                    next.add(new BoardCursor(change.board(), change.cursor()));
                    more = true;
                }
            }

            cursors = next;
        }
    }

    /**
     * Returns the thread of a post or comment, which is its root post's id.
     *
     * @param view The item.
     * @return The thread.
     */
    private static UUID threadOf(BoardItemView view)
    {
        return view.item().rootUuid() == null ? view.item().itemUuid() : view.item().rootUuid();
    }

    /**
     * Drops posts and comments that have been deleted or not edited for longer than the board's cleanup time, unless
     * they are pinned.
     *
     * @param board The board.
     * @param known The items known to this client.
     * @param now The current time (ms).
     */
    private void dropCleaned(String board, Map<String, BoardItemView> known, long now)
    {
        long cleanup = this.cleanups.getOrDefault(board, 0L);
        if(cleanup <= 0)
        {
            return;
        }

        Set<UUID> gone = new HashSet<>();
        known.values().forEach(view ->
        {
            UUID thread = threadOf(view);
            BoardItemView post = known.get(String.valueOf(thread));
            if((post == null || !post.pinned()) && now - this.threadChanges.getOrDefault(thread, now) > cleanup)
            {
                gone.add(thread);
            }
        });
        known.values().removeIf(view -> gone.contains(threadOf(view)));
        gone.forEach(this.threadChanges::remove);
    }

    /**
     * Creates a private board on a server, owned by this account. Its name derives from its first keys; the server
     * learns neither who created it nor anything it will hold.
     *
     * @param domain The origin's domain.
     * @param settings The settings (sealed; only members read them).
     * @return The board.
     */
    public BoardAddress createPrivate(String domain, BoardSettings settings)
    {
        this.requireNotBot();
        requireNoPicture(settings);
        this.requirePrivateSpaces(domain);
        byte[] nonce = Cryptography.randomBytes(SpaceCryptography.NONCE_LENGTH);
        SpaceSecrets secrets = new SpaceSecrets(1, SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret());
        TypedKey access = SpaceCryptography.accessKey(SpaceType.BOARD, nonce, 1, secrets.member()).publicKey();
        TypedKey admin = SpaceCryptography.adminKey(SpaceType.BOARD, nonce, 1, secrets.admin()).publicKey();
        byte[] ownerSecret = SpaceCryptography.generateSecret();
        TypedKey owner = SpaceCryptography.ownerKey(SpaceType.BOARD, nonce, ownerSecret).publicKey();
        BoardAddress board = new BoardAddress(SpaceCryptography.name(SpaceType.BOARD, domain, nonce, access, admin), domain);
        PrivateSpaceSession<BoardRecord> session = new PrivateSpaceSession<>(this.client, board, nonce, List.of(secrets), ownerSecret, BoardRecord.class, AbstractSpaceMethods::classOf);
        session.create(owner);
        session.setPolicy(settings.cleanup(), null, null);
        this.privateSessions.put(board.toString(), session);

        BoardEntry create = BoardEntry.create(board, null, BoardEntryType.CREATE, this.self(), null, null, null, settings, null, 0,
                SpaceCryptography.epochKeys(1, access, admin), this.session());
        Standing standing = this.client.getOwnStanding();
        session.put(List.of(new BoardRecord(create, null, null, null, standing, this.passBeside(board, standing), null)));
        this.putSubscription(new BoardSubscription(board, BoardType.PRIVATE, System.currentTimeMillis(), BoardState.empty(board, BoardType.PRIVATE)
                .apply(create).getHead(), nonce, List.of(secrets), ownerSecret));
        return board;
    }

    /**
     * Reads a private board. It fetches and opens its records, checks every signature against its author's account log,
     * replays the log with the shared rules, and keeps the posts, comments and votes the rules allow.
     *
     * @param board The board.
     * @return The board as its members see it.
     */
    public PrivateBoardView readPrivate(BoardAddress board)
    {
        return this.replayPrivate(board, true);
    }

    /**
     * Brings a private board's replay up to date (only the records since the last read, as a replay from the start
     * would decide them) and returns the board, with its items if asked.
     */
    private PrivateBoardView replayPrivate(BoardAddress board, boolean items)
    {
        PrivateSpaceSession<BoardRecord> session = this.privateSession(board);
        synchronized(session)
        {
            BoardSubscription subscription = this.getSubscription(board);
            AccountLogHead pin = subscription == null ? null : subscription.logHead();
            this.pins.put(board.toString(), pin == null ? -1L : pin.seq());
            PrivateBoardReplay replay;
            synchronized(this.replays)
            {
                replay = this.replays.computeIfAbsent(board.toString(), key -> new PrivateBoardReplay(board, this.signers(board),
                        () -> this.pins.getOrDefault(key, -1L)));
            }

            replay.update(session);
            BoardState state = replay.getState();
            if(!session.isOffline())
            {
                // This device may have received less than another one that moved the pin
                requirePinned(replay, pin, state.getSeq());
            }

            this.settle(board, session, state);
            this.movePin(board, pin, state.getHead());

            return new PrivateBoardView(state, items ? replay.views() : List.of());
        }
    }

    @Override
    protected PrivateBoardReplay replayOf(BoardAddress board)
    {
        synchronized(this.replays)
        {
            return this.replays.get(board.toString());
        }
    }

    @Override
    protected BoardState privateState(BoardAddress board)
    {
        return this.replayPrivate(board, false).state();
    }

    /**
     * Appends a sealed log entry to a private board, signed by this session; the rules are checked here first, as
     * every member will check them.
     *
     * @param board The board.
     * @param type The type.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param item The item acted on, may be null.
     * @return The board's state afterwards.
     */
    public BoardState appendPrivate(BoardAddress board, BoardEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, BoardSettings settings, UUID item)
    {
        return this.appendPrivate(board, type, target, role, permissions, settings, item, 0);
    }

    /**
     * Appends a sealed log entry that may end (a ban or mute until a time) to a private board.
     *
     * @param board The board.
     * @param type The type.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param item The item acted on, may be null.
     * @param until When a ban or mute ends (ms), 0 for never.
     * @return The board's state afterwards.
     */
    public BoardState appendPrivate(BoardAddress board, BoardEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions,
                                    BoardSettings settings, UUID item, long until)
    {
        return this.appendPrivate(board, type, target, role, permissions, settings, item, until, null);
    }

    /**
     * Appends a sealed log entry that may end (a ban or mute until a time) to a private board, with a secret for the
     * target account to read it.
     *
     * @param board The board.
     * @param type The type.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param item The item acted on, may be null.
     * @param until When a ban or mute ends (ms), 0 for never.
     * @param secret A secret for the target to read this entry, may be null.
     * @return The board's state afterwards.
     */
    private BoardState appendPrivate(BoardAddress board, BoardEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions,
                                     BoardSettings settings, UUID item, long until, byte[] secret)
    {
        PrivateBoardView view = this.readPrivate(board);
        BoardState state = view.state();
        if(BoardRules.actsOnItem(type) && target == null && item != null)
        {
            target = view.items().stream().filter(existing -> existing.item().itemUuid().equals(item)).findFirst().map(existing ->
                    existing.item().author()).orElseThrow(() -> new SocialboxException(StandardError.NOT_FOUND, "No such item"));
        }

        PrivateSpaceSession<BoardRecord> session = this.privateSession(board);
        BoardEntry entry = BoardEntry.create(board, state, type, this.self(), target, role, permissions, settings, item, until, null, this.session());
        BoardState next = state.apply(entry);
        BoardItemView pinned = type != BoardEntryType.PIN || item == null ? null : view.items().stream().filter(existing ->
                existing.item().itemUuid().equals(item) && existing.edit() == null && existing.content() != null).findFirst().orElse(null);
        Standing standing = this.client.getOwnStanding();
        SpaceSecrets secrets = session.current();
        UUID recordUuid = Uuids.generate();
        session.put(secrets, recordUuid, new BoardRecord(entry, pinned == null ? null : pinned.item(), pinned == null ? null : pinned.content(),
                null, standing, this.passBeside(board, standing), this.sealBeside(board, state, secrets.epoch(), recordUuid, target, secret)));
        if(type == BoardEntryType.SETTINGS && settings != null)
        {
            this.privateSession(board).setPolicy(settings.cleanup(), settings.picture(), null);
        }

        this.pinPrivate(board, next);
        return next;
    }

    /**
     * Posts on a private board; its files are sealed under their own keys in the board's container.
     *
     * @param board The board.
     * @param title The title.
     * @param text The text, may be null.
     * @param media Files to attach.
     * @return The signed post.
     */
    public BoardItem postPrivate(BoardAddress board, String title, String text, List<Path> media)
    {
        PrivateSpaceSession<BoardRecord> session = this.privateSession(board);
        BoardContent content = BoardContent.of(title, text, this.uploadMedia(board, media));
        return this.putPrivateItem(board, BoardItemType.POST, null, null, content);
    }

    /**
     * Comments on a private board's post or comment.
     *
     * @param board The board.
     * @param parent The item answered.
     * @param text The text.
     * @return The signed comment.
     */
    public BoardItem commentPrivate(BoardAddress board, BoardItemView parent, String text)
    {
        BoardContent content = BoardContent.of(null, text, null);
        UUID root = parent.item().rootUuid() == null ? parent.item().itemUuid() : parent.item().rootUuid();
        return this.putPrivateItem(board, BoardItemType.COMMENT, parent.item().itemUuid(), root, content);
    }

    /**
     * Replaces the content of this account's post or comment on a private board.
     *
     * @param board The board.
     * @param target The item.
     * @param content The new content (a post keeps a title).
     * @return The signed edit.
     */
    public BoardItem editPrivate(BoardAddress board, BoardItemView target, BoardContent content)
    {
        UUID root = target.item().rootUuid() == null ? target.item().itemUuid() : target.item().rootUuid();
        return this.putPrivateItem(board, BoardItemType.EDIT, target.item().itemUuid(), root, content);
    }

    /**
     * Deletes this account's post or comment on a private board.
     *
     * @param board The board.
     * @param target The item.
     * @return The signed deletion.
     */
    public BoardItem deletePrivate(BoardAddress board, BoardItemView target)
    {
        UUID root = target.item().rootUuid() == null ? target.item().itemUuid() : target.item().rootUuid();
        BoardItem item = BoardItem.create(board, BoardItemType.DELETE, target.item().itemUuid(), root, this.self(), null, this.session());
        this.putContent(board, new BoardRecord(null, item, null, null, this.dueStanding(board)));
        return item;
    }

    /**
     * Returns this account's newest vote on each item of a private board.
     *
     * @param board The board.
     * @return The votes by hexadecimal item id (1, -1 or 0).
     */
    public Map<String, Integer> getMyPrivateVotes(BoardAddress board)
    {
        Map<String, BoardVote> latest = new HashMap<>();
        for(PrivateSpaceSession.Opened<BoardRecord> opened : this.privateSession(board).sync())
        {
            BoardVote vote = opened.record().vote();
            if(vote != null && vote.voter().equals(this.self()))
            {
                BoardVote previous = latest.get(String.valueOf(vote.itemUuid()));
                if(previous == null || previous.time() < vote.time())
                {
                    latest.put(String.valueOf(vote.itemUuid()), vote);
                }
            }
        }

        Map<String, Integer> values = new HashMap<>();
        latest.forEach((item, vote) -> values.put(item, vote.value()));
        return values;
    }

    /**
     * Votes on a private board's item.
     *
     * @param board The board.
     * @param itemUuid The item.
     * @param value 1, -1 or 0.
     */
    public void votePrivate(BoardAddress board, UUID itemUuid, int value)
    {
        BoardState state = this.privateState(board);
        if(!BoardRules.canVote(state, this.self()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Not allowed to vote on this board");
        }

        this.putContent(board, new BoardRecord(null, null, null, BoardVote.create(board, itemUuid, this.self(), value, this.session()), this.dueStanding(board)));
    }

    /**
     * Declines an invitation to a private board.
     *
     * @param message The opened invitation.
     */
    public void declineInvite(OpenedMessage message)
    {
        BoardInvite invite = this.openInvite(message, InboxMessageType.BOARD_INVITE);
        requireOpen(this.invitationStatus(message));
        this.client.inbox().answerOnce(message.entry(), "decline", () ->
        {
            this.declinePrivate(invite.board(), invite);
            return null;
        });
    }

    /**
     * Returns where an invitation to a private board stands. The board's log decides while this account follows it, and
     * the answer this account recorded settles the rest.
     *
     * @param message The opened invitation.
     * @return The status.
     */
    public InvitationStatus invitationStatus(OpenedMessage message)
    {
        BoardInvite invite;
        try
        {
            invite = this.openInvite(message, InboxMessageType.BOARD_INVITE);
        }
        catch(RuntimeException e)
        {
            return InvitationStatus.WITHDRAWN;
        }

        String answer = this.client.inbox().getAnswer(message.entry());
        if("decline".equals(answer))
        {
            return InvitationStatus.DECLINED;
        }

        return this.privateInvitationStatus(invite.board(), invite, answer);
    }

    /**
     * Accepts an invitation to a private board, following it on every device and joining it.
     *
     * @param message The opened invitation.
     * @return The board.
     * @throws SocialboxException With FORBIDDEN if the invitation is not genuine or not in the board's log.
     */
    public BoardAddress acceptInvite(OpenedMessage message)
    {
        BoardInvite invite = this.openInvite(message, InboxMessageType.BOARD_INVITE);
        requireOpen(this.invitationStatus(message));
        return this.client.inbox().answerOnce(message.entry(), "accept", () ->
        {
            this.joinPrivate(message, invite.board(), invite.nonce(), invite.secrets(), invite.logHead());
            return invite.board();
        });
    }

    /**
     * Posts on a private board, checking the rules and signing the item and its content.
     *
     * @param board The board.
     * @param type The item type.
     * @param parent The post or comment answered, may be null.
     * @param root The root post of the discussion, may be null.
     * @param typed The content, with a title for posts.
     * @return The signed item.
     */
    private BoardItem putPrivateItem(BoardAddress board, BoardItemType type, UUID parent, UUID root, BoardContent typed)
    {
        PrivateBoardView view = this.readPrivate(board);
        BoardContent content = typed.withLogHead(this.privateSession(board).getLogHead());
        BoardItem item = BoardItem.create(board, type, parent, root, this.self(), content, this.session());
        BoardItemView target = item.parentUuid() == null ? null : view.items().stream().filter(existing -> Objects.equals(existing.item().itemUuid(),
                item.parentUuid())).findFirst().orElse(null);
        String refusal = BoardRules.checkItem(view.state().at(item.time()), item, target == null ? null : new BoardRules.Target(target.item().author(),
                target.item().type(), target.deleted()), content.media().size());
        if(refusal == null && content.alias() != null && !Alias.mayUse(item.author()))
        {
            refusal = ChatRules.ALIAS_REFUSAL;
        }

        if(refusal != null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, refusal);
        }

        Standing standing = this.dueStanding(board);
        this.putContent(board, new BoardRecord(null, item, content, null, standing, this.passBeside(board, standing), null));
        return item;
    }

    @Override
    protected BoardInvite openInvite(OpenedMessage message, InboxMessageType type)
    {
        if(message.message().type() != type || !message.entry().verification().isVerified())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Not a genuine " + type.getName() + " message");
        }

        BoardInvite invite = Codec.convert(message.message().content(), BoardInvite.class);
        if(invite == null || invite.board() == null || !invite.board().isPrivate() || invite.secrets().isEmpty() || invite.nonce() == null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The message carries no board");
        }

        return invite;
    }

    /**
     * Pins an existing subscription for the specified board as a private board using
     * the head value from the supplied board state.
     * <p>
     * If no subscription exists for the board, no changes are made. Existing
     * subscription metadata, including the added timestamp, nonce, secrets, and
     * owner secret, is preserved.
     *
     * @param board the board address whose subscription should be pinned as private
     * @param state the board state providing the current head value to store
     */
    private void pinPrivate(BoardAddress board, BoardState state)
    {
        BoardSubscription current = this.getSubscription(board);
        if(current != null)
        {
            this.putSubscription(new BoardSubscription(board, BoardType.PRIVATE, current.added(), state.getHead(), current.nonce(), current.secrets(), current.ownerSecret()));
        }
    }

    /**
     * Uploads the provided media files to the board container and returns references to the uploaded files.
     *
     * @param board the board address that provides the target container
     * @param media the paths of the media files to upload; {@code null} is treated as an empty list
     * @return the list of file references created for the uploaded media files
     */
    private List<FileReference> uploadMedia(BoardAddress board, List<Path> media)
    {
        List<FileReference> references = new ArrayList<>();
        for(Path file : media == null ? List.<Path>of() : media)
        {
            String type;
            try
            {
                type = Files.probeContentType(file);
            }
            catch(IOException e)
            {
                type = null;
            }

            references.add(this.uploadFile(board, file, file.getFileName().toString(), type == null ? "application/octet-stream" : type));
        }

        return references;
    }

    /**
     * Closes the private boards' sessions.
     */
    public void close()
    {
        this.closeSessions();
    }

    /**
     * Asks a member of a private board (typically whoever shared it) to be invited, with a {@code boards.request}
     * message, since its origin knows no members. Public and personal boards take no requests. Nobody joins them, and
     * anyone who is not banned reads and writes on them as their settings allow.
     *
     * @param board The private board.
     * @param note A note, may be null.
     * @param member The member to ask.
     */
    public void requestJoin(BoardAddress board, String note, PeerAddress member)
    {
        this.requestPrivateJoin(board, note, member, InboxMessageType.BOARD_REQUEST, "board");
    }

    @Override
    protected BoardState appendGovernance(BoardAddress board, String type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long until, byte[] secret)
    {
        return this.appendPrivate(board, BoardEntryType.valueOf(type), target, role, permissions, null, null, until, secret);
    }

    @Override
    protected BoardRecord rekeyRecord(BoardAddress board, SpaceState<?, ?, ?> state, byte[] epochKeys)
    {
        BoardEntry entry = BoardEntry.create(board, (BoardState) state, BoardEntryType.REKEY, this.self(), null, null, null, null, null, 0, epochKeys, this.session());
        ((BoardState) state).apply(entry);
        Standing standing = this.client.getOwnStanding();
        return new BoardRecord(entry, null, null, null, standing, this.passBeside(board, standing), null);
    }

    @Override
    protected void appendPublic(BoardAddress board, String type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long until)
    {
        this.append(board, BoardEntryType.valueOf(type), target, role, permissions, null, null, until);
    }

    @Override
    protected boolean keepsHistory(SpaceState<?, ?, ?> state)
    {
        return true;
    }

    @Override
    protected InboxMessageType inviteType()
    {
        return InboxMessageType.BOARD_INVITE;
    }

    @Override
    protected Object invite(BoardAddress board, byte[] nonce, List<SpaceSecrets> secrets, List<HostKey> hostKeys, AccountLogHead head, SpaceRole offered, byte[] ownerSecret, List<SpacePermission> permissions)
    {
        return new BoardInvite(board, nonce, secrets, hostKeys, head, offered, ownerSecret, permissions);
    }

    @Override
    protected BoardSubscription joinedSubscription(BoardAddress board, AccountLogHead head, byte[] nonce, List<SpaceSecrets> secrets)
    {
        return new BoardSubscription(board, BoardType.PRIVATE, System.currentTimeMillis(), head, nonce, secrets, null);
    }

    @Override
    protected List<SpaceSecrets> invitedSecrets(OpenedMessage opened, BoardAddress board, byte[] nonce)
    {
        BoardInvite invite = this.openInvite(opened, InboxMessageType.BOARD_INVITE);
        return board.equals(invite.board()) && Arrays.equals(nonce, invite.nonce()) ? invite.secrets() : null;
    }
}
