package net.nosial.socialbox.objects.accounts;

/**
 * What {@code invitationsCreate} returns, which is the invitation and its code.
 *
 * @param invitation The invitation.
 * @param code The code, which the server keeps no copy of.
 */
public record InvitationCreated(Invitation invitation, String code)
{
}
