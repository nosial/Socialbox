package net.nosial.socialbox.objects.spaces;

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * A request to join a public board or group chat that takes members by invitation. Its administrators who manage
 * members see the requests and answer one with an invitation, or dismiss it.
 *
 * @param address The account that asks.
 * @param note What it wrote, null if nothing.
 * @param created When it asked (ms).
 */
public record JoinRequest(PeerAddress address, String note, long created)
{
    /**
     * The longest note.
     */
    public static final int MAX_NOTE = 500;
}
