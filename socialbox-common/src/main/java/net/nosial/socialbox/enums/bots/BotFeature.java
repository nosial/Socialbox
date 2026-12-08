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
    UNKNOWN,

    /**
     * Sends and receives mail.
     */
    INBOX,

    /**
     * Sends notifications (as mail of type notification).
     */
    NOTIFICATIONS,

    /**
     * Opens and answers direct chats.
     */
    DIRECT_CHATS,

    /**
     * Takes part in public group chats it is added to.
     */
    GROUPS,

    /**
     * Takes part in public boards it is added to.
     */
    BOARDS,

    /**
     * Stores and shares files.
     */
    FILES,

    /**
     * Visits other servers with its sessions.
     */
    REMOTE,

    /**
     * May be made an administrator of the spaces it is in.
     */
    ADMIN,

    /**
     * Speaks for identities of other networks (aliases).
     */
    ALIASES;
}
