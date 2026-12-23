package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.enums.p2p.P2pEnvelopeType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.p2p.P2pCall;
import net.nosial.socialbox.objects.p2p.P2pEnvelope;
import net.nosial.socialbox.server.objects.SessionRow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CallsTest
{
    private final String scope = "calls-test-" + UUID.randomUUID();
    private final UUID callUuid = UUID.randomUUID();

    @BeforeEach
    public void defaults()
    {
        Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
    }

    @Test
    public void aFlooderLosesOnlyItsOwnEnvelopes()
    {
        SessionRow flooder = this.join(null);
        SessionRow caller = this.join(null);
        SessionRow callee = this.join(null);
        Calls.signal(caller, this.scope, true, null, null, List.of(this.directed(callee)));
        for(int i = 0; i < 20; i++)
        {
            List<P2pEnvelope> burst = new ArrayList<>();
            for(int j = 0; j < 16; j++)
            {
                burst.add(this.directed(callee));
            }

            Calls.signal(flooder, this.scope, true, null, null, burst);
        }

        List<Object> kept = Calls.read(Calls.callTopic(this.scope, callee.getUuid()), "p2p", 0, 1000).items();
        int max = Configuration.getP2pConfiguration().mailboxMax();
        assertEquals(1 + max / 4, kept.size(), "the caller's offer and the flooder's share");
    }

    @Test
    public void eachSessionKeepsItsOwnSettingsAndControls()
    {
        SessionRow moderator = this.join(null);
        SessionRow member = this.join(null);
        Calls.signal(moderator, this.scope, true, null, null, List.of(this.broadcast(P2pEnvelopeType.SETTINGS), this.broadcast(P2pEnvelopeType.CONTROL)));
        for(int i = 0; i < 300; i++)
        {
            Calls.signal(member, this.scope, true, null, null, List.of(this.broadcast(P2pEnvelopeType.SETTINGS), this.broadcast(P2pEnvelopeType.CONTROL)));
        }

        P2pCall call = Calls.get(this.scope);
        assertEquals(3, call.settings().size(), "each session's latest and the starting join");
        assertEquals(P2pEnvelopeType.JOIN, call.settings().getLast().type());
        assertEquals(1 + 16, call.controls().size(), "the moderator's control outlives the member's junk");
    }

    @Test
    public void oneNetworkCannotFillTheCall()
    {
        int max = Configuration.getP2pConfiguration().maxCallSessionsPerNetwork();
        for(int i = 0; i < max; i++)
        {
            this.join("203.0.113.7");
        }

        SocialboxException refused = assertThrows(SocialboxException.class, () -> this.join("203.0.113.7"));
        assertEquals(StandardError.P2P_CALL_FULL, refused.getError());
        assertTrue(Calls.isParticipant(this.scope, this.join("198.51.100.1").getUuid()), "another network still gets in");
    }

    private SessionRow join(String network)
    {
        SessionRow session = new SessionRow(UUID.randomUUID(), null, null, null, "test", "1", null, null, Set.of(), false, 0, 0, 0, 10_000, 10_000, false);
        Calls.signal(session, this.scope, true, null, network, List.of(this.broadcast(P2pEnvelopeType.JOIN)));
        return session;
    }

    private P2pEnvelope broadcast(P2pEnvelopeType type)
    {
        return new P2pEnvelope(this.scope, this.callUuid, type, null, null, null, 0, null, new byte[64], null, 0, 0);
    }

    private P2pEnvelope directed(SessionRow to)
    {
        return new P2pEnvelope(this.scope, this.callUuid, P2pEnvelopeType.SIGNAL, null, to.getUuid(),
                new TypedKey(Algorithm.ML_DSA_65, new byte[Algorithm.ML_DSA_65.getPublicKeyLength()]), 0, null, new byte[64], null, 0, 0);
    }
}
