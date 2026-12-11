package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.boards.BoardState;

import java.util.Comparator;
import java.util.Locale;

public final class BoardRules
{
    /**
     * Where an item answers or acts on another, what the rules need to know about that other item.
     *
     * @param author The other item's author.
     * @param type The other item's type.
     * @param deleted Whether it was deleted.
     */
    public record Target(PeerAddress author, BoardItemType type, boolean deleted)
    {
    }

    /**
     * Returns whether an account may write at all, not banned, and of the board's domain unless the board lets other
     * domains write (the owner and administrators always may).
     *
     * @param state The board.
     * @param account The account.
     * @return True if it may write.
     */
    public static boolean canWrite(BoardState state, PeerAddress account)
    {
        if(account == null || !state.exists())
        {
            return false;
        }

        SpaceRole role = state.roleOf(account);
        if(role == SpaceRole.BANNED || state.isDeleted())
        {
            return false;
        }

        return role == SpaceRole.OWNER || role == SpaceRole.ADMIN || state.getSettings().remote() || account.domain().equals(state.getBoard().domain());
    }

    /**
     * Returns whether an account takes part, anyone on a public or personal board (where nobody joins), and the
     * owner, administrators and members of a private board. Bots take part only as administrators (the owner invites
     * them as such, never into a private board). Whether it may write at all is {@link #canWrite}.
     *
     * @param state The board.
     * @param account The account.
     * @return True if it takes part.
     */
    public static boolean participates(BoardState state, PeerAddress account)
    {
        SpaceRole role = state.roleOf(account);
        if(account != null && account.isBot())
        {
            return role == SpaceRole.ADMIN;
        }

        if(!state.isPrivate())
        {
            return true;
        }

        return role == SpaceRole.OWNER || role == SpaceRole.ADMIN || role == SpaceRole.MEMBER;
    }

    /**
     * Returns whether an account may start a post (or add a file to the library, when the board takes media).
     *
     * @param state The board.
     * @param account The account.
     * @return True if allowed.
     */
    public static boolean canPost(BoardState state, PeerAddress account)
    {
        if(!canWrite(state, account) || state.getMutedBy(account) != null)
        {
            return false;
        }

        SpaceRole role = state.roleOf(account);
        return switch(state.getSettings().posting())
        {
            case OWNERS -> role == SpaceRole.OWNER;
            case ADMINS -> SpaceRoles.has(state, account, SpacePermission.POST);
            case MEMBERS -> role == SpaceRole.OWNER || role == SpaceRole.ADMIN || role == SpaceRole.MEMBER;
            case EVERYONE -> participates(state, account);
        };
    }

    /**
     * Returns whether an account may add files to the board's library, whoever may post, while the board takes media.
     *
     * @param state The board.
     * @param account The account.
     * @return True if allowed.
     */
    public static boolean canAddFiles(BoardState state, PeerAddress account)
    {
        return state.exists() && state.getSettings().media() && canPost(state, account);
    }

    /**
     * Returns whether an account may comment.
     *
     * @param state The board.
     * @param account The account.
     * @return True if allowed.
     */
    public static boolean canComment(BoardState state, PeerAddress account)
    {
        return canWrite(state, account) && state.getMutedBy(account) == null && state.getSettings().comments() && participates(state, account);
    }

    /**
     * Returns whether an account may vote.
     *
     * @param state The board.
     * @param account The account.
     * @return True if allowed.
     */
    public static boolean canVote(BoardState state, PeerAddress account)
    {
        return canWrite(state, account) && state.getMutedBy(account) == null && state.getSettings().votes() && participates(state, account);
    }

