package net.nosial.socialbox.server.classes.streams;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.Calls;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.interfaces.UpdateStreamProviderInterface;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.Set;

public final class P2pStream implements UpdateStreamProviderInterface
{
    @Override
    public boolean accepts(String stream)
    {
        return UpdateStreams.P2P.equals(stream) || (stream != null && stream.startsWith(UpdateStreams.P2P_CALL_PREFIX));
    }

    @Override
    public boolean isTransient()
    {
        return true;
    }

    @Override
    public String open(SessionRow session, UpdateCursor cursor, String method)
    {
        if(UpdateStreams.P2P.equals(cursor.stream()))
        {
            return UpdateHub.topic(UpdateStreams.P2P, OwnStreams.requireAccount(session));
        }

        // Only the sessions in the call follow it, and a private scope's proof was checked when the session joined
        String scope = scope(cursor.stream());
        if(!Calls.isParticipant(scope, session.getUuid()))
        {
            throw new SocialboxException(StandardError.P2P_CALL_NOT_FOUND, "The session is in no call of this scope");
        }

        return Calls.callTopic(scope, session.getUuid());
    }

    @Override
    public long head(SessionRow session, String stream)
    {
        return Calls.head(topic(session, stream));
    }

    @Override
    public UpdatePage read(SessionRow session, String stream, long after, int limit, Set<String> types)
    {
        return Calls.read(topic(session, stream), stream, after, limit);
    }

    /**
     * Returns the topic of the mailbox a stream follows.
     *
     * @param session The session.
     * @param stream The stream.
     * @return The topic.
     */
    private static String topic(SessionRow session, String stream)
    {
        return UpdateStreams.P2P.equals(stream) ? UpdateHub.topic(UpdateStreams.P2P, OwnStreams.requireAccount(session)) :
                Calls.callTopic(scope(stream), session.getUuid());
    }

    /**
     * Returns the scope of a call's stream.
     *
     * @param stream The stream.
     * @return The scope, a space of this server.
     */
    private static String scope(String stream)
    {
        return Spaces.requireHosted(stream.substring(UpdateStreams.P2P_CALL_PREFIX.length())).toString();
    }
}
