package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.RpcException;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RateLimitsTest extends SocialboxTestCase
{
    @Test
    public void testReadingIsGenerous()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE, TransportType.HTTP);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        for(int i = 0; i < 600; i++)
        {
            alice.client().resolvePeer(bob.address());
        }

        PeerAddress nobody = randomAddress("nobody", TestServers.COFFEE);
        List<Peer> peers = alice.client().resolvePeers(List.of(bob.address(), nobody, alice.address()));
        assertEquals(bob.address(), peers.get(0).address());
        assertNull(peers.get(1));
        assertNotNull(peers.get(2));
    }

    @Test
    public void testInvitationsPerPair()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        int refused = 0;
        for(int i = 0; i < 25; i++)
        {
            var result = alice.client().inbox().send(new MailDraft(InboxMessageType.BOARD_REQUEST, List.of(bob.address()), null, null, "Let me in " + i,
                    null, Map.of("board", "!" + uniqueName("club") + "@coffee.com"), null, null, null, null, null));
            refused += (int) result.results().stream().filter(entry -> entry.error() == StandardError.RATE_LIMITED.getCode()).count();
        }

        assertTrue(refused >= 5, "refused " + refused);
        assertTrue(alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Hi", "Plain mail")).results().stream()
                .allMatch(entry -> entry.error() == 0));
    }
}
