package net.nosial.socialbox.server.classes.streams;

import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.objects.chats.ChatCursor;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.ChatAccess;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.interfaces.UpdateStreamProviderInterface;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ChatStream implements UpdateStreamProviderInterface
{
    @Override
    public boolean accepts(String stream)
    {
        return stream != null && !stream.isEmpty() && stream.charAt(0) == ChatAddress.PREFIX;
    }

    @Override
    public String open(SessionRow session, UpdateCursor cursor, String method)
    {
        return ChatAccess.require(session, cursor.stream(), cursor.proof(), method).toString();
    }

    @Override
    public long head(SessionRow session, String stream)
    {
        ChatAddress chat = ChatAddress.parse(stream);
        return chat.isPrivate() ? PrivateSpaceManager.head(chat) : Math.max(0, ChatManager.modseq(chat));
    }

    @Override
    public Map<String, Long> heads(SessionRow session, List<String> streams)
    {
        Map<String, Long> heads = new HashMap<>();
        List<ChatAddress> open = new ArrayList<>();
        for(String stream : streams)
        {
            ChatAddress chat = ChatAddress.parse(stream);
            if(chat.isPrivate())
            {
                heads.put(stream, PrivateSpaceManager.head(chat));
            }
            else
            {
                open.add(chat);
            }
        }

        ChatManager.modseqs(open).forEach((chat, modseq) -> heads.put(chat, Math.max(0, modseq)));
        return heads;
    }

    @Override
    public UpdatePage read(SessionRow session, String stream, long after, int limit, Set<String> types)
    {
        ChatAddress chat = ChatAddress.parse(stream);
        if(chat.isPrivate())
        {
            return SpaceStreams.sealed(chat, after, limit);
        }

        List<ChatChanges> changes = ChatManager.changes(List.of(new ChatCursor(chat, after)), session.getAddress(), limit);
        ChatChanges first = changes.isEmpty() ? null : changes.getFirst();
        return first == null ? SpaceStreams.changes(stream, after, null, true, after, false) :
                SpaceStreams.changes(stream, after, first, first.isEmpty(), first.cursor(), first.more());
    }

    @Override
    public List<UpdatePage> reads(SessionRow session, Map<String, Long> after, int limit, Set<String> types)
    {
        List<ChatCursor> cursors = new ArrayList<>();
        after.forEach((stream, position) ->
        {
            ChatAddress chat = ChatAddress.parse(stream);
            if(!chat.isPrivate())
            {
                cursors.add(new ChatCursor(chat, position));
            }
        });

        Map<String, ChatChanges> changes = new HashMap<>();
        if(!cursors.isEmpty())
        {
            ChatManager.changes(cursors, session.getAddress(), limit).forEach(change -> changes.put(change.chat().toString(), change));
        }

        List<UpdatePage> pages = new ArrayList<>(after.size());
        after.forEach((stream, position) ->
        {
            ChatAddress chat = ChatAddress.parse(stream);
            ChatChanges change = changes.get(chat.toString());
            pages.add(chat.isPrivate() ? SpaceStreams.sealed(chat, position, limit) : change == null ?
                    SpaceStreams.changes(stream, position, null, true, position, false) :
                    SpaceStreams.changes(stream, position, change, change.isEmpty(), change.cursor(), change.more()));
        });
        return pages;
    }

    @Override
    public List<String> joined(SessionRow session, int limit)
    {
        return session.getAddress() == null ? List.of() : ChatManager.joinedChats(session.getAddress(), limit);
    }
}
