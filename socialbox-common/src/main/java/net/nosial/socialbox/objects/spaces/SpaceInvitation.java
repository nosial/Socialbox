package net.nosial.socialbox.objects.spaces;

import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.Set;

/**
 * A pending invitation to a space, as its log recorded it: who invited, and the role the invitee gets by accepting
 * (a member, or an administrator with permissions the inviter could grant).
 *
 * @param by The inviting account.
 * @param role {@link SpaceRole#MEMBER} or {@link SpaceRole#ADMIN}.
 * @param permissions The administrator permissions, empty for a member.
 */
public record SpaceInvitation(PeerAddress by, SpaceRole role, Set<SpacePermission> permissions)
{
    /**
     * Normalizes the permissions.
     */
    public SpaceInvitation
    {
        permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
    }

    /**
     * Returns whether the invitation makes the invitee an administrator.
     *
     * @return True for an administrator invitation.
     */
    public boolean isAdmin()
    {
        return this.role == SpaceRole.ADMIN;
    }
}
