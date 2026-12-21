package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.InboxCryptography;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import net.nosial.socialbox.objects.protocol.PeerAttestation;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class ReliabilityTest extends SocialboxTestCase
{
    @Test
    public void testForgedPeerAttestationIsIgnored() throws Exception
    {
        HttpClient http = HttpClient.newHttpClient();
        String endpoint = this.anonymous(this.home, TransportType.HTTP).getServer().record().getEndpoint(TransportType.HTTP);
        String forged = PeerAttestation.create(this.remote, this.home, "ffff", "GET", "/ping", null, 60_000, SigningKeyPair.generate()).toHeader();
        for(String header : List.of("garbage", forged))
        {
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(endpoint + "/ping"))
                    .header(HttpHeader.PEER.getName(), header).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
        }

        TestUser alice = this.register("alice", this.home, TransportType.HTTP);
        assertTrue(alice.client().ping());
    }

    @Test
    public void testCursorBeyondHeadIsReset()
    {
        TestUser alice = this.register("alice", this.home, TransportType.HTTP);
        UpdatePage page = alice.client().updates().poll(List.of(UpdateCursor.of(UpdateStreams.INBOX, Long.MAX_VALUE / 2)), null, null)
                .streams().getFirst();
        assertTrue(page.reset());
        assertTrue(page.cursor() < Long.MAX_VALUE / 2);
    }

    @Test
    public void testRemoteResendIsDeliveredOnce() throws Exception
    {
        TestUser alice = this.register("alice", this.home);
        TestUser carol = this.register("carol", this.remote);
        Generation generation = alice.client().resolveAccountState(carol.address()).getCurrentGeneration();
        UUID id = Uuids.generate();
        Message message = new Message(InboxMessageType.MAIL, id, id, alice.address(), List.of(carol.address()), null, null, "Once", 5, null, null,
                Map.of(), null, null);
        MessageSummary summary = new MessageSummary(InboxMessageType.MAIL, alice.address(), "Once", 5, null, 0, id, id, null, null);
        Delivery delivery = InboxCryptography.seal(alice.address(), alice.client().getIdentityKeyPair(), carol.address(), generation.encryptionKey(),
                generation.number(), summary, message, alice.client().transparency().witness(carol.address(), null));
        alice.client().inbox().send(List.of(delivery));
        alice.client().inbox().send(List.of(delivery));
        List<MailboxEntry> received = eventually(() -> carol.client().inbox().sync(), entries -> !entries.isEmpty());
        assertEquals(1, received.size());
        Thread.sleep(3_000);
        assertEquals(0, carol.client().inbox().sync().size(), "the resend was not delivered again");
    }
}
