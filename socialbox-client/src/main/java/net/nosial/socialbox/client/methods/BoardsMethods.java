package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.client.abstracts.AbstractSpaceMethods;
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
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.Page;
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
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import net.nosial.socialbox.objects.spaces.SpaceState;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BoardsMethods extends AbstractSpaceMethods<BoardAddress, BoardRecord, BoardSubscription, PrivateBoardReplay>
{
    public static final String SUBSCRIPTIONS = FunctionSet.BOARDS.collection("subscriptions");

    private final Map<String, Long> cursors;
    private final Map<String, List<BoardItemView>> timeline;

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
        long after = -1;
        while(true)
        {
            List<BoardEntry> page = List.of(this.origin(board).call(StandardMethod.BOARDS_GET_LOG, parameters("board", board, "after", after),
                    BoardEntry[].class));
            for(BoardEntry entry : page)
            {
                if(!this.isGenuine(entry.actor(), entry.signer(), entry.time()))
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
                return state;
            }
        }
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
        while(true)
        {
            List<BoardItemView> page = List.of(this.origin(board).call(StandardMethod.BOARDS_LIST_COMMENTS, parameters("board", board, "post_uuid", post, "after", after), BoardItemView[].class));
            comments.addAll(this.genuine(board, page));
            if(page.isEmpty() || page.getLast().item().time() <= after)
            {
                return comments;
            }

            after = page.getLast().item().time();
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
     * Keeps the items of a board that verify, so an origin cannot pass off forged or altered items.
     */
    private List<BoardItemView> genuine(BoardAddress board, List<BoardItemView> views)
    {
        return views.stream().filter(view -> view != null && view.item() != null && board.equals(view.item().board()) && this.verify(view)).toList();
    }

    /**
     * Keeps the items of a page that verify.
     */
    private Page<BoardItemView> genuine(BoardAddress board, Page<BoardItemView> page)
    {
        return page == null ? null : new Page<>(this.genuine(board, page.items()), page.page(), page.more());
    }

    /**
     * Checks a post or comment. It must be signed by its author's session (by the author's account log), with the
     * content it claims, and any edit must be signed by the same author.
     *
     * @param view The item.
     * @return True if genuine.
     */
    public boolean verify(BoardItemView view)
    {
        BoardItem item = view.item();
        if(!item.verifySignature() || !this.isGenuine(item.author(), item.signer(), item.time()))
        {
            return false;
        }

        if(view.content() == null)
        {
            return true;
        }

        BoardItem edit = view.edit();
        if(edit != null && (edit.type() != BoardItemType.EDIT || !item.itemUuid().equals(edit.parentUuid()) || !item.board().equals(edit.board())))
        {
            // An edit counts only for the item it names, on the board it names, so an origin cannot move one
            return false;
        }

        BoardItem source = edit == null ? item : edit;
        return (view.edit() == null || (view.edit().verifySignature() && view.edit().author().equals(item.author()) &&
                this.isGenuine(item.author(), view.edit().signer(), view.edit().time()))) && source.matches(BoardItem.encode(view.content()));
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
        return origin.call(StandardMethod.BOARDS_CREATE, parameters("entry", entry), BoardInfo.class);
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
        BoardState state = this.getState(board);
        BoardEntry entry = BoardEntry.create(board, state.getSeq() < 0 ? null : state, type, this.self(), target, role, permissions, settings, item, until, this.session());
        return this.origin(board).call(StandardMethod.BOARDS_APPEND, parameters("board", board, "entries", List.of(entry)), BoardInfo.class);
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
     * Sets a board's display picture, as the owner or an administrator allowed to change the
     * settings. The image is checked against the origin's rules, uploaded into the board's container and named in its
     * settings. A public board's origin checks and decodes it before it accepts the settings, then publishes it; a
     * private board's picture is checked by its members, and its origin keeps the file through Auto Cleanup.
     *
     * @param board The board.
     * @param image A prepared picture, which is a bare JPEG XL codestream within the origin's limits.
     * @return The picture's reference.
     */
    public FileReference setPicture(BoardAddress board, Path image)
    {
        PrivateSpaceSession<BoardRecord> session = board.isPrivate() ? this.privateSession(board) : null;
        SocialboxClient origin = session == null ? this.origin(board) : session.getClient();
        PicturesMethods.requireValid(image, origin.getServer().information());
        BoardSettings settings = (session == null ? this.getState(board) : this.readPrivate(board).state()).getSettings();
        FileReference picture = this.uploadFile(board, image, "Picture.jxl", Protocol.PICTURE_CONTENT_TYPE);
        this.applySettings(board, settings.withPicture(picture));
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
     * Writes new settings to a public or private board.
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
        return this.append(board, BoardEntryType.JOIN, null, null, null, null, null);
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
     * Lists the files of a public or personal board's library, newest first.
     *
     * @param board The board.
     * @param page The page, from 1.
     * @return The files, each a {@code file} item whose content holds the file's reference.
     */
    public Page<BoardItemView> listFiles(BoardAddress board, int page)
    {
        return this.genuine(board, this.origin(board).call(StandardMethod.BOARDS_LIST_FILES, parameters("board", board, "page", page),
                new TypeReference<Page<BoardItemView>>() {})
        );
    }

    /**
     * Adds a file to a public or personal board's library. It uploads the file into the board's container on its origin
     * and signs a {@code file} item. Whoever may post may add files, while the board takes media.
     *
     * @param board The board.
     * @param file The file.
     * @param title A title, may be null.
     * @param text A description, may be null.
     * @return The library entry as served.
     */
    public BoardItemView addFile(BoardAddress board, Path file, String title, String text)
    {
        BoardContent content = BoardContent.of(title, text, this.uploadMedia(board, List.of(file)));
        return this.submit(board, BoardItem.create(board, BoardItemType.FILE, null, null, this.self(), content, this.session()), content);
    }

    /**
     * Shares one of this account's own files to a public or personal board's library. The board cannot read this
     * account's file, so the file is copied. It is downloaded, sealed again under a new key and uploaded into the
     * board's container.
     *
     * @param board The board.
     * @param entry The account's file.
     * @param text A description, may be null.
     * @return The library entry as served.
     */
    public BoardItemView shareFile(BoardAddress board, FileEntry entry, String text)
    {
        Path copy = this.client.files().downloadToTemporary(entry.reference());
        try
        {
            Path named = copy.resolveSibling(entry.reference().name());
            Files.move(copy, named, StandardCopyOption.REPLACE_EXISTING);
            copy = named;
            return this.addFile(board, copy, null, text);
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
        finally
        {
            FilesMethods.deleteQuietly(copy);
        }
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
        return this.submit(board, BoardItem.create(board, BoardItemType.POST, null, null, this.self(), content, this.session()), content);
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
        return this.submit(board, BoardItem.create(board, BoardItemType.POST, null, null, this.self(), content, this.session()), content);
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
        return this.submit(board, BoardItem.create(board, BoardItemType.COMMENT, parent.item().itemUuid(), root, this.self(), content, this.session()), content);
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
        return this.submit(board, BoardItem.create(board, BoardItemType.EDIT, target.item().itemUuid(), root, this.self(), content, this.session()), content);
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
        return this.submit(board, BoardItem.create(board, BoardItemType.DELETE, target.item().itemUuid(), root, this.self(), null, this.session()), null);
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
     * Submits a signed item and its content to the origin.
     */
    private BoardItemView submit(BoardAddress board, BoardItem item, BoardContent content)
    {
        return this.origin(board).call(StandardMethod.BOARDS_SEND, parameters("board", board, "item", item, "content",
                content == null ? null : Capnp.encode(content)), BoardItemView.class);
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
        return this.client.notifications().listMuted(board.domain(), List.of(NotificationsMethods.threadUuid(board.domain(), board.thread(postUuid)))).isEmpty();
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
            this.refresh(boards);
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
        this.timeline.forEach((address, views) -> views.stream().filter(view -> view.item().type() == BoardItemType.POST && !view.deleted())
                .forEach(view -> items.add(new TimelineItem(BoardAddress.parse(address), view, this.verify(view)))));
        items.sort(Comparator.comparingLong((TimelineItem item) -> item.view().item().time()).reversed());
        return items.size() > limit ? items.subList(0, limit) : items;
    }

    /**
     * Refreshes the local timeline and cursor state for the specified board subscriptions.
     *
     * Retrieves board changes from the origin associated with the first subscribed board, starting from
     * the currently stored cursor for each board or from zero when no cursor is available. Merges returned
     * item views into the local timeline by item UUID, updates each board cursor, and continues requesting
     * changes while any board reports that more changes are available.
     *
     * @param boards the board subscriptions to refresh
     */
    private void refresh(List<BoardSubscription> boards)
    {
        BoardAddress first = boards.getFirst().board();
        List<BoardCursor> cursors = boards.stream().map(subscription -> new BoardCursor(subscription.board(),
                this.cursors.getOrDefault(subscription.board().toString(), 0L))).toList();
        boolean more = true;
        while(more)
        {
            more = false;
            List<BoardChanges> changes = List.of(this.origin(first).call(StandardMethod.BOARDS_LIST_CHANGES, parameters("cursors", cursors),
                    BoardChanges[].class));
            List<BoardCursor> next = new ArrayList<>();
            for(BoardChanges change : changes)
            {
                String key = change.board().toString();
                Map<String, BoardItemView> known = new LinkedHashMap<>();
                this.timeline.getOrDefault(key, List.of()).forEach(view -> known.put(String.valueOf(view.item().itemUuid()), view));
                change.items().forEach(view -> known.put(String.valueOf(view.item().itemUuid()), view));
                this.timeline.put(key, List.copyOf(known.values()));
                this.cursors.put(key, change.cursor());
                if(change.more())
                {
                    next.add(new BoardCursor(change.board(), change.cursor()));
                    more = true;
                }
            }

            cursors = next;
        }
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
        byte[] nonce = Cryptography.randomBytes(SpaceCryptography.NONCE_LENGTH);
        SpaceSecrets secrets = new SpaceSecrets(1, SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret());
        TypedKey access = SpaceCryptography.accessKey(SpaceType.BOARD, nonce, 1, secrets.member()).publicKey();
        TypedKey admin = SpaceCryptography.adminKey(SpaceType.BOARD, nonce, 1, secrets.admin()).publicKey();
        byte[] ownerSecret = SpaceCryptography.generateSecret();
        TypedKey owner = SpaceCryptography.ownerKey(SpaceType.BOARD, nonce, ownerSecret).publicKey();
        BoardAddress board = new BoardAddress(SpaceCryptography.name(SpaceType.BOARD, domain, nonce, access, admin), domain);
        PrivateSpaceSession<BoardRecord> session = new PrivateSpaceSession<>(this.client, board, nonce, List.of(secrets), ownerSecret, BoardRecord.class, AbstractSpaceMethods::classOf);
        session.create(owner);
        session.setPolicy(settings.cleanup(), settings.picture() == null ? null : settings.picture().fileUuid());
        this.privateSessions.put(board.toString(), session);

        BoardEntry create = BoardEntry.create(board, null, BoardEntryType.CREATE, this.self(), null, null, null, settings, null, 0,
                SpaceCryptography.epochKeys(1, access, admin), this.session());
        session.put(List.of(new BoardRecord(create, null, null, null)));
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
            PrivateBoardReplay replay;
            synchronized(this.replays)
            {
                replay = this.replays.computeIfAbsent(board.toString(), key -> new PrivateBoardReplay(board, this::isGenuine));
            }

            replay.update(session);
            BoardState state = replay.getState();
            BoardSubscription subscription = this.getSubscription(board);
            if(subscription != null && subscription.logHead() != null && state.getSeq() < subscription.logHead().seq())
            {
                throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "The board's log is shorter than the one this account saw");
            }

            return new PrivateBoardView(state, items ? replay.views() : List.of());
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
        PrivateBoardView view = this.readPrivate(board);
        BoardState state = view.state();
        if(BoardRules.actsOnItem(type) && target == null && item != null)
        {
            target = view.items().stream().filter(existing -> existing.item().itemUuid().equals(item)).findFirst().map(existing ->
                    existing.item().author()).orElseThrow(() -> new SocialboxException(StandardError.NOT_FOUND, "No such item"));
        }

        // A rekey names the keys of the epoch it starts, so members take only those secrets, whoever sends them
        PrivateSpaceSession<BoardRecord> session = this.privateSession(board);
        byte[] epochKeys = type == BoardEntryType.REKEY ? SpaceCryptography.epochKeys(SpaceType.BOARD, session.getNonce(), session.current()) : null;
        BoardEntry entry = BoardEntry.create(board, state, type, this.self(), target, role, permissions, settings, item, until, epochKeys, this.session());
        BoardState next = state.apply(entry);
        // A pin carries what it pins. Governance is kept for good, so pinned posts outlive the board's Auto Cleanup
        BoardItemView pinned = type != BoardEntryType.PIN || item == null ? null : view.items().stream().filter(existing ->
                existing.item().itemUuid().equals(item) && existing.edit() == null && existing.content() != null).findFirst().orElse(null);
        this.privateSession(board).put(List.of(new BoardRecord(entry, pinned == null ? null : pinned.item(), pinned == null ? null : pinned.content(),
                null)));
        if(type == BoardEntryType.SETTINGS && settings != null)
        {
            this.privateSession(board).setPolicy(settings.cleanup(), settings.picture() == null ? null : settings.picture().fileUuid());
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
        return this.putPrivateItem(board, BoardItem.create(board, BoardItemType.POST, null, null, this.self(), content, this.session()), content);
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
        return this.putPrivateItem(board, BoardItem.create(board, BoardItemType.COMMENT, parent.item().itemUuid(), root, this.self(), content, this.session()), content);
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
        return this.putPrivateItem(board, BoardItem.create(board, BoardItemType.EDIT, target.item().itemUuid(), root, this.self(), content, this.session()), content);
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
        this.privateSession(board).put(List.of(new BoardRecord(null, item, null, null)));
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

        this.privateSession(board).put(List.of(new BoardRecord(null, null, null, BoardVote.create(board, itemUuid, this.self(), value, this.session()))));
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

        return this.privateInvitationStatus(invite.board(), answer);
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
     * Seals and stores a private item, after checking the rules as every member will.
     */
    private BoardItem putPrivateItem(BoardAddress board, BoardItem item, BoardContent content)
    {
        PrivateBoardView view = this.readPrivate(board);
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

        this.privateSession(board).put(List.of(new BoardRecord(null, item, content, null)));
        return item;
    }

    /**
     * Opens and validates a board invite carried by the specified opened message.
     * The message must match the expected inbox message type, have a verified entry,
     * and contain a valid private board invite with secrets and a nonce.
     *
     * @param message the opened message containing the invite data to validate and decode
     * @param type the expected inbox message type for the invite
     * @return the decoded and validated board invite
     * @throws SocialboxException if the message type does not match, the message is not verified, or the invite content
     * is missing required board invite data
     */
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
    protected BoardState appendGovernance(BoardAddress board, String type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long until)
    {
        return this.appendPrivate(board, BoardEntryType.valueOf(type), target, role, permissions, null, null, until);
    }

    @Override
    protected void appendPublic(BoardAddress board, String type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long until)
    {
        this.append(board, BoardEntryType.valueOf(type), target, role, permissions, null, null, until);
    }

    @Override
    protected InboxMessageType rekeyType()
    {
        return InboxMessageType.BOARD_REKEY;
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
