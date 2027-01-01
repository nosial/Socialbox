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

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;

import java.util.UUID;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public final class SpaceRoles
{
    private static final Set<SpacePermission> PRIVATE_MEMBER = EnumSet.of(SpacePermission.MODERATE, SpacePermission.PIN);
    private static final String BOT_MEMBER = "A bot takes part only as an administrator";

    /**
     * Returns whether an account has a permission, the owner has all of them, administrators those given, and members
     * of a private space {@link SpacePermission#MODERATE} and {@link SpacePermission#PIN}.
     *
     * @param state The space.
     * @param account The account.
     * @param permission The permission.
     * @return True if it has it.
     */
    public static boolean has(SpaceStateInterface state, PeerAddress account, SpacePermission permission)
    {
        return switch(state.roleOf(account))
        {
            case OWNER -> true;
            case ADMIN -> state.getAdmins().getOrDefault(account, Set.of()).contains(permission) ||
                    (state.isPrivate() && PRIVATE_MEMBER.contains(permission));
            case MEMBER -> state.isPrivate() && PRIVATE_MEMBER.contains(permission);
            default -> false;
        };
    }

    /**
     * Returns whether one role ranks above another, the owner above everyone else, administrators above members,
     * visitors and banned accounts.
     *
     * @param actor The acting role.
     * @param target The role acted on.
     * @return True if the actor outranks the target.
     */
    public static boolean outranks(SpaceRole actor, SpaceRole target)
    {
        return switch(actor)
        {
            case OWNER -> target != SpaceRole.OWNER;
            case ADMIN -> target == SpaceRole.MEMBER || target == SpaceRole.VISITOR || target == SpaceRole.BANNED;
            default -> false;
        };
    }

    /**
     * Returns whether an account may moderate (remove, restore, lock, pin) what an author wrote, its own, and what
     * anyone it outranks wrote; in a private space members act on members and visitors too.
     *
     * @param state The space.
     * @param actor The moderating account.
     * @param author The author.
     * @return True if allowed, given the matching permission.
     */
    public static boolean canModerate(SpaceStateInterface state, PeerAddress actor, PeerAddress author)
    {
        if(actor == null || author == null)
        {
            return false;
        }

        if(actor.equals(author))
        {
            return true;
        }

        SpaceRole actorRole = state.roleOf(actor);
        SpaceRole authorRole = state.roleOf(author);
        if(outranks(actorRole, authorRole))
        {
            return true;
        }

        return state.isPrivate() && actorRole == SpaceRole.MEMBER &&
                (authorRole == SpaceRole.MEMBER || authorRole == SpaceRole.VISITOR || authorRole == SpaceRole.BANNED);
    }

    /**
     * Returns whether a bot may read a space, which it does only as one of its administrators, or to accept its
     * invitation as one.
     *
     * @param state The space.
     * @param bot The bot.
     * @return True if it may read.
     */
    public static boolean mayBotRead(SpaceStateInterface state, PeerAddress bot)
    {
        SpaceInvitation invitation = state.getInvitation(bot);
        return state.roleOf(bot) == SpaceRole.ADMIN || (invitation != null && invitation.isAdmin());
    }

    /**
     * Decides a role change, roles are administrator, member or visitor (the owner role moves only by transfer).
     *
     * @param state The space before the change.
     * @param actor The acting account.
     * @param target The account whose role changes.
     * @param role The new role.
     * @param permissions The administrator permissions given.
     * @return Why it is refused, null if allowed.
     */
    public static String checkRole(SpaceStateInterface state, PeerAddress actor, PeerAddress target, SpaceRole role, List<SpacePermission> permissions)
    {
        if(target == null || (role != SpaceRole.ADMIN && role != SpaceRole.MEMBER && role != SpaceRole.VISITOR))
        {
            return "A role entry names an account and the administrator, member or visitor role (the owner hands the space on with transfer)";
        }

        if(target.equals(actor))
        {
            return "Nobody changes their own role";
        }

        if(role == SpaceRole.MEMBER && target.isBot())
        {
            return BOT_MEMBER;
        }

        SpaceRole actorRole = state.roleOf(actor);
        SpaceRole targetRole = state.roleOf(target);
        if(targetRole == SpaceRole.OWNER)
        {
            return "Nobody changes the owner's role";
        }

        if(targetRole == SpaceRole.BANNED)
        {
            return "Unban the account first";
        }

        if(targetRole == SpaceRole.VISITOR)
        {
            return role == SpaceRole.VISITOR ? "The account is not a member" : "Accounts become members by accepting an invitation, or by joining an open space";
        }

        boolean leaders = role == SpaceRole.ADMIN || targetRole == SpaceRole.ADMIN;
        if(!leaders)
        {
            // Removing a member
            return has(state, actor, SpacePermission.MEMBERS) && outranks(actorRole, targetRole) ? null : "Not allowed to change members";
        }

        if(role == SpaceRole.ADMIN && state.getMutedBy(target) != null)
        {
            return "Unmute the account first";
        }

        if(actorRole == SpaceRole.OWNER)
        {
            return null;
        }

        if(targetRole == SpaceRole.ADMIN)
        {
            String refusal = checkAdminTarget(state, actor, target);
            if(refusal != null)
            {
                return refusal;
            }
        }

        return role == SpaceRole.ADMIN ? checkGrant(state, actor, permissions) : null;
    }

    /**
     * Decides whether an account may give the administrator role with permissions (promoting a member, or inviting an
     * administrator), the owner gives any; an administrator holding PROMOTE gives at most its own permissions, never
     * PROMOTE; nobody else gives it.
     *
     * @param state The space.
     * @param actor The granting account.
     * @param permissions The permissions given.
     * @return Why it is refused, null if allowed.
     */
    public static String checkGrant(SpaceStateInterface state, PeerAddress actor, Collection<SpacePermission> permissions)
    {
        SpaceRole actorRole = state.roleOf(actor);
        if(actorRole == SpaceRole.OWNER)
        {
            return null;
        }

        Set<SpacePermission> own = state.getAdmins().getOrDefault(actor, Set.of());
        if(actorRole != SpaceRole.ADMIN || !own.contains(SpacePermission.PROMOTE))
        {
            return "Only the owner, or administrators it allowed to promote, give the administrator role";
        }

        List<SpacePermission> given = permissions == null ? List.of() : permissions.stream().filter(permission ->
                permission != SpacePermission.UNKNOWN).toList();
        return given.contains(SpacePermission.PROMOTE) || !own.containsAll(given) ? "Administrators grant at most their own permissions, and never PROMOTE" : null;
    }

    /**
     * Decides whether an administrator holding PROMOTE may change, demote or remove another administrator, only one
     * that does not hold PROMOTE and holds no permission the actor lacks, so nobody takes away (or rewrites) powers
     * beyond its own. The owner changes any administrator.
     *
     * @param state The space.
     * @param actor The acting account.
     * @param target The administrator acted on.
     * @return Why it is refused, null if allowed.
     */
    public static String checkAdminTarget(SpaceStateInterface state, PeerAddress actor, PeerAddress target)
    {
        if(state.roleOf(actor) == SpaceRole.OWNER)
        {
            return null;
        }

        Set<SpacePermission> own = state.getAdmins().getOrDefault(actor, Set.of());
        if(state.roleOf(actor) != SpaceRole.ADMIN || !own.contains(SpacePermission.PROMOTE))
        {
            return "Only the owner, or administrators it allowed to promote, change administrators";
        }

        Set<SpacePermission> theirs = state.getAdmins().getOrDefault(target, Set.of());
        if(theirs.contains(SpacePermission.PROMOTE))
        {
            return "Only the owner changes administrators who promote";
        }

        return own.containsAll(theirs) ? null : "Administrators change only administrators whose permissions they all hold";
    }

    /**
     * Decides a transfer, the owner hands the space to one of its members or administrators.
     *
     * @param state The space.
     * @param actor The acting account.
     * @param target The new owner.
     * @param transferable Whether this space can change hands at all (a personal board cannot).
     * @return Why it is refused, null if allowed.
     */
    public static String checkTransfer(SpaceStateInterface state, PeerAddress actor, PeerAddress target, boolean transferable)
    {
        if(state.roleOf(actor) != SpaceRole.OWNER)
        {
            return "Only the owner hands the space on";
        }

        if(!transferable)
        {
            return "A personal space's account stays its owner";
        }

        if(target != null && target.isBot())
        {
            return "Bots never own a space";
        }

        if(target != null && state.getMutedBy(target) != null)
        {
            return "Unmute the account first";
        }

        SpaceRole targetRole = state.roleOf(target);
        return target != null && (targetRole == SpaceRole.MEMBER || targetRole == SpaceRole.ADMIN) ? null : "The space is handed to one of its members or administrators";
    }

    /**
     * Decides the membership entries every space shares that name no role or time, withdraw, decline and leave (and,
     * for callers that have no role or time to give, invite, ban, unban, mute and unmute). Joining depends on each
     * type's settings, so it is decided there, with {@link #checkAcceptance}.
     *
     * @param state The space.
     * @param type The entry's name ({@code invite}, {@code withdraw}, ...).
     * @param actor The acting account.
     * @param target The account acted on.
     * @return Why it is refused, null if allowed, or the empty string if the entry is not a membership entry.
     */
    public static String checkMembership(SpaceStateInterface state, String type, PeerAddress actor, PeerAddress target)
    {
        SpaceRole actorRole = state.roleOf(actor);
        return switch(type)
        {
            case "invite" -> checkInvite(state, actor, target, null, null);
            case "ban", "unban", "mute", "unmute" -> checkRestriction(state, type, actor, target, 0, state.now());
            case "withdraw" -> checkWithdraw(state, actor, target);
            case "decline" -> state.getInvited().contains(actor) ? null : "Not invited";
            case "leave" -> actorRole == SpaceRole.MEMBER || actorRole == SpaceRole.ADMIN ? null :
                    actorRole == SpaceRole.OWNER ? "The owner hands the space on before leaving" : "Not a member that can leave";
            default -> "";
        };
    }

    /**
     * Decides a withdrawal, whoever manages members withdraws a member invitation; an invitation as administrator only
     * its inviter, the owner, or an administrator that could have given it ({@link #checkGrant}), so nobody takes back
     * an offer of powers beyond its own.
     *
     * @param state The space.
     * @param actor The withdrawing account.
     * @param target The invited account.
     * @return Why it is refused, null if allowed.
     */
    public static String checkWithdraw(SpaceStateInterface state, PeerAddress actor, PeerAddress target)
    {
        if(target == null || !has(state, actor, SpacePermission.MEMBERS) || !state.getInvited().contains(target))
        {
            return "Not allowed to withdraw this invitation";
        }

        SpaceInvitation invitation = state.getInvitation(target);
        if(invitation == null || !invitation.isAdmin() || actor.equals(invitation.by()) || checkGrant(state, actor, invitation.permissions()) == null)
        {
            return null;
        }

        return "Only the inviter, or whoever could give the same permissions, withdraws an invitation as administrator";
    }

    /**
     * Decides an invitation, whoever manages members invites a visitor (inviting an account that is still invited
     * renews, or changes, its invitation). An invitation may offer the administrator role, with permissions the
     * inviter could grant by promoting ({@link #checkGrant}). One that stands as administrator is replaced only by whoever could withdraw it
     * ({@link #checkWithdraw}). A bot is only ever invited as an administrator, to public
     * spaces.
     *
     * @param state The space.
     * @param actor The inviting account.
     * @param target The invited account.
     * @param role The role offered, null or {@link SpaceRole#MEMBER} for a member, {@link SpaceRole#ADMIN} for an
     *             administrator.
     * @param permissions The administrator permissions offered.
     * @return Why it is refused, null if allowed.
     */
    public static String checkInvite(SpaceStateInterface state, PeerAddress actor, PeerAddress target, SpaceRole role, Collection<SpacePermission> permissions)
    {
        if(target == null)
        {
            return "An invitation names an account";
        }

        if(role != null && role != SpaceRole.MEMBER && role != SpaceRole.ADMIN)
        {
            return "An invitation offers the member or the administrator role";
        }

        if(role != SpaceRole.ADMIN && permissions != null && !permissions.isEmpty())
        {
            return "Only an invitation as administrator carries permissions";
        }

        SpaceRole targetRole = state.roleOf(target);
        if(target.isBot())
        {
            if(state.isPrivate())
            {
                return "Bots never join private spaces";
            }

            if(role != SpaceRole.ADMIN)
            {
                return BOT_MEMBER;
            }
        }

        if(targetRole == SpaceRole.BANNED)
        {
            return "The account is banned; unban it first";
        }

        if(!has(state, actor, SpacePermission.MEMBERS) || targetRole != SpaceRole.VISITOR)
        {
            return "Not allowed to invite this account";
        }

        if(state.isPrivate() && !state.getInvited().contains(target) &&
                state.size() + state.getInvited().size() >= ProtocolConstant.MAX_PRIVATE_MEMBERS.getValue())
        {
            return "The space holds as many members and invitations as the protocol allows";
        }

        SpaceInvitation pending = state.getInvitation(target);
        if(pending != null && pending.isAdmin() && checkWithdraw(state, actor, target) != null)
        {
            return "Only the inviter, or whoever could give the same permissions, replaces an invitation as administrator";
        }

        if(role == SpaceRole.ADMIN)
        {
            if(state.getMutedBy(target) != null)
            {
                return "Unmute the account first";
            }

            return checkGrant(state, actor, permissions);
        }

        return null;
    }

    /**
     * Decides whether an invitee may accept its invitation with the role it offers, an invitation as administrator
     * holds only while its inviter could still grant it, so an inviter that lost the right cannot hand it out through
     * an old invitation (the invitee asks for a new one).
     *
     * @param state The space.
     * @param actor The accepting account.
     * @return Why it is refused, null if allowed (or if the account is not invited, which each type decides).
     */
    public static String checkAcceptance(SpaceStateInterface state, PeerAddress actor)
    {
        SpaceInvitation invitation = state.getInvitation(actor);
        if(invitation == null || !invitation.isAdmin())
        {
            return null;
        }

        if(state.getMutedBy(actor) != null)
        {
            return "Muted accounts are not made administrators";
        }

        return checkGrant(state, invitation.by(), invitation.permissions()) == null ? null : "The invitation's administrator role can no longer be given by its inviter; ask for a new invitation";
    }

    /**
     * Decides a ban, unban, mute or unmute. Whoever holds {@link SpacePermission#BAN} restricts accounts it outranks;
     * a mute keeps the account in the space (administrators are demoted before they are muted) and a ban takes it out.
     * Either may end at {@code until}, which must lie after the entry. A restriction is lifted (or a mute changed) only
     * by the owner or by whoever placed it.
     *
     * @param state The space.
     * @param type {@code ban}, {@code unban}, {@code mute} or {@code unmute}.
     * @param actor The acting account.
     * @param target The account acted on.
     * @param until When the ban or mute ends (ms), 0 for never.
     * @param time The entry's time (ms).
     * @return Why it is refused, null if allowed.
     */
    public static String checkRestriction(SpaceStateInterface state, String type, PeerAddress actor, PeerAddress target, long until, long time)
    {
        if(target == null || !has(state, actor, SpacePermission.BAN))
        {
            return "Not allowed to restrict this account";
        }

        if(until < 0 || (until > 0 && until <= time) || (until > 0 && !type.equals("ban") && !type.equals("mute")))
        {
            return "A ban or mute ends after it is placed";
        }

        SpaceRole actorRole = state.roleOf(actor);
        SpaceRole targetRole = state.roleOf(target);
        return switch(type)
        {
            case "ban" -> outranks(actorRole, targetRole) && targetRole != SpaceRole.BANNED ? null : "Not allowed to ban this account";
            case "unban" -> targetRole == SpaceRole.BANNED && (actorRole == SpaceRole.OWNER || actor.equals(state.getBannedBy(target))) ? null :
                    "Administrators lift only the bans they placed";
            case "mute" ->
            {
                if(targetRole == SpaceRole.ADMIN || targetRole == SpaceRole.OWNER || targetRole == SpaceRole.BANNED || !outranks(actorRole, targetRole))
                {
                    yield "Not allowed to mute this account (administrators are demoted first)";
                }

                PeerAddress mutedBy = state.getMutedBy(target);
                yield mutedBy == null || actorRole == SpaceRole.OWNER || actor.equals(mutedBy) ? null : "Administrators change only the mutes they placed";
            }
            case "unmute" -> state.getMutedBy(target) != null && (actorRole == SpaceRole.OWNER || actor.equals(state.getMutedBy(target))) ? null : "Administrators lift only the mutes they placed";
            default -> "Not a restriction";
        };
    }

    /**
     * Decides a deletion, only the owner deletes a space, and only once.
     *
     * @param state The space.
     * @param actor The acting account.
     * @return Why it is refused, null if allowed.
     */
    public static String checkDelete(SpaceStateInterface state, PeerAddress actor)
    {
        return state.roleOf(actor) == SpaceRole.OWNER ? null : "Only the owner deletes the space";
    }

    /**
     * Decides an entry that moderates or pins an item, the actor holds the permission and outranks the item's author.
     *
     * @param state The space.
     * @param actor The acting account.
     * @param author The item's author, as the entry names it.
     * @param itemUuid The item.
     * @param permission The permission the action needs.
     * @param refusal The refusal to give.
     * @return The refusal, null if allowed.
     */
    public static String checkItemAction(SpaceStateInterface state, PeerAddress actor, PeerAddress author, UUID itemUuid, SpacePermission permission, String refusal)
    {
        return itemUuid != null && has(state, actor, permission) && canModerate(state, actor, author) ? null : refusal;
    }
}
