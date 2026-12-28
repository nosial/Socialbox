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

package net.nosial.socialbox.enums;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum EventType implements NamedEnumInterface
{
    /**
     * An event of a newer server this implementation does not know. Clients advance their cursor past it and tell
     * nobody; servers never send it.
     */
    @JsonEnumDefaultValue
    UNKNOWN("unknown.unknown"),

    /**
     * The account log grew. Data: the new AccountLogHead; sessions fetch the entries with getAccountLog.
     */
    ACCOUNT_LOG("account.log"),

    /**
     * Files of the account changed as the server sees them (an upload completed, a file was deleted). Data: the
     * FileChange list.
     */
    FILES_CHANGED("files.changed"),

    /**
     * The account's incoming settings changed (which types of messages it accepts). Data: the new {@code InboxSettings}.
     */
    INBOX_SETTINGS("inbox.settings"),

    /**
     * An outgoing delivery was delivered or failed for good. Data: the DeliveryStatus list.
     */
    INBOX_DELIVERY("inbox.delivery"),

    /**
     * Direct chat events this account sent could not be delivered and were given up (refused for good, or past their
     * lifetime). Data: the DirectChatResult list, each with the event and the error.
     */
    CHAT_DELIVERY("chats.delivery"),

    /**
     * A board of this server the account owns or administers changed (an entry was appended). Data: the BoardNotice.
     */
    BOARD_CHANGED("boards.changed"),

    /**
     * Someone pressed a button of this bot's content. Data: the ButtonPress. Only bots receive it.
     */
    BOTS_PRESS("bots.press"),

    /**
     * The account's erasure was scheduled or cancelled. Data: {@code {erase_at}}, the time it happens, 0 once
     * cancelled. Every session shows it, so an erasure nobody asked for is seen in time to cancel it.
     */
    SETTINGS_ERASE("settings.erase"),

    /**
     * A profile field, the display picture or anything else {@code peersResolve} answers with changed. No data; whoever
     * hears it resolves the account again. On an account's own stream it covers every field, on the streams others follow
     * only what they may see.
     */
    PROFILE_CHANGED("profile.changed"),

    /**
     * The account's reach settings, password or one-time passwords changed. No data; sessions that show them read them again.
     */
    SETTINGS_CHANGED("settings.changed");

    private final String name;

    EventType(String name)
    {
        this.name = name;
    }

    /**
     * Returns the event name.
     *
     * @return The event name.
     */
    @Override
    public String getName()
    {
        return this.name;
    }

}
