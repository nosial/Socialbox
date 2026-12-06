package net.nosial.socialbox.enums.notifications;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum NotificationCommand implements NamedEnumInterface
{
    /**
     * Accepts an invitation to a chat.
     */
    CHAT_JOIN("chats.join"),

    /**
     * Declines an invitation to a chat.
     */
    CHAT_DECLINE("chats.decline"),

    /**
     * Accepts an invitation to a board.
     */
    BOARD_JOIN("boards.join"),

    /**
     * Declines an invitation to a board.
     */
    BOARD_DECLINE("boards.decline");

    private final String name;

    NotificationCommand(String name)
    {
        this.name = name;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getName()
    {
        return this.name;
    }
}
