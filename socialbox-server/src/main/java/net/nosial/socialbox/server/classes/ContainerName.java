package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.server.enums.ContainerType;
import net.nosial.socialbox.interfaces.AddressInterface;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;

import net.nosial.socialbox.classes.Uuids;

import java.util.UUID;

public final class ContainerName
{
    /**
     * Returns the type of a container name.
     *
     * @param container The name.
     * @return The type, or null if the name is not a container.
     */
    public static ContainerType typeOf(String container)
    {
        if(board(container) != null)
        {
            return ContainerType.BOARD;
        }

        if(chat(container) != null)
        {
            return ContainerType.CHAT;
        }

        return direct(container) != null ? ContainerType.DIRECT : null;
    }

    /**
     * Returns whether a container belongs to a private space (a private board or group chat), whose content its host
     * cannot read.
     *
     * @param container The name.
     * @return True for a private space.
     */
    public static boolean isPrivateSpace(String container)
    {
        return AddressInterface.tryParse(container) instanceof SpaceAddressInterface space && space.isPrivate();
    }

    /**
     * Returns the board a container names.
     *
     * @param container The name.
     * @return The board, or null if it names none.
     */
    public static BoardAddress board(String container)
    {
        return container != null && !container.isEmpty() && container.charAt(0) == BoardAddress.PREFIX &&
                AddressInterface.tryParse(container) instanceof BoardAddress address ? address : null;
    }

    /**
     * Returns the group chat a container names.
     *
     * @param container The name.
     * @return The chat, or null if it names none.
     */
    public static ChatAddress chat(String container)
    {
        return container != null && !container.isEmpty() && container.charAt(0) == ChatAddress.PREFIX &&
                AddressInterface.tryParse(container) instanceof ChatAddress address ? address : null;
    }

    /**
     * Returns the direct chat a container names.
     *
     * @param container The name.
     * @return The chat's UUID, or null if it names none.
     */
    public static UUID direct(String container)
    {
        if(container == null || container.length() != 36 || container.indexOf('@') >= 0)
        {
            return null;
        }

        try
        {
            UUID uuid = Uuids.parse(container);
            return uuid.toString().equals(container) ? uuid : null;
        }
        catch(IllegalArgumentException e)
        {
            return null;
        }
    }
}
