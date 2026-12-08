package net.nosial.socialbox.classes;

import net.nosial.socialbox.enums.chats.ChatEntityType;
import net.nosial.socialbox.enums.HotlinkType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatEntity;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds the accounts a chat message's text mentions, {@code @alice@coffee.com} and the plain {@code alice@coffee.com}
 * alike. They are the account hotlinks of the text (section 2.8) outside URLs and code, so a board, chat, item or file
 * hotlink is never a mention. Each becomes a {@code mention} entity and an entry of the content's {@code mentions},
 * which is what a public group's origin notifies, and what a private group's members notify each other of.
 */
public final class ChatMentions
{
    /**
     * A mention found in a text.
     */
    private record Span(int start, int end, PeerAddress address)
    {
    }

    /**
     * Returns the accounts a text mentions, in order and each once.
     *
     * @param text The text, may be null.
     * @return The accounts.
     */
    public static List<PeerAddress> find(String text)
    {
        List<PeerAddress> found = new ArrayList<>();
        for(Span span : spans(text, List.of()))
        {
            if(!found.contains(span.address()))
            {
                found.add(span.address());
            }
        }

        return found;
    }

    /**
     * Returns content with the accounts its text mentions added to its {@code mentions} and marked as mention
     * entities, within the protocol's limits. Spans other entities already cover (links, code, mentions) are left as
     * they are; content without text is returned unchanged.
     *
     * @param content The content, may be null.
     * @return The content with its mentions.
     */
    public static ChatContent withMentions(ChatContent content)
    {
        if(content == null || content.text() == null || content.text().isEmpty())
        {
            return content;
        }

        List<Span> spans = spans(content.text(), content.entities());
        if(spans.isEmpty())
        {
            return content;
        }

        Set<PeerAddress> mentions = new LinkedHashSet<>(content.mentions());
        List<ChatEntity> entities = new ArrayList<>(content.entities());
        for(Span span : spans)
        {
            if(entities.size() >= ProtocolConstant.CHATS_MAX_ENTITIES.getValue())
            {
                break;
            }

            if(!mentions.contains(span.address()) && mentions.size() >= ProtocolConstant.CHATS_MAX_MENTIONS.getValue())
            {
                continue;
            }

            mentions.add(span.address());
            entities.add(new ChatEntity(ChatEntityType.MENTION, span.start(), span.end() - span.start(), null, span.address()));
        }

        if(mentions.size() == content.mentions().size() && entities.size() == content.entities().size())
        {
            return content;
        }

        return new ChatContent(content.type(), content.text(), entities, List.copyOf(mentions), content.items(), content.forward(), content.reaction(),
                content.key(), content.epoch(), content.alias());
    }

    /**
     * Finds the mentions of a text outside links and outside spans existing entities cover.
     */
    private static List<Span> spans(String text, List<ChatEntity> entities)
    {
        List<Span> spans = new ArrayList<>();
        if(text == null || text.isEmpty())
        {
            return spans;
        }

        List<int[]> covered = new ArrayList<>();
        for(ChatEntity entity : entities)
        {
            if(entity != null && (entity.type() == ChatEntityType.LINK || entity.type() == ChatEntityType.CODE || entity.type() == ChatEntityType.PRE ||
                    entity.type() == ChatEntityType.MENTION || entity.type() == ChatEntityType.COMMAND))
            {
                covered.add(new int[]{entity.offset(), entity.offset() + entity.length()});
            }
        }

        for(Hotlink.Found found : Hotlink.scan(text))
        {
            int start = found.offset();
            int end = start + found.length();
            if(found.link().target() instanceof PeerAddress address && found.link().type() == HotlinkType.ACCOUNT && !address.isHost() &&
                    covered.stream().noneMatch(range -> start < range[1] && end > range[0]))
            {
                spans.add(new Span(start, end, address));
            }
        }

        return spans;
    }
}
