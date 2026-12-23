package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.objects.accounts.Invitation;
import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * An open invitation of a server, as its administrators see it. The code is never shown.
 *
 * @param invitation The invitation.
 * @param creator The account that created it, null if it belongs to the server itself.
 */
public record ManagementInvitationEntry(Invitation invitation, PeerAddress creator)
{
}
