package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.RpcBatch;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.RpcException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.objects.Peer;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ErrorsTest extends SocialboxTestCase
{
    @Test
    public void testBatchAnswersEachCall()
    {
        for(TransportType transport : new TransportType[]{TransportType.HTTP, TransportType.TCP})
        {
            TestUser alice = this.register("alice", TestServers.COFFEE, transport);
            RpcBatch batch = alice.client().batch();
            RpcBatch.Result<Boolean> first = batch.add(StandardMethod.PING, null, Boolean.class);
            RpcBatch.Result<Peer> missing = batch.add(StandardMethod.PEERS_RESOLVE, AbstractMethods.parameters("peer",
                    randomAddress("nobody", TestServers.COFFEE)), Peer.class);
            RpcBatch.Result<Peer> self = batch.add(StandardMethod.PEERS_RESOLVE, AbstractMethods.parameters("peer", alice.address()), Peer.class);
            batch.send();

            assertTrue(first.get());
            assertFalse(missing.isSuccess());
            RpcException error = assertInstanceOf(RpcException.class, missing.getError());
            assertFalse(error.isTransport());
            assertEquals(StandardMethod.PEERS_RESOLVE.getName(), error.getMethod());
            assertNotNull(self.get());
            assertEquals(alice.address(), self.get().address());

            RpcException single = assertThrows(RpcException.class, () -> alice.client().resolvePeer(randomAddress("nobody", TestServers.COFFEE)));
            assertEquals(missing.getError().getError(), single.getError());
        }
    }

    @Test
    public void testTransportErrorsMapToHttp() throws Exception
    {
        SocialboxClient client = this.anonymous(TestServers.COFFEE, TransportType.HTTP);
        String endpoint = client.getServer().record().getEndpoint(TransportType.HTTP).toString();
        HttpResponse<String> response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(endpoint + "/"))
                .header("Content-Type", "application/vnd.socialbox.sealed").header("Socialbox-Mode", "rpc").POST(HttpRequest.BodyPublishers.ofByteArray(new byte[64])).build(),
                HttpResponse.BodyHandlers.ofString());
        assertTrue(response.statusCode() >= 400, String.valueOf(response.statusCode()));
        assertTrue(response.headers().firstValue("Socialbox-Error").isPresent());

        SocialboxException closed = assertThrows(SocialboxException.class, () ->
        {
            SocialboxClient other = this.anonymous(TestServers.COFFEE, TransportType.HTTP);
            other.close();
            other.ping();
        });
        assertInstanceOf(TransportException.class, closed);
        assertTrue(closed.isTransport());
        assertEquals(StandardError.SERVER_UNAVAILABLE, closed.getError());
    }
}
