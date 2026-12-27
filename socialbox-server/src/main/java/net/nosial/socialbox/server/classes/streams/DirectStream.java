package net.nosial.socialbox.server.classes.streams;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.objects.chats.DirectPull;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.interfaces.UpdateStreamProviderInterface;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.ArrayList;
import java.util.Set;

public final class DirectStream implements UpdateStreamProviderInterface
{
    @Override
    public boolean accepts(String stream)
    {
        return UpdateStreams.DIRECT.equals(stream);
    }

    @Override
    public String open(SessionRow session, UpdateCursor cursor, String method)
    {
        return UpdateHub.topic(UpdateStreams.DIRECT, OwnStreams.requireAccount(session));
    }

    @Override
    public long head(SessionRow session, String stream)
    {
        return DirectChatManager.head(OwnStreams.requireAccount(session));
    }

    @Override
    public UpdatePage read(SessionRow session, String stream, long after, int limit, Set<String> types)
    {
        DirectPull pull = DirectChatManager.pull(OwnStreams.requireAccount(session), after, limit);
        return new UpdatePage(stream, after, new ArrayList<>(pull.envelopes()), Math.max(after, pull.cursor()), pull.more(), false, pull.floor(), null);
    }
}
