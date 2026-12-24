package net.nosial.socialbox.objects.spaces;

import java.util.List;

/**
 * What the origin of a private space holds for a member that wants to go on from an epoch.
 *
 * @param epoch The epoch the slots are for. Without a slot it is the first epoch after the one asked from, or that one when it is
 *              the newest.
 * @param base The epoch whose member secret the tags of that epoch's slots derive from, 0 for the first epoch.
 * @param current The newest epoch.
 * @param slots The slots that have one of the tags asked for.
 */
public record SpaceKeys(long epoch, long base, long current, List<SpaceKeySlot> slots)
{
    /**
     * Normalizes the slots.
     */
    public SpaceKeys
    {
        slots = slots == null ? List.of() : List.copyOf(slots);
    }
}