    /**
     * Decides whether a log entry is allowed for its actor. Chaining and signatures are checked by
     * {@link BoardState#apply(BoardEntry)}; that an entry acting on an item names its real author is checked with
     * {@link #checkItemEntry} wherever the items are known.
     *
     * @param state The board before the entry.
     * @param entry The entry.
     * @return Why it is refused, null if allowed.
     */
    public static String checkEntry(BoardState state, BoardEntry entry)
    {
        String refusal = checkPublic(state, entry);
        if(refusal != null)
        {
            return refusal;
        }

        if((entry.type() == BoardEntryType.CREATE || entry.type() == BoardEntryType.SETTINGS) && entry.settings() != null)
        {
            refusal = Pictures.checkSpacePicture(entry.settings().picture(), entry.board().domain());
            if(refusal != null)
            {
                return refusal;
            }
        }

        PeerAddress actor = entry.actor();
        PeerAddress target = entry.target();
        if(entry.type() == BoardEntryType.CREATE)
        {
            if(state.exists() || state.getType() == BoardType.PERSONAL || entry.seq() != 0 || entry.settings() == null || !entry.settings().isValid())
            {
                return "Only a new community or private board is created, at the start of its log, with valid settings";
            }

            if(actor != null && actor.isBot())
            {
                return "Bots never own a board";
            }

            return null;
        }

        if(!state.exists())
        {
            return "The board does not exist yet";
        }

        if(state.isDeleted())
        {
            return "The board was deleted";
        }

        return switch(entry.type())
        {
            case SETTINGS -> entry.settings() != null && entry.settings().isValid() && SpaceRoles.has(state, actor, SpacePermission.SETTINGS) ? null : "Not allowed to change the settings";
            case ROLE -> SpaceRoles.checkRole(state, actor, target, entry.role(), entry.permissions());
            case TRANSFER -> SpaceRoles.checkTransfer(state, actor, target, state.getType() != BoardType.PERSONAL);
            case INVITE -> SpaceRoles.checkInvite(state, actor, target, entry.role(), entry.permissions());
            case WITHDRAW, DECLINE -> SpaceRoles.checkMembership(state, entry.type().getName(), actor, target);
            case LEAVE -> SpaceRoles.checkMembership(state, entry.type().getName(), actor, target);
            case BAN, UNBAN, MUTE, UNMUTE -> SpaceRoles.checkRestriction(state, entry.type().getName(), actor, target, entry.until(), entry.time());
            case JOIN -> checkJoin(state, actor);
            case DELETE -> state.getType() == BoardType.PERSONAL ? "A personal board lasts as long as its account" : SpaceRoles.checkDelete(state, actor);
            case REMOVE_ITEM, RESTORE_ITEM, LOCK, UNLOCK -> SpaceRoles.checkItemAction(state, actor, target, entry.itemUuid(), SpacePermission.MODERATE, "Not allowed to moderate this item");
            case PIN, UNPIN -> SpaceRoles.checkItemAction(state, actor, target, entry.itemUuid(), SpacePermission.PIN, "Not allowed to pin this item");
            case REKEY, PURGE -> state.getType() == BoardType.PRIVATE && SpaceRoles.has(state, actor, SpacePermission.MEMBERS) ? null : "Only the owner and administrators who manage members rekey or purge a private board";
            default -> "Unknown entry type";
        };
    }

    /**
     * Checks whether a visitor may join the board by accepting an invitation.
     *
     * @param state The board before the join.
     * @param actor The account attempting to join.
     * @return Why the join is refused, null if allowed.
     */
    private static String checkJoin(BoardState state, PeerAddress actor)
    {
        SpaceInvitation invitation = state.getInvitation(actor);
        if(state.roleOf(actor) != SpaceRole.VISITOR || invitation == null || state.isDeleted() || (!invitation.isAdmin() && !canWrite(state, actor)))
        {
            return state.isPrivate() ? "A private board is joined by accepting an invitation" : "Not allowed to join";
        }

        return actor.isBot() && state.isPrivate() ? "Bots never join private boards" : SpaceRoles.checkAcceptance(state, actor);
    }

    /**
     * Checks what a public or personal board refuses because it has no members, a join other than an administrator
     * accepting its invitation, an invitation or role as member, a visitor leaving, and settings (or a creation) that
     * let only members post. The origin maps these refusals to {@code FORBIDDEN}; {@link #checkEntry} applies them
     * too, so a log holding such an entry does not replay.
     *
     * @param state The board before the entry.
     * @param entry The entry.
     * @return Why it is refused, null if allowed (or if the board is private).
     */
    public static String checkPublic(BoardState state, BoardEntry entry)
    {
        String noMembers = "A public board has no members: everyone posts (a discussion) or its administrators do (a broadcast)";
        if(entry.type() == BoardEntryType.CREATE)
        {
            return entry.settings() != null && entry.settings().posting() == SpacePosting.MEMBERS && state.getType() != BoardType.PRIVATE ? noMembers : null;
        }

        if(!state.exists() || state.isPrivate())
        {
            return null;
        }

        PeerAddress actor = entry.actor();
        return switch(entry.type())
        {
            case JOIN -> state.getInvitation(actor) == null || !state.getInvitation(actor).isAdmin() ?
                    "Nobody joins a public board: follow it instead (administrators join by accepting their invitation)" : null;
            case INVITE -> entry.role() != SpaceRole.ADMIN ? "A public board has no members: invite administrators" : null;
            case ROLE -> entry.role() == SpaceRole.MEMBER ? "A public board has no members" : null;
            case LEAVE -> state.roleOf(actor) == SpaceRole.VISITOR ? "Only administrators leave a public board" : null;
            case SETTINGS -> entry.settings() != null && entry.settings().posting() == SpacePosting.MEMBERS ? noMembers : null;
            default -> null;
        };
    }

    /**
     * Checks an entry that acts on an item against the item itself, it must exist, the entry must name its author as
     * the target, and only posts are locked or pinned. Called wherever the items are known, by the origin of a public
     * board, and by the members of a private board on the records they replayed.
     *
     * @param entry The entry.
     * @param item The item it acts on, null if unknown.
     * @return Why it is refused, null if allowed (or if the entry does not act on an item).
     */
    public static String checkItemEntry(BoardEntry entry, Target item)
    {
        if(!actsOnItem(entry.type()))
        {
            return null;
        }

        if(item == null)
        {
            return "The entry acts on an item that does not exist";
        }

        if(!item.author().equals(entry.target()))
        {
            return "The entry does not name the item's author";
        }

        boolean postsOnly = entry.type() == BoardEntryType.PIN || entry.type() == BoardEntryType.UNPIN || entry.type() == BoardEntryType.LOCK || entry.type() == BoardEntryType.UNLOCK;
        return postsOnly && item.type() != BoardItemType.POST ? "Only posts are pinned or locked" : null;
    }

