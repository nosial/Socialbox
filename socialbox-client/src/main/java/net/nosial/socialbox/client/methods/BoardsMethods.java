package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.client.abstracts.AbstractSpaceMethods;
import net.nosial.socialbox.enums.notifications.NotificationCommand;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.VerificationException;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.classes.BoardRules;
import net.nosial.socialbox.classes.cryptography.BoardCryptography;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.classes.PrivateBoardReplay;
import net.nosial.socialbox.client.objects.boards.PrivateBoardView;
import net.nosial.socialbox.client.objects.boards.TimelineItem;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.enums.InvitationStatus;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.enums.Encoding;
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
import net.nosial.socialbox.objects.inbox.NotificationLink;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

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

public final class BoardsMethods extends AbstractSpaceMethods
{
    public static final String SUBSCRIPTIONS = FunctionSet.BOARDS.collection("subscriptions");

    private final Map<String, Long> cursors;
    private final Map<String, List<BoardItemView>> timeline;
    private final Map<String, PrivateSpaceSession<BoardRecord>> privateSessions;
    private final Map<String, PrivateBoardReplay> replays = new LinkedHashMap<>(16, 0.75f, true)
    {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, PrivateBoardReplay> eldest)
        {
            return this.size() > MAX_REPLAYS;
        }
    };
    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public BoardsMethods(SocialboxClient client)
    {
        super(client);
        this.cursors = new ConcurrentHashMap<>();
        this.timeline = new ConcurrentHashMap<>();
        this.privateSessions = new ConcurrentHashMap<>();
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
        return this.origin(board).call(StandardMethod.BOARDS_LIST_POSTS, parameters("board", board, "sort", sort, "page", page), new TypeReference<>() {});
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
            comments.addAll(page);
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
        return List.of(this.origin(board).call(StandardMethod.BOARDS_GET_ITEMS, parameters("board", board, "item_uuids", itemUuids), BoardItemView[].class));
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

        BoardItem source = view.edit() == null ? item : view.edit();
        return (view.edit() == null || (view.edit().verifySignature() && view.edit().author().equals(item.author()) &&
                this.isGenuine(item.author(), view.edit().signer(), view.edit().time()))) && source.matches(Codec.encode(Encoding.MSGPACK, view.content()));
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
        BoardEntry entry = BoardEntry.create(board, null, BoardEntryType.CREATE, this.self(), null, null, null, settings, null, this.session());
        return this.origin(board).call(StandardMethod.BOARDS_CREATE, parameters("entry", entry), BoardInfo.class);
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
     * Sets a board's display picture (core section 12.1), as the owner or an administrator allowed to change the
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
        FileReference picture = origin.files().uploadToContainer(image, "Picture.jxl", Protocol.PICTURE_CONTENT_TYPE,
                board.container(), session == null ? null : () -> session.containerProof(StandardMethod.FILES_CREATE.getName()));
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
     * Changes a member's role. It makes it an administrator (with permissions), demotes it to a member, or removes it
     * (visitor). Only the owner, or an administrator it allowed to promote, changes administrators; accounts become
     * members by accepting an invitation, and the owner hands the board on with {@link #transfer}.
     *
     * @param board The board.
     * @param account The account.
     * @param role The role.
     * @param permissions The permissions of an administrator, empty otherwise.
     * @return The board's information.
     */
    public BoardInfo setRole(BoardAddress board, PeerAddress account, SpaceRole role, List<SpacePermission> permissions)
    {
        return this.append(board, BoardEntryType.ROLE, account, role, permissions, null, null);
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
     * Bans an account from a public or personal board, for good or until a time.
     *
     * @param board The board.
     * @param account The account.
     * @param until When the ban ends (ms), 0 for never.
     * @return The board's information.
     */
    public BoardInfo ban(BoardAddress board, PeerAddress account, long until)
    {
        return this.append(board, BoardEntryType.BAN, account, null, null, null, null, until);
    }

    /**
     * Mutes an account on a public or personal board (it reads but writes nothing), for good or until a time; a mute
     * is lifted with {@link #act} and UNMUTE.
     *
     * @param board The board.
     * @param account The account.
     * @param until When the mute ends (ms), 0 for never.
     * @return The board's information.
     */
    public BoardInfo mute(BoardAddress board, PeerAddress account, long until)
    {
        return this.append(board, BoardEntryType.MUTE, account, null, null, null, null, until);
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
     * Hands a board this account owns to one of its members or administrators; this account stays on as an
     * administrator with every permission.
     *
     * @param board The board.
     * @param account The new owner.
     * @return The board's information.
     */
    public BoardInfo transfer(BoardAddress board, PeerAddress account)
    {
        return this.append(board, BoardEntryType.TRANSFER, account, null, null, null, null);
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
        return this.origin(board).call(StandardMethod.BOARDS_LIST_FILES, parameters("board", board, "page", page), new TypeReference<>() {});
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
        BoardContent content = BoardContent.of(title, text, null, this.uploadMedia(this.origin(board), board, List.of(file), null));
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
            deleteQuietly(copy);
        }
    }

    /**
     * Saves a copy of a board's file (from a post or the library) among this account's own files.
     *
     * @param board The board.
     * @param reference The file.
     * @param folderUuid The folder among the account's files, null for the top.
     * @return The account's copy.
     */
    public FileEntry saveFile(BoardAddress board, FileReference reference, UUID folderUuid)
    {
        if(!board.isPrivate())
        {
            return this.client.files().saveCopy(reference, folderUuid);
        }

        PrivateSpaceSession<BoardRecord> session = this.privateSession(board);
        return this.client.files().saveCopy(reference, folderUuid, (target) -> session.getClient().files().downloadHere(reference, target,
                () -> session.containerProof(StandardMethod.FILES_OPEN.getName())));
    }

    /**
     * Registers what boards do with the actions of their notifications, which is joining or declining the board an
     * invitation names.
     *
     * @param notifications The notifications.
     */
    public void registerCommands(NotificationsMethods notifications)
    {
        notifications.registerCommand(NotificationCommand.BOARD_JOIN.getName(), entry -> this.join(linkedBoard(entry)));
        notifications.registerCommand(NotificationCommand.BOARD_DECLINE.getName(), entry -> this.decline(linkedBoard(entry)));
    }

    /**
     * Returns the board a notification links to, which must be on the notifying host's own domain.
     */
    private static BoardAddress linkedBoard(NotificationEntry entry)
    {
        NotificationLink link = entry.content().link();
        BoardAddress board = link == null || !FunctionSet.BOARDS.getName().equals(link.set()) ? null : BoardAddress.parse(link.address());
        if(board == null || board.isPrivate() || !entry.sender().isHost() || !board.domain().equals(entry.sender().domain()))
        {
            throw new IllegalArgumentException("The notification names no board of its sender");
        }

        return board;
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
        BoardContent content = BoardContent.of(title, text, null, this.uploadMedia(this.origin(board), board, media, null));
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
        BoardContent content = BoardContent.of(null, text, null, null);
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
                content == null ? null : Codec.encode(Encoding.MSGPACK, content)), BoardItemView.class);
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
        this.client.notifications().setMuted(board.domain(), List.of(threadUuid), !on);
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
        PrivateSpaceSession<BoardRecord> session = this.privateSessions.remove(board.toString());
        synchronized(this.replays)
        {
            this.replays.remove(board.toString());
        }

        if(session != null)
        {
            session.close();
        }

        this.timeline.remove(board.toString());
        this.cursors.remove(board.toString());
        return this.client.sync().delete(SUBSCRIPTIONS, board.toString());
    }

    /**
     * Lists the followed boards.
     *
     * @return The subscriptions.
     */
    public List<BoardSubscription> listSubscriptions()
    {
        List<BoardSubscription> subscriptions = new ArrayList<>();
        this.client.sync().getAll(SUBSCRIPTIONS).values().forEach(value -> subscriptions.add(Codec.decode(Encoding.MSGPACK, value, BoardSubscription.class)));
        return subscriptions;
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
     * Brings the cached posts of one origin's followed boards up to date with one call.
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
        SpaceSecrets secrets = new SpaceSecrets(1, BoardCryptography.generateSecret(), BoardCryptography.generateSecret());
        TypedKey access = BoardCryptography.accessKey(nonce, 1, secrets.member()).publicKey();
        TypedKey admin = BoardCryptography.adminKey(nonce, 1, secrets.admin()).publicKey();
        byte[] ownerSecret = BoardCryptography.generateSecret();
        TypedKey owner = BoardCryptography.ownerKey(nonce, ownerSecret).publicKey();
        BoardAddress board = new BoardAddress(BoardCryptography.name(domain, nonce, access, admin), domain);
        PrivateSpaceSession<BoardRecord> session = new PrivateSpaceSession<>(this.client, board, nonce, List.of(secrets), ownerSecret, BoardRecord.class, BoardsMethods::classOf);
        session.create(owner);
        session.setPolicy(settings.cleanup(), settings.picture() == null ? null : settings.picture().fileUuid());
        this.privateSessions.put(board.toString(), session);

        BoardEntry create = BoardEntry.create(board, null, BoardEntryType.CREATE, this.self(), null, null, null, settings, null, this.session());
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

    /**
     * Returns a private board's replayed state, without building its items.
     */
    private BoardState privateState(BoardAddress board)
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

        BoardEntry entry = BoardEntry.create(board, state, type, this.self(), target, role, permissions, settings, item, until, this.session());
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
        BoardContent content = BoardContent.of(title, text, null, this.uploadMedia(session.getClient(), board, media, session));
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
        BoardContent content = BoardContent.of(null, text, null, null);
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
     * Invites an account to a private board. It records the invitation in the board's log and sends the account an
     * {@code boards.invite} message with the board's member secrets, sealed to it by the inbox. The invitee becomes a
     * member when it accepts; it can be made an administrator afterwards ({@link #setRolePrivate}).
     *
     * @param board The board.
     * @param account The account.
     */
    public void invitePrivate(BoardAddress board, PeerAddress account)
    {
        this.invitePrivate(board, account, null, null);
    }

    /**
     * Invites an account to a private board, as a member or as an administrator with permissions; an invitee whose
     * permissions let it manage members gets the administrator secret with the invitation.
     *
     * @param board The board.
     * @param account The account.
     * @param role {@link SpaceRole#ADMIN} for an administrator, null for a member.
     * @param permissions The administrator permissions.
     */
    public void invitePrivate(BoardAddress board, PeerAddress account, SpaceRole role, List<SpacePermission> permissions)
    {
        boolean admin = role == SpaceRole.ADMIN;
        BoardState state = this.appendPrivate(board, BoardEntryType.INVITE, account, admin ? SpaceRole.ADMIN : null, admin ? permissions : null, null, null);
        this.sendSecrets(board, account, SpaceRole.MEMBER, state, InboxMessageType.BOARD_INVITE, null);
    }

    /**
     * Bans an account from a private board, for good or until a time; a member is moved off the board's keys.
     *
     * @param board The board.
     * @param account The account.
     * @param until When the ban ends (ms), 0 for never.
     */
    public void banPrivate(BoardAddress board, PeerAddress account, long until)
    {
        boolean member = this.privateState(board).roleOf(account) != SpaceRole.VISITOR;
        this.appendPrivate(board, BoardEntryType.BAN, account, null, null, null, null, until);
        if(member)
        {
            this.rekeyPrivate(board, account);
        }
    }

    /**
     * Changes a private board member's role. Whoever gains the right to manage members gets the administrator secret;
     * whoever loses it is moved off it at once. The board moves to new keys, and only those still allowed get the new
     * administrator secret.
     *
     * @param board The board.
     * @param account The member.
     * @param role ADMIN, MEMBER, or VISITOR to remove it.
     * @param permissions The permissions of an administrator, empty otherwise.
     */
    public void setRolePrivate(BoardAddress board, PeerAddress account, SpaceRole role, List<SpacePermission> permissions)
    {
        if(role == SpaceRole.VISITOR)
        {
            this.removePrivateMember(board, account, false);
            return;
        }

        BoardState before = this.privateState(board);
        boolean held = BoardRules.has(before, account, SpacePermission.MEMBERS);
        BoardState state = this.appendPrivate(board, BoardEntryType.ROLE, account, role, permissions, null, null);
        boolean holds = BoardRules.has(state, account, SpacePermission.MEMBERS);
        if(held && !holds)
        {
            this.rekeyPrivate(board, null);
        }
        else if(holds && !held)
        {
            this.sendSecrets(board, account, role, state, InboxMessageType.BOARD_REKEY, null);
        }
    }

    /**
     * Hands a private board this account owns to one of its members or administrators. It records the transfer, and
     * sends the new owner the owner secret, which it replaces at once with one of its own.
     *
     * @param board The board.
     * @param account The new owner.
     */
    public void transferPrivate(BoardAddress board, PeerAddress account)
    {
        PrivateSpaceSession<BoardRecord> session = this.privateSession(board);
        byte[] ownerSecret = session.getOwnerSecret();
        if(ownerSecret == null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Only the owner hands a board on");
        }

        BoardState state = this.appendPrivate(board, BoardEntryType.TRANSFER, account, null, null, null, null);
        this.sendSecrets(board, account, SpaceRole.OWNER, state, InboxMessageType.BOARD_REKEY, ownerSecret);
        session.dropOwnerSecret();
        BoardSubscription current = this.getSubscription(board);
        this.putSubscription(new BoardSubscription(board, BoardType.PRIVATE, current.added(), state.getHead(), current.nonce(), session.getSecrets(), null));
    }

    /**
     * Declines an invitation to a private board.
     *
     * @param message The opened invitation.
     */
    public void declineInvite(OpenedMessage message)
    {
        BoardInvite invite = this.openInvite(message, InboxMessageType.BOARD_INVITE);
        ChatsMethods.requireOpen(this.invitationStatus(message));
        boolean followed = this.getSubscription(invite.board()) != null;
        if(!followed)
        {
            this.putSubscription(new BoardSubscription(invite.board(), BoardType.PRIVATE, System.currentTimeMillis(), invite.logHead(),
                    invite.nonce(), invite.secrets(), null));
        }

        try
        {
            this.appendPrivate(invite.board(), BoardEntryType.DECLINE, null, null, null, null, null);
        }
        finally
        {
            if(!followed)
            {
                this.unsubscribe(invite.board());
            }
        }

        this.client.inbox().setAnswer(message.entry(), "decline");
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

        if(this.getSubscription(invite.board()) != null)
        {
            return ChatsMethods.status(this.privateState(invite.board()), this.client.requireAddress(), answer);
        }

        return answer != null ? InvitationStatus.ACCEPTED : InvitationStatus.PENDING;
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
        ChatsMethods.requireOpen(this.invitationStatus(message));
        // Accepting an invitation is a direct interaction with whoever sent it
        this.client.contacts().remember(message.message().from());
        BoardSubscription subscription = new BoardSubscription(invite.board(), BoardType.PRIVATE, System.currentTimeMillis(), invite.logHead(),
                invite.nonce(), invite.secrets(), null);
        this.putSubscription(subscription);
        BoardState state = this.privateState(invite.board());
        if(!state.getInvited().contains(this.self()) && state.roleOf(this.self()) == SpaceRole.VISITOR)
        {
            this.unsubscribe(invite.board());
            throw new SocialboxException(StandardError.FORBIDDEN, "The board's log holds no invitation for this account");
        }

        if(state.roleOf(this.self()) == SpaceRole.VISITOR && state.getInvited().contains(this.self()))
        {
            this.appendPrivate(invite.board(), BoardEntryType.JOIN, null, null, null, null, null);
        }

        this.client.inbox().setAnswer(message.entry(), "accept");
        return invite.board();
    }

    /**
     * Applies new secrets of a private board an administrator sent after removing members.
     *
     * @param message The opened {@code boards.rekey} message.
     * @return The board.
     */
    public BoardAddress acceptRekey(OpenedMessage message)
    {
        BoardInvite invite = this.openInvite(message, InboxMessageType.BOARD_REKEY);
        BoardSubscription current = this.getSubscription(invite.board());
        if(current == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "This account does not follow the board");
        }

        PrivateSpaceSession<BoardRecord> session = this.privateSession(invite.board());
        invite.secrets().forEach(session::addSecrets);
        if(invite.ownerSecret() != null)
        {
            // The board was handed to this account. Replace the owner key so the previous owner's secret stops working
            BoardState state = this.privateState(invite.board());
            if(!this.self().equals(state.getOwner()))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "The board's log does not hand the board to this account");
            }

            session.setOwnerKey(invite.ownerSecret(), BoardCryptography.generateSecret());
        }

        this.putSubscription(new BoardSubscription(current.board(), BoardType.PRIVATE, current.added(), current.logHead(), current.nonce(), session.getSecrets(), session.getOwnerSecret()));
        return invite.board();
    }

    /**
     * Removes (or bans) a member of a private board. It records this in the log, moves the board to new keys the
     * removed member never gets, and sends the new secrets to every remaining member through the inbox.
     *
     * @param board The board.
     * @param account The member.
     * @param ban Whether to ban rather than only remove.
     */
    public void removePrivateMember(BoardAddress board, PeerAddress account, boolean ban)
    {
        this.appendPrivate(board, ban ? BoardEntryType.BAN : BoardEntryType.ROLE, account, ban ? null : SpaceRole.VISITOR, null, null, null);
        this.rekeyPrivate(board, account);
    }

    /**
     * Moves a private board to new keys and sends them to everyone who remains. The administrator secret goes only to
     * the owner and administrators who manage members, and the member secret to everyone else. Proves the administrator
     * key, or the owner key, so the owner can always rekey an administrator out.
     *
     * @param board The board.
     * @param removed An account that gets nothing, null if none.
     */
    public void rekeyPrivate(BoardAddress board, PeerAddress removed)
    {
        PrivateSpaceSession<BoardRecord> session = this.privateSession(board);
        session.rekey(new SpaceSecrets(session.current().epoch() + 1, BoardCryptography.generateSecret(), BoardCryptography.generateSecret()), true);
        BoardState state = this.appendPrivate(board, BoardEntryType.REKEY, null, null, null, null, null);
        BoardSubscription current = this.getSubscription(board);
        this.putSubscription(new BoardSubscription(board, BoardType.PRIVATE, current.added(), state.getHead(), current.nonce(), session.getSecrets(), session.getOwnerSecret()));

        List<PeerAddress> remaining = new ArrayList<>();
        remaining.add(state.getOwner());
        remaining.addAll(state.getAdmins().keySet());
        remaining.addAll(state.getMembers());
        for(PeerAddress member : remaining)
        {
            if(member != null && !member.equals(this.self()) && !member.equals(removed))
            {
                this.sendSecrets(board, member, state.roleOf(member), state, InboxMessageType.BOARD_REKEY, null);
            }
        }
    }

    /**
     * Downloads a file of a private board's post.
     *
     * @param board The board.
     * @param reference The file.
     * @param target Where to write it.
     */
    public void downloadPrivateMedia(BoardAddress board, FileReference reference, Path target)
    {
        PrivateSpaceSession<BoardRecord> session = this.privateSession(board);
        session.getClient().files().downloadHere(reference, target, () -> session.containerProof(StandardMethod.FILES_OPEN.getName()));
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
     * Sends a board invitation or key update containing the current private-space secrets to the specified account.
     * <p>
     * The message includes the current epoch secrets, the board head, server key information, the offered role, and any
     * owner secret provided. Administrative secrets are included only when the recipient is entitled to member-management
     * permissions, either through the supplied role, current board permissions, or an administrative invitation.
     *
     * @param board the address of the board whose secrets are being sent
     * @param account the recipient account address
     * @param role the role to offer or confirm for the recipient
     * @param state the current board state used to determine invitations, permissions, settings, and head information
     * @param type the inbox message type to send, such as a board invitation or key update
     * @param ownerSecret the owner secret to include in the invitation payload, or {@code null} if none is being sent
     */
    private void sendSecrets(BoardAddress board, PeerAddress account, SpaceRole role, BoardState state, InboxMessageType type, byte[] ownerSecret)
    {
        PrivateSpaceSession<BoardRecord> session = this.privateSession(board);
        SpaceInvitation invitation = state.getInvitation(account);
        boolean invitedAdmin = invitation != null && invitation.isAdmin() && state.roleOf(account) == SpaceRole.VISITOR;
        boolean admin = role == SpaceRole.OWNER || BoardRules.has(state, account, SpacePermission.MEMBERS) ||
                (invitedAdmin && invitation.permissions().contains(SpacePermission.MEMBERS));
        SpaceRole offered = invitedAdmin && type == InboxMessageType.BOARD_INVITE ? SpaceRole.ADMIN : role;
        SpaceSecrets held = session.current();
        List<SpaceSecrets> secrets = List.of(admin && held.admin() != null ? held : new SpaceSecrets(held.epoch(), held.member(), null));
        BoardInvite invite = new BoardInvite(board, session.getNonce(), secrets, session.getClient().getServer().information().keys(),
                state.getHead(), offered, ownerSecret, invitedAdmin ? List.copyOf(invitation.permissions()) : null);
        String title = state.getSettings() == null ? "a private board" : state.getSettings().title();
        this.client.inbox().send(new MailDraft(type, List.of(account), null, null, (type == InboxMessageType.BOARD_INVITE ? "Invitation to " :
                "New keys of ") + title, null, null, Codec.toMap(invite), null, null, null, null, null));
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
    private BoardInvite openInvite(OpenedMessage message, InboxMessageType type)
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
     * Retrieves the private space session associated with the specified board address, creating and caching it if absent.
     * If the account does not follow the private board or the subscription nonce is unavailable, an exception is thrown.
     *
     * @param board the address of the private board for which to retrieve or create a session
     * @return the cached or newly created private space session for the specified board
     */
    private PrivateSpaceSession<BoardRecord> privateSession(BoardAddress board)
    {
        return this.privateSessions.computeIfAbsent(board.toString(), key ->
        {
            BoardSubscription subscription = this.getSubscription(board);
            if(subscription == null || subscription.nonce() == null)
            {
                throw new SocialboxException(StandardError.NOT_FOUND, "This account does not follow the private board " + board);
            }

            return new PrivateSpaceSession<>(this.client, board, subscription.nonce(), subscription.secrets(), subscription.ownerSecret(),
                    BoardRecord.class, BoardsMethods::classOf);
        });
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
     * @param origin the client used to upload files to the container
     * @param board the board address that provides the target container
     * @param media the paths of the media files to upload; {@code null} is treated as an empty list
     * @param session the private space session used to provide a container proof, or {@code null} if no proof is required
     * @return the list of file references created for the uploaded media files
     */
    private List<FileReference> uploadMedia(SocialboxClient origin, BoardAddress board, List<Path> media, PrivateSpaceSession<BoardRecord> session)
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

            references.add(origin.files().uploadToContainer(file, file.getFileName().toString(), type == null ? "application/octet-stream" : type,
                    board.container(), session == null ? null : () -> session.containerProof(StandardMethod.FILES_CREATE.getName())));
        }

        return references;
    }

    /**
     * Deletes the specified file if it exists, suppressing any {@link IOException}
     * that occurs during deletion.
     *
     * @param file the path of the file to delete
     */
    private static void deleteQuietly(Path file)
    {
        try
        {
            Files.deleteIfExists(file);
        }
        catch(IOException ignored)
        {
            // A leftover temporary file
        }
    }

    /**
     * Determines whether the specified signer is a genuine signing key for the given author at the specified time.
     *
     * @param author the peer address of the author whose signer is being verified
     * @param signer the typed key to verify as the author's signer
     * @param time the time at which the signer should be considered valid
     * @return true if the signer is recognized as genuine for the author at the specified time, otherwise false
     */
    private boolean isGenuine(PeerAddress author, TypedKey signer, long time)
    {
        return this.client.contacts().signedBySession(author, signer, time, true);
    }

    /**
     * Retrieves the subscription associated with the specified board address.
     *
     * @param board the board address whose subscription should be retrieved
     * @return the subscription for the specified board, or null if no subscription exists
     */
    private BoardSubscription getSubscription(BoardAddress board)
    {
        byte[] value = this.client.sync().get(SUBSCRIPTIONS, board.toString());
        return value == null ? null : Codec.decode(Encoding.MSGPACK, value, BoardSubscription.class);
    }

    /**
     * Stores the specified board subscription using the configured synchronous client.
     *
     * @param subscription the board subscription to encode and store
     */
    private void putSubscription(BoardSubscription subscription)
    {
        this.client.sync().put(SUBSCRIPTIONS, subscription.board().toString(), Codec.encode(Encoding.MSGPACK, subscription));
    }

    /**
     * Closes the private boards' sessions.
     */
    public void close()
    {
        this.privateSessions.values().forEach(PrivateSpaceSession::close);
        this.privateSessions.clear();
    }

    /**
     * Returns what a private board's record is to its origin's cleanup. Governance is kept, and posts, comments and
     * votes are content.
     *
     * @param record The record.
     * @return The class.
     */
    private static RecordClass classOf(BoardRecord record)
    {
        return record.entry() != null ? RecordClass.LOG : RecordClass.CONTENT;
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
        if(!board.isPrivate() || member == null)
        {
            throw new IllegalArgumentException("Only a private board is asked to join, of one of its members");
        }

        Map<String, Object> content = new LinkedHashMap<>();
        content.put("board", board.toString());
        if(note != null)
        {
            content.put("note", note);
        }

        this.client.inbox().send(new MailDraft(InboxMessageType.BOARD_REQUEST, List.of(member), null, null, "Request to join " + board, note, null,
                content, null, null, null, null, null));
    }
}
