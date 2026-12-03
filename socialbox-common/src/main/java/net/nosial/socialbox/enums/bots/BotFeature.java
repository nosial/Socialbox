package net.nosial.socialbox.enums.bots;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * What a bot may do (bots function set). A bot has a feature only when its server allows it and its owner enables
 * it; its server enforces them on the bot's sessions, and everyone sees them when resolving the bot.
 */
public enum BotFeature implements NamedEnumInterface
{
    /**
     * A feature of a newer protocol minor.
     */
    @JsonEnumDefaultValue
    UNKNOWN("unknown"),

    /**
     * Sends and receives mail.
     */
    INBOX("inbox"),

    /**
     * Sends notifications (as mail of type notification).
     */
    NOTIFICATIONS("notifications"),

    /**
     * Opens and answers direct chats.
     */
    DIRECT_CHATS("direct_chats"),

    /**
     * Takes part in public group chats it is added to.
     */
    GROUPS("groups"),

    /**
     * Takes part in public boards it is added to.
     */
    BOARDS("boards"),

    /**
     * Stores and shares files.
     */
    FILES("files"),

    /**
     * Visits other servers with its sessions.
     */
    REMOTE("remote"),

    /**
     * May be made an administrator of the spaces it is in.
     */
    ADMIN("admin"),

    /**
     * Speaks for identities of other networks (aliases).
     */
    ALIASES("aliases");

    private final String name;

    BotFeature(String name)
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