    /**
     * Returns whether an entry type acts on an item.
     *
     * @param type The type.
     * @return True for removals, restorations, pins and locks.
     */
    public static boolean actsOnItem(BoardEntryType type)
    {
        return switch(type)
        {
            case REMOVE_ITEM, RESTORE_ITEM, PIN, UNPIN, LOCK, UNLOCK -> true;
            default -> false;
        };
    }

    /**
     * Returns how long a newcomer still waits before a public board takes this content from it.
     * Public boards have no members, so the wait starts at the author's first item on the board. Until then its items
     * carry no shared items and no URLs. The owner and administrators never wait, and private boards have no such wait,
     * since their origin sees no content.
     *
     * @param state The board.
     * @param author The author.
     * @param content The content, null for none.
     * @param firstItem When the author's first item on the board was signed (ms), null if this is its first.
     * @param now The time (ms).
     * @return The milliseconds left, 0 if the content is allowed.
     */
    public static long newcomerWait(BoardState state, PeerAddress author, BoardContent content, Long firstItem, long now)
    {
        long wait = state.getSettings().newcomerWait() * 1000L;
        SpaceRole role = state.roleOf(author);
        if(wait == 0 || content == null || state.isPrivate() || role == SpaceRole.OWNER || role == SpaceRole.ADMIN)
        {
            return 0;
        }

        boolean links = !content.items().isEmpty() || hasUrl(content.text()) || hasUrl(content.html()) || hasUrl(content.title());
        if(!links)
        {
            return 0;
        }

        return firstItem == null ? wait : Math.max(0, firstItem + wait - now);
    }

    /**
     * Returns whether text holds a URL, by its scheme separator or an HTML link.
     */
    private static boolean hasUrl(String text)
    {
        return text != null && (text.contains("://") || text.toLowerCase(Locale.ROOT).contains("href"));
    }

    /**
     * Decides whether an item is allowed for its author.
     *
     * @param state The board.
     * @param item The item.
     * @param target What the item answers or acts on (null for posts and files, and when it does not exist).
     * @param mediaCount The number of files the item's content carries.
     * @return Why it is refused, null if allowed.
     */
    public static String checkItem(BoardState state, BoardItem item, Target target, int mediaCount)
    {
        PeerAddress author = item.author();
        BoardSettings settings = state.getSettings();
        if(mediaCount > 0 && !settings.media())
        {
            return "The board does not take files";
        }

        return switch(item.type())
        {
            case POST -> canPost(state, author) ? null : "Not allowed to post on this board";
            case FILE ->
            {
                if(!settings.media())
                {
                    yield "The board does not take files";
                }

                if(mediaCount != 1)
                {
                    yield "A library entry holds exactly one file";
                }

                yield canAddFiles(state, author) ? null : "Not allowed to add files to this board";
            }
            case COMMENT ->
            {
                if(!settings.comments())
                {
                    yield "The board does not take comments";
                }

                if(target == null || target.deleted() || state.isRemoved(item.parentUuid()))
                {
                    yield "The answered item does not exist";
                }

                if(state.isLocked(item.rootUuid()))
                {
                    yield "The post is locked";
                }

                yield canComment(state, author) ? null : "Not allowed to comment on this board";
            }
            case EDIT, DELETE ->
            {
                if(target == null || target.deleted() || !author.equals(target.author()) || !canWrite(state, author))
                {
                    yield "Only authors edit or delete their own items";
                }

                if(item.type() == BoardItemType.EDIT && state.getMutedBy(author) != null)
                {
                    yield "Muted on this board";
                }

                yield item.type() == BoardItemType.EDIT && target.type() == BoardItemType.FILE && mediaCount != 1 ?
                        "A library entry holds exactly one file" : null;
            }
            default -> "Unknown item type";
        };
    }

    /**
     * Returns the hot score of a post, the order of magnitude of its score, plus its age in units of 12.5 hours. Origins
     * rank public boards with it and clients rank private boards with it, so both orders agree.
     *
     * @param view The post.
     * @return The score.
     */
    public static double hot(BoardItemView view)
    {
        double order = Math.log10(Math.max(Math.abs(view.score()), 1));
        return Math.signum(view.score()) * order + view.item().time() / 1000.0 / 45_000.0;
    }

    /**
     * Returns the order of posts for a sort, newest first; highest score first (newest breaking ties); or pinned first,
     * then hottest.
     *
     * @param sort The sort.
     * @return The comparator.
     */
    public static Comparator<BoardItemView> order(BoardSort sort)
    {
        Comparator<BoardItemView> newest = Comparator.comparingLong((BoardItemView view) -> view.item().time()).reversed();
        return switch(sort)
        {
            case TOP -> Comparator.comparingLong(BoardItemView::score).reversed().thenComparing(newest);
            case HOT -> Comparator.comparing(BoardItemView::pinned).thenComparingDouble(BoardRules::hot).reversed();
            default -> newest;
        };
    }
}
