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

package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.bots.ButtonPress;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.NotificationResponse;

import java.util.UUID;

/**
 * Something that happened to a bot, as {@code SocialboxBot.Builder.onUpdate} hands it over: verified and with all its
 * context. Only the components that belong to the type are set.
 *
 * @param type What happened, one of the constants or the name of the {@code InboxMessageType} that arrived.
 * @param key Names the happening, so one handed over again after a crash is recognized. At most 255 characters.
 * @param time When it happened, in milliseconds.
 * @param from Who did it, null if that is not known (a deletion or a reaction in a group chat).
 * @param chat The group chat.
 * @param chatUuid The direct chat.
 * @param board The board.
 * @param mail The inbox message.
 * @param response The answer to a notification.
 * @param message The chat message as it stands now. For an edit, a deletion, a reaction or a read marker it is the
 *                message that was edited, deleted, reacted to or read.
 * @param service What a service message of a group chat says.
 * @param item The board's post or comment as it stands now.
 * @param press The button press.
 * @param command The command the mail or chat message gives this bot, null if it is none.
 */
public record BotUpdate(String type, String key, long time, PeerAddress from, ChatAddress chat, UUID chatUuid, BoardAddress board, Message mail,
                        NotificationResponse response, ChatMessageView message, ChatServiceMessage service, BoardItemView item, ButtonPress press, Command command)
{
    public static final String CHAT_MESSAGE = "chats.message";
    public static final String CHAT_EDITED = "chats.edited";
    public static final String CHAT_DELETED = "chats.deleted";
    public static final String CHAT_REACTION = "chats.reaction";
    public static final String CHAT_SERVICE = "chats.service";
    public static final String DIRECT_MESSAGE = "chats.direct_message";
    public static final String DIRECT_EDITED = "chats.direct_edited";
    public static final String DIRECT_DELETED = "chats.direct_deleted";
    public static final String DIRECT_REACTION = "chats.direct_reaction";
    public static final String DIRECT_READ = "chats.direct_read";
    public static final String BOARD_ITEM = "boards.item";
    public static final String BOARD_EDITED = "boards.edited";
    public static final String BOARD_DELETED = "boards.deleted";
    public static final String PRESS = "bots.press";

    /**
     * A command, written {@code /name arguments} or {@code /name:bot@domain arguments}.
     *
     * @param name The command, in lower case, without the slash.
     * @param arguments What follows it, may be empty.
     */
    public record Command(String name, String arguments)
    {
    }

    /**
     * Creates a new instance of BotUpdate from a mail message.
     *
     * @param type The type of the update (e.g., message type or category).
     * @param key A unique key to identify the update.
     * @param mail The mail message that serves as the source for this update.
     * @param response The notification response associated with this update, if any.
     * @param command The command associated with this update, if any.
     * @return A newly created instance of BotUpdate representing the mail-based update.
     */
    public static BotUpdate ofMail(String type, String key, Message mail, NotificationResponse response, Command command)
    {
        return new BotUpdate(type, key, mail.time(), mail.from(), null, null, null, mail, response, null, null, null, null, command);
    }

    /**
     * Creates a new instance of BotUpdate from a chat message.
     *
     * @param type The type of the update (e.g., message type or category).
     * @param key A unique key to identify the update.
     * @param time The timestamp of when the update occurred.
     * @param from The sender's address associated with the chat message.
     * @param chat The chat address where the message was sent.
     * @param chatUuid The unique identifier for the chat.
     * @param message The chat message content that serves as the source for this update.
     * @param command The command associated with this update, if any.
     * @return A newly created instance of BotUpdate representing the chat-based update.
     */
    public static BotUpdate ofChat(String type, String key, long time, PeerAddress from, ChatAddress chat, UUID chatUuid, ChatMessageView message, Command command)
    {
        return new BotUpdate(type, key, time, from, chat, chatUuid, null, null, null, message, null, null, null, command);
    }

    /**
     * Creates a new instance of BotUpdate from a chat service message.
     *
     * @param key A unique key to identify the update.
     * @param chat The chat address associated with the service message.
     * @param service The chat service message that serves as the source for this update.
     * @return A newly created instance of BotUpdate representing the service message-based update.
     */
    public static BotUpdate ofService(String key, ChatAddress chat, ChatServiceMessage service)
    {
        return new BotUpdate(CHAT_SERVICE, key, service.time(), service.actor(), chat, null, null, null, null, null, service, null, null, null);
    }

    /**
     * Creates a new instance of BotUpdate from a board item.
     *
     * @param type The type of the update (e.g., message type or category).
     * @param key A unique key to identify the update.
     * @param time The timestamp of when the update occurred.
     * @param from The sender's address associated with the board item.
     * @param board The board address where the item was created or updated.
     * @param item The board item view that serves as the source for this update.
     * @return A newly created instance of BotUpdate representing the board-based update.
     */
    public static BotUpdate ofBoard(String type, String key, long time, PeerAddress from, BoardAddress board, BoardItemView item)
    {
        return new BotUpdate(type, key, time, from, null, null, board, null, null, null, null, item, null, null);
    }

    /**
     * Creates a new instance of BotUpdate from a button press event.
     *
     * @param key A unique key to identify the update.
     * @param time The timestamp of when the button press occurred.
     * @param press The ButtonPress object containing details of the button press event,
     */
    public static BotUpdate ofPress(String key, long time, ButtonPress press)
    {
        return new BotUpdate(PRESS, key, time, press.presser(), null, null, null, null, null, null, null, null, press, null);
    }
}
