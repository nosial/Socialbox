package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;

import java.util.List;

/**
 * What a public chat or board lets a bot do, by the space's signed log.
 *
 * @param role The bot's role, administrator where it takes part.
 * @param permissions The permissions it was given.
 * @param missing The permissions the bot asks for that it was not given.
 */
public record SpaceAccess(SpaceRole role, List<SpacePermission> permissions, List<SpacePermission> missing)
{
    /**
     * Copies the lists.
     */
    public SpaceAccess
    {
        permissions = List.copyOf(permissions);
        missing = List.copyOf(missing);
    }
}
