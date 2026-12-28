/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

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
     * Someone named the account in a post or comment.
     */
    BOARD_MENTION("boards.mention"),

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
    ACCOUNT_ERASE("account.erase"),

    /**
     * The account key alone replaced the account's recovery key or moved the account away. The notification says until when
     * the recovery code still undoes it.
     */
    ACCOUNT_RECOVERY("account.recovery"),

    /**
     * An administrator deleted the account's password or one-time password.
     */
    ACCOUNT_FACTORS("account.factors"),

    /**
     * The account became an administrator of its server, its permissions changed or its role ended.
     */
    ACCOUNT_ADMINISTRATOR("account.administrator"),

    /**
     * An administrator wrote something to every account of the server.
     */
    ACCOUNT_ANNOUNCEMENT("account.announcement");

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

    /**
     * Returns whether this happens in real time and so reaches devices as an alert ({@code inbox.alert}). Everything
     * else is a notification filed in the mailbox.
     *
     * @return True for an alert.
     */
    public boolean isAlert()
    {
        return this == CHAT_MENTION || this == CHAT_REPLY;
    }

    /**
     * Returns whether an account may unsubscribe from this. The warnings of an account's erasure, of a change to its
     * recovery and of deleted second factors always go out, since whoever holds a stolen session or identity file could otherwise silence them first.
     *
     * @return True unless it always goes out.
     */
    public boolean isUnsubscribable()
    {
        return this != ACCOUNT_ERASE && this != ACCOUNT_RECOVERY && this != ACCOUNT_FACTORS;
    }


    /**
     * Returns the category of a name.
     *
     * @param name The name, may be null.
     * @return The category, null if hosts send none of that name (a bot's own, or a newer server's).
     */
    public static NotificationCategory of(String name)
    {
        for(NotificationCategory category : values())
        {
            if(category.name.equals(name))
            {
                return category;
            }
        }

        return null;
    }
}
