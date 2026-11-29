package net.nosial.socialbox.objects.spaces;


/**
 * The secrets of one epoch of a private space. Every member holds the member secret; the owner and administrators who
 * manage members also hold the administrator secret.
 *
 * @param epoch The epoch, from 1.
 * @param member The member secret (32 bytes).
 * @param admin The administrator secret (32 bytes), null for plain members.
 */
public record SpaceSecrets(long epoch, byte[] member, byte[] admin)
{
}
