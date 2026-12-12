package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * A board or group chat a server hosts, as its administrators see it. A private space shows only what the server
 * holds of it, which is its address, size and times.
 *
 * @param address The space's address.
 * @param privateSpace Whether it is a private (end-to-end encrypted) space.
 * @param owner Its owner as its log says, null for private spaces.
 * @param listed Whether it is in the directory.
 * @param count The posts of a board or the members of a chat, 0 for private spaces.
 * @param bytes The bytes it counts against its limits.
 * @param withheld Whether the server withheld it.
 * @param created When it was created, in milliseconds.
 */
public record ManagementSpaceInfo(String address, boolean privateSpace, PeerAddress owner, boolean listed, long count, long bytes, boolean withheld, long created)
{
}
