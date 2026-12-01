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
    UNKNOWN("unknown", FunctionSet.UNKNOWN, InboxKind.UNKNOWN),

    /**
     * Plain mail: a subject, text and HTML parts and attachments.
     */
    MAIL("inbox.mail", FunctionSet.INBOX, InboxKind.MESSAGE),

    /**
     * Things shared with the recipient without a mail body: files and media, contacts, boards and chats. The
     * shareables travel as the message's items.
     */
    SHARE("inbox.share", FunctionSet.INBOX, InboxKind.SHARE),

    /**
     * An invitation to a private board, carrying the board's secrets for the invitee.
     */
    BOARD_INVITE("board.invite", FunctionSet.BOARD, InboxKind.INVITATION),

    /**
     * The new secrets of a private board after members were removed, for the remaining members.
     */
    BOARD_REKEY("board.rekey", FunctionSet.BOARD, InboxKind.SYSTEM),

    /**
     * A notification from a host or a bot: a title, an excerpt, the people it is about, a link and actions. Messages
     * of one thread stack together, and the recipient can unsubscribe from the thread.
     */
    NOTIFICATION("inbox.notification", FunctionSet.INBOX, InboxKind.NOTIFICATION),

    /**
     * The answer to a notification of a bot: the action the recipient chose, or that it unsubscribed.
     */
    RESPONSE("inbox.response", FunctionSet.INBOX, InboxKind.SYSTEM),

    /**
     * An invitation to a chat: a direct chat's id and key, or a private group's secrets, or a public group's address.
     */
    CHAT_INVITE("chat.invite", FunctionSet.CHAT, InboxKind.INVITATION),

    /**
     * New secrets of a private group chat for its remaining members, or its owner secret for a new owner.
     */
    CHAT_REKEY("chat.rekey", FunctionSet.CHAT, InboxKind.SYSTEM),

    /**
     * The refusal of a direct chat invitation.
     */
    CHAT_DECLINE("chat.decline", FunctionSet.CHAT, InboxKind.SYSTEM),

    /**
     * A request to join a private board, sent to a member (the one who shared it); members who manage members answer
     * with an invitation.
     */
    BOARD_REQUEST("board.request", FunctionSet.BOARD, InboxKind.INVITATION),

    /**
     * A request to join a private group chat, sent to a member (the one who shared it).
     */
    CHAT_REQUEST("chat.request", FunctionSet.CHAT, InboxKind.INVITATION),

    /**
     * A trust grant handed to the account it trusts (section 14); the grantee keeps it and presents it.
     */
    CONTACT_GRANT("core.grant", FunctionSet.CORE, InboxKind.SYSTEM);

    private final String name;
    private final FunctionSet functionSet;
    private final InboxKind kind;

    InboxMessageType(String name, FunctionSet functionSet, InboxKind kind)
    {
        this.name = name;
        this.functionSet = functionSet;
        this.kind = kind;
    }

    /**
     * Returns the kind every message of this type is delivered as.
     *
     * @return The kind.
     */
    public InboxKind getKind()
    {
        return this.kind;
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
