package net.nosial.socialbox.enums.bots;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum BotFeature implements NamedEnumInterface
{
    /**
     * A feature of a newer protocol minor.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Sends and receives mail and shares. Grants, notifications and the invitations of other features reach a bot without it.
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
     * May be made an administrator of a space, which is the only way a bot takes part in one.
     */
    ADMIN,

    /**
     * Speaks for identities of other networks (aliases).
     */
    ALIASES,

    /**
     * Takes part in calls and data tunnels (p2p), where it may already write.
     */
    CALLS;
}
