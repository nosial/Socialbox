package net.nosial.socialbox.server.classes.rpc;

import net.nosial.socialbox.classes.rpc.RpcState;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.server.interfaces.ConnectionInterface;
import net.nosial.socialbox.server.objects.SessionRow;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionRpcTest
{
    @Test
    public void testReachableOnlyWhileConnected()
    {
        SessionRow session = session();
        assertFalse(SessionRpc.isReachable(session.getUuid()), "an unknown session");
        SessionRpc rpc = SessionRpc.of(session);
        assertFalse(SessionRpc.isReachable(session.getUuid()));

        ConnectionInterface connection = new OpenConnection();
        rpc.receive(RpcState.emptyMessages(), null, connection);
        assertTrue(SessionRpc.isReachable(session.getUuid()));
        SessionRpc.detach(connection, session);
        assertFalse(SessionRpc.isReachable(session.getUuid()), "its RPC side outlives the connection, its client is gone");
    }

    @Test
    public void testReachableBetweenWaitingRequests()
    {
        SessionRow session = session();
        SessionRpc.of(session).await(1);
        assertTrue(SessionRpc.isReachable(session.getUuid()), "the next waiting request is on its way");
    }

    private static SessionRow session()
    {
        return new SessionRow(UUID.randomUUID(), null, null, null, "test", "1", null, null, Set.of(), false, 0, 0, 0, 10_000, 10_000, false);
    }

    private static final class OpenConnection implements ConnectionInterface
    {
        @Override
        public TransportType getTransport()
        {
            return TransportType.TCP;
        }

        @Override
        public void sendEnvelope(SealedEnvelope envelope)
        {
        }

        @Override
        public boolean isOpen()
        {
            return true;
        }

        @Override
        public boolean attach(SessionRow session)
        {
            return true;
        }

        @Override
        public Set<SessionRow> getAttachedSessions()
        {
            return Set.of();
        }
    }
}
