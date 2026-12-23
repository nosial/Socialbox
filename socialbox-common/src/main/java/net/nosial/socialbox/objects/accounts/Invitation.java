package net.nosial.socialbox.objects.accounts;

import java.util.UUID;

/**
 * An invitation to register on a server with registration off, as its creator sees it. Its code is shown only once, by
 * {@link InvitationCreated}.
 *
 * @param invitationUuid The invitation's identifier.
 * @param maxUses How many accounts may register with it, 0 for any number.
 * @param uses How many did.
 * @param expires When its code stops working, in milliseconds, 0 for never.
 * @param created When it was created, in milliseconds.
 */
public record Invitation(UUID invitationUuid, long maxUses, long uses, long expires, long created)
{
}
