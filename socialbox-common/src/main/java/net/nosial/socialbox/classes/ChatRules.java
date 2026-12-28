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

package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.spaces.SpaceJoin;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatRekeySeal;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class ChatRules
{
    public static final String ALIAS_REFUSAL = "Only bots and hosts speak for aliases";

    /**
     * What a message acts on: the author, type and state of the target message.
     *
     * @param author The target's author.
     * @param type The target's type.
     * @param deleted Whether the target was deleted.
     */
    public record Target(PeerAddress author, ChatMessageType type, boolean deleted)
    {
    }

    /**
     * Returns whether an account is a member: the owner, an administrator, a private chat's member, or (for a public
     * chat) on the roster. A bot is one only as an administrator.
     *
     * @param state The chat.
     * @param account The account.
     * @param joined Whether a public chat's roster holds the account.
     * @return True if it is a member.
     */
    public static boolean isMember(ChatState state, PeerAddress account, boolean joined)
    {
        SpaceRole role = state.roleOf(account);
        if(account != null && account.isBot())
        {
            return role == SpaceRole.ADMIN;
        }

        return role == SpaceRole.OWNER || role == SpaceRole.ADMIN || role == SpaceRole.MEMBER || (role == SpaceRole.VISITOR && !state.isPrivate() && joined);
    }

    /**
     * Returns whether an account may send messages.
     *
     * @param state The chat.
     * @param account The account.
     * @param joined Whether a public chat's roster holds the account.
     * @return True if allowed.
     */
    public static boolean canPost(ChatState state, PeerAddress account, boolean joined)
    {
        return postRefusal(state, account, joined) == null;
    }

    /**
     * Returns why an account may not send messages: one rule for origins, members' replays and clients' composers.
     * A private chat's members were each invited by a signed entry, so they write whatever server they are on; a
     * public chat may keep writing to accounts of its own server ({@code remote} off).
     *
     * @param state The chat.
     * @param account The account.
     * @param joined Whether a public chat's roster holds the account.
     * @return Why it is refused, null if allowed.
     */
    public static String postRefusal(ChatState state, PeerAddress account, boolean joined)
    {
        if(account == null || !state.exists())
        {
            return "The chat does not exist";
        }

        if(state.isDeleted())
        {
            return "The chat was deleted";
        }

        SpaceRole role = state.roleOf(account);
        if(role == SpaceRole.BANNED)
        {
            return "Banned from this chat";
        }

        if(state.getMutedBy(account) != null)
        {
            return "Muted in this chat";
        }

        if(!isMember(state, account, joined))
        {
            return state.isPrivate() ? "Not a member of this chat" : "Join the chat to write in it";
        }

        if(isRemoteRefused(state, account))
        {
            return "Only accounts of " + state.getChat().domain() + " write in this chat";
        }

        return switch(state.getSettings().posting())
        {
            case OWNERS -> role == SpaceRole.OWNER ? null : "Only the owner writes in this chat";
            case ADMINS -> SpaceRoles.has(state, account, SpacePermission.POST) ? null : "Only administrators write in this chat";
            case MEMBERS, EVERYONE -> null;
        };
    }

    /**
     * Returns whether {@code remote = false} keeps an account out: another domain's account that is not the owner or
     * an administrator of a public chat. Applies to messages and reactions alike.
     */
    private static boolean isRemoteRefused(ChatState state, PeerAddress account)
    {
        SpaceRole role = state.roleOf(account);
        return role != SpaceRole.OWNER && role != SpaceRole.ADMIN && !state.isPrivate() && !state.getSettings().remote() &&
                !account.domain().equals(state.getChat().domain());
    }

    /**
     * Returns whether an account waits for slow mode: everyone but the owner and administrators.
     *
     * @param state The chat.
     * @param account The account.
     * @return True if slow mode applies.
     */
    public static boolean isSlowed(ChatState state, PeerAddress account)
    {
        SpaceRole role = state.roleOf(account);
        return state.getSettings().slowMode() > 0 && role != SpaceRole.OWNER && role != SpaceRole.ADMIN;
    }

    /**
     * Returns how long a newcomer still waits before a public chat takes this content from it, which
     * holds back files, items, URLs and forwards from members who joined less than {@code newcomer_wait}
     * ago. The owner and administrators never wait, and private chats have no such wait, since their origin sees no
     * content.
     *
     * @param state The chat.
     * @param account The author.
     * @param content The content, null for none.
     * @param joined When the author joined the roster (ms), null if it is not on it, which waits the whole time.
     * @param now The time (ms).
     * @return The milliseconds left, 0 if the content is allowed.
     */
    public static long newcomerWait(ChatState state, PeerAddress account, ChatContent content, Long joined, long now)
    {
        long wait = state.getSettings().newcomerWait() * 1000L;
        SpaceRole role = state.roleOf(account);
        if(wait == 0 || content == null || state.isPrivate() || role == SpaceRole.OWNER || role == SpaceRole.ADMIN)
        {
            return 0;
        }

        boolean links = !content.items().isEmpty() || !content.files().isEmpty() || content.forward() != null ||
                Markup.hasUrl(content.text(), TextFormat.RICH);
        if(!links)
        {
            return 0;
        }

        return joined == null ? wait : Math.max(0, joined + wait - now);
    }

    /**
     * Decides whether an account may join a public chat's roster.
     *
     * @param state The chat.
     * @param account The account.
     * @return Why it is refused, null if allowed.
     */
    public static String checkJoinRoster(ChatState state, PeerAddress account)
    {
        if(!state.exists() || state.isPrivate())
        {
            return "Only existing public chats have a roster";
        }

        if(state.isDeleted())
        {
            return "The chat was deleted";
        }

        if(state.roleOf(account) == SpaceRole.BANNED)
        {
            return "Banned from this chat";
        }

        if(account != null && account.isBot())
        {
            return state.roleOf(account) == SpaceRole.ADMIN ? null : "Bots join only as administrators, by accepting an invitation as one";
        }

        return state.getSettings().join() == SpaceJoin.OPEN || state.getInvited().contains(account) ? null : "This chat is invite only";
    }

    /**
     * Decides whether a log entry is allowed for its actor.
     *
     * @param state The chat before the entry.
     * @param entry The entry.
     * @return Why it is refused, null if allowed.
     */
    public static String checkEntry(ChatState state, ChatEntry entry)
    {
        if((entry.type() == ChatEntryType.CREATE || entry.type() == ChatEntryType.SETTINGS) && entry.settings() != null)
        {
            String refusal = Pictures.checkSpacePicture(entry.settings().picture(), entry.chat().isPrivate());
            if(refusal != null)
            {
                return refusal;
            }
        }

        PeerAddress actor = entry.actor();
        PeerAddress target = entry.target();
        if(entry.type() == ChatEntryType.CREATE)
        {
            if(entry.actor() != null && entry.actor().isBot())
            {
                return "Bots never own a chat";
            }

            return !state.exists() && entry.seq() == 0 && entry.settings() != null && entry.settings().isValid() ? null :
                    "Only a new chat is created, at the start of its log, with valid settings";
        }

        if(!state.exists())
        {
            return "The chat does not exist yet";
        }

        if(state.isDeleted())
        {
            return "The chat was deleted";
        }

        // A public chat's roster members count as members for the roles, since the log does not list them
        SpaceStateInterface roles = state.isPrivate() || target == null ? state : asMember(state, target);
        return switch(entry.type())
        {
            case SETTINGS -> entry.settings() != null && entry.settings().isValid() && SpaceRoles.has(state, actor, SpacePermission.SETTINGS) ? null : "Not allowed to change the settings";
            case ROLE -> !state.isPrivate() && entry.role() == SpaceRole.MEMBER && state.roleOf(target) != SpaceRole.ADMIN ?
                    "Public chats keep their members in a roster" : SpaceRoles.checkRole(roles, actor, target, entry.role(), entry.permissions());
            case TRANSFER -> SpaceRoles.checkTransfer(roles, actor, target, true);
            case INVITE -> SpaceRoles.checkInvite(state, actor, target, entry.role(), entry.permissions());
            case WITHDRAW, DECLINE -> SpaceRoles.checkMembership(state, entry.type().getName(), actor, target);
            case BAN, UNBAN, MUTE, UNMUTE -> SpaceRoles.checkRestriction(roles, entry.type().getName(), actor, target, entry.until(), entry.time());
            case JOIN -> checkJoin(state, actor);
            case DELETE -> SpaceRoles.checkDelete(state, actor);
            case LEAVE -> state.isPrivate() ? SpaceRoles.checkMembership(state, "leave", actor, target) : "Public chats keep their members in a roster";
            case PIN, UNPIN -> SpaceRoles.checkItemAction(state, actor, target, entry.messageUuid(), SpacePermission.PIN, "Not allowed to pin this message");
            case REMOVE_MESSAGE, RESTORE_MESSAGE -> SpaceRoles.checkItemAction(state, actor, target, entry.messageUuid(), SpacePermission.MODERATE, "Not allowed to moderate this message");
            case REKEY, PURGE -> state.isPrivate() && SpaceRoles.has(state, actor, SpacePermission.MEMBERS) ? null : "Only the owner and administrators who manage members rekey or purge a private chat";
            default -> "Unknown entry type";
        };
    }

    /**
     * Decides a {@code join} entry: an invited account accepts its invitation to a private chat (never a bot), or its
     * invitation as administrator to a public chat (whose plain members join the roster instead).
     */
    private static String checkJoin(ChatState state, PeerAddress actor)
    {
        SpaceInvitation invitation = state.getInvitation(actor);
        if(state.roleOf(actor) != SpaceRole.VISITOR || invitation == null)
        {
            return "Only invited accounts join";
        }

        if(state.isPrivate() && actor.isBot())
        {
            return "Bots never join private chats";
        }

        if(!state.isPrivate() && !invitation.isAdmin())
        {
            return "Public chats keep their members in a roster";
        }

        return SpaceRoles.checkAcceptance(state, actor);
    }

    /**
     * Checks an entry that acts on a message against the message itself: it must exist and the entry must name its
     * author as the target. Called wherever the messages are known.
     *
     * @param entry The entry.
     * @param message The message it acts on, null if unknown.
     * @return Why it is refused, null if allowed (or if the entry does not act on a message).
     */
    public static String checkMessageEntry(ChatEntry entry, Target message)
    {
        if(!actsOnMessage(entry.type()))
        {
            return null;
        }

        if(message == null)
        {
            return "The entry acts on a message that does not exist";
        }

        return message.author().equals(entry.target()) ? null : "The entry does not name the message's author";
    }

    /**
     * Returns whether an entry type acts on a message.
     *
     * @param type The type.
     * @return True for pins and moderation.
     */
    public static boolean actsOnMessage(ChatEntryType type)
    {
        return type == ChatEntryType.PIN || type == ChatEntryType.UNPIN || type == ChatEntryType.REMOVE_MESSAGE ||
                type == ChatEntryType.RESTORE_MESSAGE;
    }

    /**
     * Decides whether a message is allowed for its author in a group chat.
     *
     * @param state The chat.
     * @param message The message.
     * @param content Its content, null for deletions.
     * @param target What it acts on (edits, deletions, reactions), null if none or unknown.
     * @param joined Whether a public chat's roster holds the author.
     * @return Why it is refused, null if allowed.
     */
    public static String checkMessage(ChatState state, ChatMessage message, ChatContent content, Target target, boolean joined)
    {
        PeerAddress author = message.author();
        ChatSettings settings = state.getSettings();
        if(state.isDeleted())
        {
            return "The chat was deleted";
        }

        if(content != null && !content.files().isEmpty() && !settings.files())
        {
            return "The chat does not take files";
        }

        if(content != null && content.alias() != null && !Alias.mayUse(author))
        {
            return ALIAS_REFUSAL;
        }

        return switch(message.type())
        {
            case MESSAGE -> postRefusal(state, author, joined) != null ? postRefusal(state, author, joined) : checkText(content);
            case EDIT -> target == null || target.deleted() || !author.equals(target.author()) || target.type() != ChatMessageType.MESSAGE ?
                    "Only authors edit their own messages" : !canPost(state, author, joined) ? "Not allowed to write in this chat" : checkText(content);
            case DELETE -> target == null || target.deleted() || !author.equals(target.author()) ? "Only authors delete their own messages" :
                    state.roleOf(author) == SpaceRole.BANNED ? "Banned from this chat" : null;
            case REACTION ->
            {
                if(!settings.reactions())
                {
                    yield "The chat does not take reactions";
                }

                if(target == null || target.deleted() || target.type() != ChatMessageType.MESSAGE || state.isRemoved(message.targetUuid()))
                {
                    yield "Reactions answer an existing message";
                }

                if(state.getMutedBy(author) != null)
                {
                    yield "Muted in this chat";
                }

                if(isRemoteRefused(state, author))
                {
                    yield "Only accounts of " + state.getChat().domain() + " write in this chat";
                }

                yield content == null || content.reaction() == null ? "A reaction names an emoji" : isMember(state, author, joined) &&
                        state.roleOf(author) != SpaceRole.BANNED ? null : "Not a member of this chat";
            }
            default -> "Not a message of a group chat";
        };
    }

    /**
     * Decides whether a message is allowed in a direct chat between two accounts.
     *
     * @param participants The two accounts.
     * @param message The message.
     * @param content Its content, null for deletions and read markers.
     * @param target What it acts on, null if none or unknown.
     * @return Why it is refused, null if allowed.
     */
    public static String checkDirect(Set<PeerAddress> participants, ChatMessage message, ChatContent content, Target target)
    {
        PeerAddress author = message.author();
        if(!participants.contains(author))
        {
            return "Not a participant of this chat";
        }

        if(content != null && content.alias() != null && !Alias.mayUse(author))
        {
            return ALIAS_REFUSAL;
        }

        if(content != null && !content.files().stream().allMatch(file -> file.isAt(author)))
        {
            return "Files of a direct chat are hosted by their author";
        }

        return switch(message.type())
        {
            case MESSAGE -> checkText(content);
            case EDIT -> target == null || target.deleted() || !author.equals(target.author()) || target.type() != ChatMessageType.MESSAGE ?
                    "Only authors edit their own messages" : checkText(content);
            case DELETE -> target == null || !author.equals(target.author()) ? "Only authors delete their own messages" : null;
            case REACTION -> target == null || target.deleted() || target.type() != ChatMessageType.MESSAGE || content == null || content.reaction() == null ?
                    "A reaction names an emoji and an existing message" : null;
            case READ, JOIN -> null;
            case CALL -> content == null || content.call() == null || !content.call().isWellFormed() ? "A call message records a call" : null;
            case REKEY -> content == null || content.epoch() < 2 || content.seals().size() != ChatContent.MAX_SEALS || !content.seals().stream().allMatch(ChatRekeySeal::isWellFormed) ||
                    !participants.equals(content.seals().stream().map(seal -> seal.seal().recipient()).collect(Collectors.toSet())) ||
                    !Arrays.equals(content.seals().getFirst().check(), content.seals().getLast().check()) ?
                    "A rekey carries the next epoch and its secret sealed to each account" : null;
            default -> "Unknown message type";
        };
    }

    /**
     * Evaluates the provided chat content and determines the appropriate textual
     * response based on its properties.
     *
     * @param content The chat content to evaluate. May be null.
     * @return A string indicating the result of the evaluation:
     *         - "A message says something" if the content is null or has no body.
     *         - "Not a message's content" if the content has reactions or seals present.
     *         - null if neither condition is met.
     */
    private static String checkText(ChatContent content)
    {
        return content == null || !content.hasBody() ? "A message says something" :
                content.reaction() != null || !content.seals().isEmpty() ? "Not a message's content" : null;
    }

    /**
     * Creates an implementation of the {@code SpaceStateInterface} that represents the given {@code ChatState}
     * as if the specified {@code PeerAddress member} is a normal member instead of a visitor.
     *
     * @param state the original {@code ChatState} instance representing the space state
     * @param member the {@code PeerAddress} of the member to be treated as a regular member
     * @return an implementation of {@code SpaceStateInterface} where the specified member's role
     *         is adjusted to {@code SpaceRole.MEMBER} if their role was originally {@code SpaceRole.VISITOR}
     */
    private static SpaceStateInterface asMember(ChatState state, PeerAddress member)
    {
        return new SpaceStateInterface()
        {
            @Override
            public SpaceRole roleOf(PeerAddress account)
            {
                SpaceRole role = state.roleOf(account);
                return member.equals(account) && role == SpaceRole.VISITOR ? SpaceRole.MEMBER : role;
            }

            @Override
            public PeerAddress getOwner()
            {
                return state.getOwner();
            }

            @Override
            public Map<PeerAddress, Set<SpacePermission>> getAdmins()
            {
                return state.getAdmins();
            }

            @Override
            public Set<PeerAddress> getInvited()
            {
                return state.getInvited();
            }

            @Override
            public SpaceInvitation getInvitation(PeerAddress account)
            {
                return state.getInvitation(account);
            }

            @Override
            public PeerAddress getBannedBy(PeerAddress account)
            {
                return state.getBannedBy(account);
            }

            @Override
            public PeerAddress getMutedBy(PeerAddress account)
            {
                return state.getMutedBy(account);
            }

            @Override
            public boolean isDeleted()
            {
                return state.isDeleted();
            }

            @Override
            public long now()
            {
                return state.now();
            }

            @Override
            public boolean isPrivate()
            {
                return false;
            }

            @Override
            public Set<PeerAddress> getMembers()
            {
                return state.getMembers();
            }

            @Override
            public int size()
            {
                return state.size();
            }

            @Override
            public long getSeq()
            {
                return state.getSeq();
            }

            @Override
            public AccountLogHead getHead()
            {
                return state.getHead();
            }
        };
    }
}
