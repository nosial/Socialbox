package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.client.abstracts.AbstractSpaceReplay;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatRecord;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;
import net.nosial.socialbox.objects.chats.ChatState;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class PrivateChatReplay extends AbstractSpaceReplay<ChatRecord, ChatEntry, ChatState>
{
    private final ChatAddress chat;
    private final Signers signers;
    private final Consumer<ChatMessage> folded;
    private final int capacity;
    private final List<ChatServiceMessage> services = new ArrayList<>();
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
     * Returns the service messages of the log's entries, oldest first.
     *
     * @return A copy of them.
     */
    public List<ChatServiceMessage> getServices()
    {
        return List.copyOf(this.services);
    }

    @Override
    protected ChatState empty()
    {
        return ChatState.empty(this.chat);
    }

    @Override
    protected void resetLog()
    {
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
    protected ChatState apply(ChatState state, ChatEntry entry, ChatRecord target)
    {
        try
        {
            ChatMessage message = target == null ? null : target.message();
            String refusal = ChatRules.checkMessageEntry(entry, message == null ? null : new ChatRules.Target(message.author(), message.type(), false));
            if(refusal == null && this.signers.isGenuine(entry.actor(), entry.signer(), entry.time()))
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
    protected void applied(ChatEntry entry, ChatState before)
    {
        this.services.addAll(ChatServiceMessage.of(entry, before));
    }

    @Override
    protected Mark<ChatRecord> mark(PrivateSpaceSession.Opened<ChatRecord> opened)
    {
        ChatMessage message = opened.record().message();
        if(message == null || !this.chat.toString().equals(message.chat()) || !message.verifySignature() || !ChatCache.folds(message.type()) ||
                !message.matches(ChatMessage.encode(opened.record().content())) || !this.signers.isGenuine(message.author(), message.signer(),
                message.time()))
        {
            return null;
        }

        return new Mark<>(opened, message.author(), message.time());
    }

    @Override
    protected void fold(ChatState state, PrivateSpaceSession.Opened<ChatRecord> opened, boolean timely)
    {
        ChatMessage message = opened.record().message();
        // A signed time must fit where the record sits in the origin's order, within the clock skew. A member cannot
        // backdate a message to before a mute or ban, nor date it past one's end (not even with nothing after it,
        // because it cannot be signed later than the origin stored it)
        if(!opened.isStoredAfter(message.time(), ProtocolConstant.MAX_CLOCK_SKEW.getValue()) || !timely)
        {
            return;
        }

        // Bans and mutes that end are decided at the message's time, as every member decides them
        if(ChatRules.checkMessage(state.at(message.time()), message, opened.record().content(), this.cache.target(message.targetUuid()), true) == null)
        {
            this.cache.apply(message, opened.record().content(), opened.modseq());
            if(message.type() == ChatMessageType.MESSAGE && this.folded != null)
            {
                this.folded.accept(message);
            }
        }
    }
}
