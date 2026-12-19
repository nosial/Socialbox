package net.nosial.socialbox.enums.chats;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum ChatServiceType implements NamedEnumInterface
{
    /**
     * A type this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * The group was created.
     */
    CREATED,

    /**
     * The settings changed. The message says which properties changed and whether the display picture did; if neither,
     * other settings changed.
     */
    SETTINGS_CHANGED,

    /**
     * An account was invited.
     */
    INVITED,

    /**
     * An account joined.
     */
    JOINED,

    /**
     * An account left.
     */
    LEFT,

    /**
     * A moderator removed an account without banning it.
     */
    KICKED,

    /**
     * An account was made an administrator, or its permissions changed.
     */
    PROMOTED,

    /**
     * An administrator was made a plain member.
     */
    DEMOTED,

    /**
     * An account was banned, for good or until a time.
     */
    BANNED,

    /**
     * A ban was lifted.
     */
    UNBANNED,

    /**
     * An account was muted, for good or until a time.
     */
    MUTED,

    /**
     * A mute was lifted.
     */
    UNMUTED,

    /**
     * A message was pinned.
     */
    PINNED,

    /**
     * A message was unpinned.
     */
    UNPINNED,

    /**
     * A moderator removed a message.
     */
    MESSAGE_REMOVED,

    /**
     * A moderator restored a message.
     */
    MESSAGE_RESTORED,

    /**
     * The owner handed the group to another account.
     */
    TRANSFERRED,

    /**
     * The owner deleted the group.
     */
    DELETED
}
