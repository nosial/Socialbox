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

package net.nosial.socialbox.enums.inbox;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum InboxMessageType implements NamedEnumInterface
{
    /**
     * A type this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN("unknown", FunctionSet.UNKNOWN, InboxCategory.UNKNOWN),

    /**
     * Mail, with a subject, a Rich markup body and attachments.
     */
    MAIL("inbox.mail", FunctionSet.INBOX, InboxCategory.MESSAGE),

    /**
     * Things shared with the recipient without a mail body: files and media, contacts, boards and chats. The
     * shareables travel as the message's items.
     */
    SHARE("inbox.share", FunctionSet.INBOX, InboxCategory.SHARE),

    /**
     * An invitation to a private board, carrying the board's secrets for the invitee.
     */
    BOARD_INVITE("boards.invite", FunctionSet.BOARDS, InboxCategory.INVITATION),

    /**
     * A notification from a host or a bot: a title, an excerpt, the people it is about, a link and actions. Messages
     * of one thread stack together, and the recipient can unsubscribe from the thread.
     */
    NOTIFICATION("inbox.notification", FunctionSet.INBOX, InboxCategory.NOTIFICATION),

    /**
     * The answer to a notification of a bot: the action the recipient chose, or that it unsubscribed.
     */
    RESPONSE("inbox.response", FunctionSet.INBOX, InboxCategory.SYSTEM),

    /**
     * An invitation to a chat: a direct chat's id and key, or a private group's secrets, or a public group's address.
     */
    CHAT_INVITE("chats.invite", FunctionSet.CHATS, InboxCategory.INVITATION),

    /**
     * The refusal of a direct chat invitation.
     */
    CHAT_DECLINE("chats.decline", FunctionSet.CHATS, InboxCategory.SYSTEM),

    /**
     * A request to join a private board, sent to a member (the one who shared it); members who manage members answer
     * with an invitation.
     */
    BOARD_REQUEST("boards.request", FunctionSet.BOARDS, InboxCategory.INVITATION),

    /**
     * A request to join a private group chat, sent to a member (the one who shared it).
     */
    CHAT_REQUEST("chats.request", FunctionSet.CHATS, InboxCategory.INVITATION),

    /**
     * A trust grant handed to the account it trusts; the grantee keeps it and presents it.
     */
    CONTACT_GRANT("core.grant", FunctionSet.CORE, InboxCategory.SYSTEM),

    /**
     * The sender's account moved; the content is its log, ending in the move.
     */
    ACCOUNT_MOVED("core.moved", FunctionSet.CORE, InboxCategory.SYSTEM),

    /**
     * Asks a moved account's keeper device to host one of its files again.
     */
    FILE_REQUEST("files.request", FunctionSet.FILES, InboxCategory.SYSTEM),

    /**
     * A request for first contact from someone who knows the address but holds no pass of the account. The
     * recipient's server seals it with its host key, and the requester's contact pass inside proves who asks.
     */
    CONTACT_REQUEST("core.request", FunctionSet.CORE, InboxCategory.INVITATION),

    /**
     * A read receipt for mail that asked for one, sent only when the reader agrees.
     */
    RECEIPT("inbox.receipt", FunctionSet.INBOX, InboxCategory.SYSTEM),

    /**
     * A device alert, such as a mention or a reply in a group chat, sent by the chat's host or, in a private chat, by
     * the message's author.
     */
    ALERT("inbox.alert", FunctionSet.INBOX, InboxCategory.ALERT);

    private final String name;
    private final FunctionSet functionSet;
    private final InboxCategory category;

    InboxMessageType(String name, FunctionSet functionSet, InboxCategory category)
    {
        this.name = name;
        this.functionSet = functionSet;
        this.category = category;
    }

    /**
     * Returns the category every message of this type is delivered as.
     *
     * @return The category.
     */
    public InboxCategory getCategory()
    {
        return this.category;
    }

    /**
     * Returns the type name, e.g. {@code inbox.mail}.
     *
     * @return The name.
     */
    @Override
    public String getName()
    {
        return this.name;
    }

    /**
     * Returns the function set that defines the type.
     *
     * @return The function set.
     */
    public FunctionSet getFunctionSet()
    {
        return this.functionSet;
    }
}
