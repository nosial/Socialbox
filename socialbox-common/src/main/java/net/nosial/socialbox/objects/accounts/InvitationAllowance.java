package net.nosial.socialbox.objects.accounts;

/**
 * What the calling account may still invite on its server.
 *
 * @param allowed Whether it may create an invitation now.
 * @param available When the account is old enough to invite, in milliseconds, 0 if its age does not matter.
 * @param open Its open invitations.
 * @param maxOpen How many it may have open, 0 for any number.
 * @param maxUses How many uses each may have, 0 for any number.
 * @param remaining How many more accounts it may invite in the current period, null for any number.
 * @param resets When the period ends and the count starts again, in milliseconds, 0 if none runs.
 */
public record InvitationAllowance(boolean allowed, long available, long open, long maxOpen, long maxUses, Long remaining, long resets)
{
}
