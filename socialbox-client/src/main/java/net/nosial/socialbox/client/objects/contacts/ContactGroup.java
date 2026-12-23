package net.nosial.socialbox.client.objects.contacts;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;
import java.util.UUID;

/**
 * A named group of contacts, a record of the sealed {@code core.contact_groups} collection named by its id. Writing to
 * a group sends to its members as ordinary recipients, so neither servers nor recipients learn a group was used.
 *
 * @param groupUuid The group.
 * @param name Its name, at most {@link #MAX_NAME} characters.
 * @param members The members' current addresses.
 */
public record ContactGroup(UUID groupUuid, String name, List<PeerAddress> members)
{
    public static final int MAX_NAME = 64;
    public static final int MAX_MEMBERS = 1_000;

    /**
     * Normalizes the list.
     */
    public ContactGroup
    {
        members = members == null ? List.of() : List.copyOf(members);
    }

    /**
     * Returns whether the group has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.groupUuid != null && Validate.text(this.name, MAX_NAME) && this.members.size() <= MAX_MEMBERS &&
                this.members.stream().allMatch(member -> member != null && !member.isHost());
    }
}
