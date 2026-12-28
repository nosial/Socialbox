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

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.client.abstracts.AbstractSpaceReplay;
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatRecord;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatService;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;
import net.nosial.socialbox.objects.chats.ChatState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

public final class PrivateChatReplay extends AbstractSpaceReplay<ChatRecord, ChatEntry, ChatState>
{
    private final ChatAddress chat;
    private final Signers signers;
    private final Consumer<ChatMessage> folded;
    private final int capacity;
    private final List<ChatMessageView> serviceViews = new ArrayList<>();
    private final Map<Long, List<ChatServiceMessage>> services = new LinkedHashMap<>();
    private ChatCache cache;

    /**
     * Creates the replay of a private chat.
     *
     * @param chat The chat.
     * @param signers Tells genuine signers.
     * @param folded Told each message (of type MESSAGE) folded, may be null.
     * @param capacity The most messages kept.
     */
    public PrivateChatReplay(ChatAddress chat, Signers signers, Consumer<ChatMessage> folded, int capacity)
    {
        this(chat, signers, folded, capacity, () -> -1);
    }

    /**
     * Creates the replay of a private chat.
     *
     * @param chat The chat.
     * @param signers Tells genuine signers.
     * @param folded Told each message (of type MESSAGE) folded, may be null.
     * @param capacity The most messages kept.
     * @param pinned The seq of the head this account pinned, -1 for none.
     */
    public PrivateChatReplay(ChatAddress chat, Signers signers, Consumer<ChatMessage> folded, int capacity, LongSupplier pinned)
    {
        super(pinned);
        this.chat = chat;
        this.signers = signers;
        this.folded = folded;
        this.capacity = capacity;
        this.cache = new ChatCache(capacity);
    }

    /**
     * Returns the messages folded.
     *
     * @return The cache.
     */
    public ChatCache getCache()
    {
        return this.cache;
    }

    /**
     * Returns the messages the rules allow, with the service messages the log's entries make among them.
     *
     * @param state The state.
     * @return The messages, oldest first.
     */
    public List<ChatMessageView> views(ChatState state)
    {
        List<ChatMessageView> views = this.cache.views(state);
        views.addAll(this.serviceViews);
        views.sort(Comparator.comparingLong(ChatMessageView::seq));
        return views;
    }

    /**
     * Returns what the service messages say by their position.
     *
     * @return A copy of them.
     */
    public Map<Long, List<ChatServiceMessage>> getServices()
    {
        return Map.copyOf(this.services);
    }

    @Override
    protected ChatState empty()
    {
        return ChatState.empty(this.chat);
    }

    @Override
    protected void resetLog()
    {
        this.serviceViews.clear();
        this.services.clear();
    }

    @Override
    protected void resetFold()
    {
        this.cache = new ChatCache(this.capacity);
    }

    @Override
    protected ChatEntry entry(ChatRecord record)
    {
        return record.entry();
    }

    @Override
    protected long seq(ChatEntry entry)
    {
        return entry.seq();
    }

    @Override
    protected UUID actedOn(ChatEntry entry)
    {
        return entry.messageUuid();
    }

    @Override
    protected PeerAddress target(ChatEntry entry)
    {
        return entry.target();
    }

    @Override
    protected long time(ChatEntry entry)
    {
        return entry.time();
    }

    @Override
    protected UUID writtenUuid(ChatRecord record)
    {
        ChatMessage message = record.message();
        return message != null && message.type() == ChatMessageType.MESSAGE && message.verifySignature() ? message.messageUuid() : null;
    }

    @Override
    protected ChatState take(ChatState state, ChatEntry entry, ChatRecord target, boolean checkSigner)
    {
        try
        {
            ChatMessage message = target == null ? null : target.message();
            String refusal = ChatRules.checkMessageEntry(entry, message == null ? null : new ChatRules.Target(message.author(), message.type(), false));
            if(refusal == null && (!checkSigner || this.isSigned(this.signers, entry)))
            {
                return state.apply(entry);
            }
        }
        catch(TransportException e)
        {
            // This is not a verdict on the entry, so the replay stops here instead of building a view without it
            throw e;
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException ignored)
        {
            // Ignored by every member, because the rules do not allow it
        }

        return null;
    }

    @Override
    protected void applied(ChatEntry entry, long modseq, ChatState before)
    {
        ChatServiceMessage service = ChatServiceMessage.of(entry, before);
        if(service != null)
        {
            this.serviceViews.add(ChatMessageView.of(new ChatService(entry, null), modseq, modseq).withAuthor(AuthorStatus.VERIFIED));
            this.services.put(modseq, List.of(service));
        }
    }

    @Override
    protected SignedInterface signed(ChatRecord record)
    {
        return record.entry() != null ? record.entry() : record.message();
    }

    @Override
    protected Mark<ChatRecord> mark(PrivateSpaceSession.Opened<ChatRecord> opened)
    {
        ChatMessage message = opened.record().message();
        if(message == null || !this.chat.toString().equals(message.chat()) || !message.verifySignature() || !ChatCache.folds(message.type()) ||
                !message.matches(ChatMessage.encode(opened.record().content())))
        {
            return null;
        }

        AuthorStatus status = this.signers.statusOf(message.author(), message.signer(), message.time(), this.standingsOf(message.signer()));
        ChatContent content = opened.record().content();
        if(content != null)
        {
            status = this.witnessed(message.author(), status, content.logHead());
        }

        return status == null ? null : new Mark<>(opened, message.author(), message.time(), status);
    }

    @Override
    protected void fold(ChatState state, Mark<ChatRecord> mark, boolean timely)
    {
        PrivateSpaceSession.Opened<ChatRecord> opened = mark.opened();
        ChatMessage message = opened.record().message();
        if(!mark.status().isProven() && message.type() != ChatMessageType.MESSAGE)
        {
            return;
        }

        if(!opened.isStoredAfter(message.time(), ProtocolConstant.MAX_CLOCK_SKEW.getValue()) || !timely)
        {
            return;
        }

        // Bans and mutes that end are decided at the message's time, as every member decides them
        if(ChatRules.checkMessage(state.at(message.time()), message, opened.record().content(), this.cache.target(message.targetUuid()), true) == null)
        {
            this.cache.apply(message, opened.record().content(), opened.modseq(), mark.status());
            if(message.type() == ChatMessageType.MESSAGE && this.folded != null && mark.status().isProven())
            {
                this.folded.accept(message);
            }
        }
    }
}
