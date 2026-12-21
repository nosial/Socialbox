package net.nosial.socialbox.enums.notifications;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum NotificationCategory implements NamedEnumInterface
{
    /**
     * The account was mentioned in a chat.
     */
    CHAT_MENTION("chats.mention"),

    /**
     * Someone replied to the account's message in a chat.
     */
    CHAT_REPLY("chats.reply"),

    /**
     * The account was invited to a chat.
     */
    CHAT_INVITED("chats.invited"),

    /**
     * The account's role in a chat changed.
     */
    CHAT_ROLE("chats.role"),

    /**
     * The account was banned from a chat.
     */
    CHAT_BANNED("chats.banned"),

    /**
     * The account's ban from a chat was lifted.
     */
    CHAT_UNBANNED("chats.unbanned"),

    /**
     * The account was muted in a chat.
     */
    CHAT_MUTED("chats.muted"),

    /**
     * The account's mute in a chat was lifted.
     */
    CHAT_UNMUTED("chats.unmuted"),

    /**
     * A chat was handed to the account.
     */
    CHAT_TRANSFER("chats.transfer"),

    /**
     * Someone asks to join a chat the account manages.
     */
    CHAT_REQUEST("chats.request"),

    /**
     * Someone replied to the account's comment on a board.
     */
    BOARD_REPLY("boards.reply"),

    /**
     * Someone commented on a discussion the account takes part in.
     */
    BOARD_COMMENT("boards.comment"),

    /**
     * A moderator removed the account's item.
     */
    BOARD_REMOVED("boards.removed"),

    /**
     * A moderator restored the account's item.
     */
    BOARD_RESTORED("boards.restored"),

    /**
     * The account was invited to a board.
     */
    BOARD_INVITED("boards.invited"),

    /**
     * The account's role on a board changed.
     */
    BOARD_ROLE("boards.role"),

    /**
     * The account was banned from a board.
     */
    BOARD_BANNED("boards.banned"),

    /**
     * The account was muted on a board.
     */
    BOARD_MUTED("boards.muted"),

    /**
     * The account's mute on a board was lifted.
     */
    BOARD_UNMUTED("boards.unmuted"),

    /**
     * The account's ban from a board was lifted.
     */
    BOARD_UNBANNED("boards.unbanned"),

    /**
     * A board was handed to the account.
     */
    BOARD_TRANSFER("boards.transfer"),

    /**
     * Someone reported content or an account this account answers for (as a space's owner or administrator, or as
     * an operator of the server).
     */
    REPORTS_RECEIVED("reports.received"),

    /**
     * The account's erasure was scheduled; the notification says when, and that any of its sessions may cancel it.
     */
    ACCOUNT_ERASE("account.erase");

    private final String name;

    NotificationCategory(String name)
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
