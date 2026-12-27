package net.nosial.socialbox.server.classes.streams;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.interfaces.UpdateStreamProviderInterface;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.Set;

public final class InboxStream implements UpdateStreamProviderInterface
{
    @Override
    public boolean accepts(String stream)
    {
        return UpdateStreams.INBOX.equals(stream);
    }

    @Override
    public String open(SessionRow session, UpdateCursor cursor, String method)
    {
        return UpdateHub.topic(UpdateStreams.INBOX, OwnStreams.requireAccount(session));
    }

    @Override
    public long head(SessionRow session, String stream)
    {
        return InboxManager.head(OwnStreams.requireAccount(session));
    }

    @Override
    public UpdatePage read(SessionRow session, String stream, long after, int limit, Set<String> types)
    {
        return OwnStreams.page(stream, after, InboxManager.list(OwnStreams.requireAccount(session), after, limit));
    }
}
