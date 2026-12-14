package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.Set;

public interface ConnectionInterface
{
    /**
     * Returns the transport of the connection.
     *
     * @return The transport.
     */
    TransportType getTransport();

    /**
     * Pushes an envelope to the client. Envelopes are dropped if the connection is closed.
     *
     * @param envelope The sealed envelope.
     */
    void sendEnvelope(SealedEnvelope envelope);

    /**
     * Returns whether the connection is still open.
     *
     * @return True if open.
     */
    boolean isOpen();

    /**
     * Returns whether the connection takes a push now, which it does while open and not holding back data its client
     * has not read yet.
     * A push that cannot go waits instead of being dropped, and goes once the connection drains.
     *
     * @return True if a push may be sent.
     */
    default boolean canSend()
    {
        return this.isOpen();
    }

    /**
     * Remembers that a session sent a request on this connection.
     *
     * @param session The session.
     * @return True if the session was not attached before.
     */
    boolean attach(SessionRow session);

    /**
     * Returns the sessions that sent requests on this connection.
     *
     * @return A snapshot of the attached sessions.
     */
    Set<SessionRow> getAttachedSessions();
}
