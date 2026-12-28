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

package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.objects.chats.ChatCursor;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.ChatInfo;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatRosterChange;
import net.nosial.socialbox.objects.chats.DirectChatInfo;
import net.nosial.socialbox.objects.chats.DirectChatResult;
import net.nosial.socialbox.objects.chats.DirectDelivery;
import net.nosial.socialbox.objects.chats.DirectSignal;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.spaces.JoinRequest;
import net.nosial.socialbox.objects.spaces.SpaceProof;

import java.util.List;
import java.util.UUID;

public final class ChatsMethods
{
    /**
     * The parameters of {@code chatsAck}.
     *
     * @param position The newest position the device stored.
     */
    public record ChatsAck(@Param("position") long position) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code chatsAdmitDirect}.
     *
     * @param recipient The local account, the grant's grantor.
     * @param sender The bot, the grant's grantee.
     * @param chatUuid The chat.
     * @param aliasKey SHA-256 (hex) of the canonical alias the bot speaks for, omitted for none.
     * @param grant The grant.
     */
    public record ChatsAdmitDirect(@Param("recipient") PeerAddress recipient,
                                   @Param("sender") PeerAddress sender,
                                   @Param("chat_uuid") UUID chatUuid,
                                   @Param(value = "alias_key", required = false, maxLength = 64) String aliasKey,
                                   @Param("grant") TrustGrant grant) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code chatsAppend}.
     *
     * @param chat The chat.
     * @param entries The signed entries, oldest first.
     * @param picture The image of the new picture a settings entry names, null if none does.
     */
    public record ChatsAppend(@Param("chat") ChatAddress chat,
                              @Param(value = "entries", maxItems = 64) List<ChatEntry> entries,
                              @Param(value = "picture", required = false) byte[] picture)
            implements MethodParametersInterface<ChatInfo>
    {
    }

    /**
     * The parameters of {@code chatsCloseDirect}.
     *
     * @param chatUuid The chat.
     */
    public record ChatsCloseDirect(@Param("chat_uuid") UUID chatUuid)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code chatsCreate}.
     *
     * @param entry The signed CREATE entry.
     */
    public record ChatsCreate(@Param("entry") ChatEntry entry) implements MethodParametersInterface<ChatInfo>
    {
    }

    /**
     * The parameters of {@code chatsDeleteRequest}.
     */
    public record ChatsDeleteRequest(@Param("chat") ChatAddress chat,
                                     @Param("address") PeerAddress address)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code chatsDeliver}.
     *
     * @param deliveries The envelopes, with their recipient and sender.
     */
    public record ChatsDeliver(@Param(value = "deliveries", maxItems = 64) List<DirectDelivery> deliveries)
            implements MethodParametersInterface<List<DirectChatResult>>
    {
    }

    /**
     * The parameters of {@code chatsDeliverSignal}.
     *
     * @param signals The signals.
     */
    public record ChatsDeliverSignal(
            @Param(value = "signals", maxItems = DirectSignal.MAX_PER_CALL) List<DirectSignal> signals)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code chatsGetLog}.
     *
     * @param chat The chat.
     * @param after The position after which to read, omitted for the start.
     * @param limit The page size, omitted for the server's.
     */
    public record ChatsGetLog(@Param("chat") ChatAddress chat,
                              @Param(value = "after", required = false, min = -1) Long after,
                              @Param(value = "limit", required = false, min = 1) Integer limit)
            implements MethodParametersInterface<List<ChatEntry>>
    {
    }

    /**
     * The parameters of {@code chatsGetMessages}.
     *
     * @param chat The chat.
     * @param messageUuids The messages.
     */
    public record ChatsGetMessages(@Param("chat") ChatAddress chat,
                                   @Param(value = "message_uuids", maxItems = 200) List<UUID> messageUuids)
            implements MethodParametersInterface<List<ChatMessageView>>
    {
    }

    /**
     * The parameters of {@code chatsJoin}.
     *
      * @param change The join or leave, signed by the member.
     */
    public record ChatsJoin(@Param("change") ChatRosterChange change)
            implements MethodParametersInterface<ChatInfo>
    {
    }

    /**
     * The parameters of {@code chatsLeave}.
     *
      * @param change The join or leave, signed by the member.
     */
    public record ChatsLeave(@Param("change") ChatRosterChange change)
            implements MethodParametersInterface<ChatInfo>
    {
    }

    /**
     * The parameters of {@code chatsListChanges}.
     *
     * @param cursors The chats and where the reader stands.
     * @param limit The most changes per chat, omitted for the server's.
     */
    public record ChatsListChanges(@Param(value = "cursors", maxItems = 500) List<ChatCursor> cursors,
                                   @Param(value = "limit", required = false, min = 1) Integer limit)
            implements MethodParametersInterface<List<ChatChanges>>
    {
    }

    /**
     * The parameters of {@code chatsListDirectory}.
     *
     * @param query Text the name or title contains, may be omitted.
     * @param page The page.
     */
    public record ChatsListDirectory(@Param(value = "query", required = false, maxLength = 100) String query,
                                     PageQuery page) implements MethodParametersInterface<Page<ChatInfo>>
    {
    }

    /**
     * The parameters of {@code chatsListDirect}, which takes none.
     */
    public record ChatsListDirect() implements MethodParametersInterface<List<DirectChatInfo>>
    {
    }

    /**
     * The parameters of {@code chatsListFiles}.
     *
     * @param chat The chat.
     * @param before The position before which to read, omitted for the newest.
     * @param limit The page size, omitted for the server's.
     */
    public record ChatsListFiles(@Param("chat") ChatAddress chat,
                                 @Param(value = "before", required = false) Long before,
                                 @Param(value = "limit", required = false) Integer limit)
            implements MethodParametersInterface<List<ChatMessageView>>
    {
    }

    /**
     * The parameters of {@code chatsListHistory}.
     *
     * @param chat The chat.
     * @param before The position before which to read, omitted to read after.
     * @param after The position after which to read, 0 if omitted.
     * @param limit The page size, omitted for the server's.
     */
    public record ChatsListHistory(@Param("chat") ChatAddress chat,
                                   @Param(value = "before", required = false) Long before,
                                   @Param(value = "after", required = false) Long after,
                                   @Param(value = "limit", required = false) Integer limit)
            implements MethodParametersInterface<List<ChatMessageView>>
    {
    }

    /**
     * The parameters of {@code chatsListMembers}.
     *
     * @param chat The chat.
     * @param page The page.
     */
    public record ChatsListMembers(@Param("chat") ChatAddress chat,
                                   PageQuery page) implements MethodParametersInterface<Page<PeerAddress>>
    {
    }

    /**
     * The parameters of {@code chatsListRequests}.
     */
    public record ChatsListRequests(@Param("chat") ChatAddress chat,
                                    @Param(value = "page", required = false) Integer page)
            implements MethodParametersInterface<Page<JoinRequest>>
    {
    }

    /**
     * The parameters of {@code chatsOpenDirect}.
     *
     * @param chatUuid The chat.
     * @param peer The other account.
     * @param aliasKey The key of the alias a bot speaks for in the chat ({@code Alias#key}), omitted for none.
     * @param grant The peer's trust grant to this bot, which a bot that starts a chat shows, omitted for accounts.
     * @param accept True when answering the peer's invitation.
     */
    public record ChatsOpenDirect(
            @Param("chat_uuid") UUID chatUuid,
            @Param("peer") PeerAddress peer,
            @Param(value = "alias_key", required = false, maxLength = 64) String aliasKey,
            @Param(value = "grant", required = false) TrustGrant grant,
            @Param(value = "accept", required = false) Boolean accept)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code chatsRequestJoin}.
     */
    public record ChatsRequestJoin(@Param("chat") ChatAddress chat,
                                   @Param(value = "note", required = false, maxLength = 500) String note)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code chatsResolve}.
     *
     * @param chat The chat.
     */
    public record ChatsResolve(@Param("chat") ChatAddress chat) implements MethodParametersInterface<ChatInfo>
    {
    }

    /**
     * The parameters of {@code chatsSendDirect}.
     *
     * @param envelopes The sealed envelopes.
     */
    public record ChatsSendDirect(@Param(value = "envelopes", maxItems = 64) List<ChatEnvelope> envelopes)
            implements MethodParametersInterface<List<DirectChatResult>>
    {
    }

    /**
     * The parameters of {@code chatsSend}.
     *
     * @param chat The chat.
     * @param message The signed message.
     * @param content The encoded content, omitted for deletions.
     */
    public record ChatsSend(@Param("chat") ChatAddress chat,
                            @Param("message") ChatMessage message,
                            @Param(value = "content", required = false) byte[] content)
            implements MethodParametersInterface<ChatMessageView>
    {
    }

    /**
     * The parameters of {@code chatsSignal}.
     *
     * @param chat A group chat's address, omitted for a direct chat.
     * @param chatUuid A direct chat's id, omitted for a group chat.
     * @param type What it signals, {@code typing} if omitted.
     * @param sealed The sealed signal of a private or direct chat.
     * @param proof A private chat's access proof.
     */
    public record ChatsSignal(
            @Param(value = "chat", required = false, maxLength = Validate.MAX_ADDRESS_LENGTH) String chat,
            @Param(value = "chat_uuid", required = false) UUID chatUuid,
            @Param(value = "type", required = false, maxLength = 32) String type,
            @Param(value = "sealed", required = false, maxLength = DirectSignal.MAX_SEALED) byte[] sealed,
            @Param(value = "proof", required = false) SpaceProof proof)
            implements MethodParametersInterface<Boolean>
    {
    }
}
