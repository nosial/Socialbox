package net.nosial.socialbox.objects.p2p;

/**
 * What a device of a group call sends and how many receivers it serves.
 *
 * @param send Whether it sends media, false for a listener.
 * @param directSlots How many receivers it serves its own media to.
 * @param forwardSlots How many receivers it forwards each other stream to.
 */
public record P2pCapacity(boolean send, int directSlots, int forwardSlots)
{
    public static final int MAX_SLOTS = 1_000;

    /**
     * Returns whether the slots are within bounds.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.directSlots >= 0 && this.directSlots <= MAX_SLOTS && this.forwardSlots >= 0 && this.forwardSlots <= MAX_SLOTS;
    }
}
