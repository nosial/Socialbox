package net.nosial.socialbox.client.transports;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.client.interfaces.TransportInterface;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.protocol.HttpEnvelopes;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.HttpRoute;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.protocol.Envelope;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.protocol.TransportError;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.server.ServerInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

public class HttpTransportTest
{
    private final byte[] clientToServer = Cryptography.randomBytes(Cryptography.KEY_LENGTH);
    private final byte[] serverToClient = Cryptography.randomBytes(Cryptography.KEY_LENGTH);
    private final AtomicReference<String> mode = new AtomicReference<>("ok");
    private final CountDownLatch hanging = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);
    private HttpServer server;
    private HttpTransport transport;

    @BeforeEach
    public void start() throws IOException
    {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext(HttpRoute.INFO.getPath(), this::info);
        this.server.createContext(HttpRoute.RPC.getPath(), this::rpc);
        this.server.start();
        this.transport = new HttpTransport("http://127.0.0.1:" + this.server.getAddress().getPort());
    }

    @AfterEach
    public void stop()
    {
        this.transport.close();
        this.server.stop(0);
    }

    @Test
    public void testInformation()
    {
        assertEquals("example.com", this.transport.getInformation().domain());
    }

    @Test
    public void testSend()
    {
        List<SealedEnvelope> received = new java.util.ArrayList<>();
        this.transport.setListener(new TransportInterface.Listener()
        {
            @Override
            public void onEnvelope(SealedEnvelope envelope)
            {
                received.add(envelope);
            }

            @Override
            public void onError(long ref, SocialboxException error)
            {
                throw new AssertionError(error);
            }
        });

        UUID session = UUID.randomUUID();
        SealedEnvelope request = Envelope.seal(EnvelopeHeader.now(EnvelopeType.MESSAGES, session, 9), this.clientToServer,
                "[]".getBytes(StandardCharsets.UTF_8), new byte[]{3});
        this.transport.send(request, 0);

        assertEquals(1, received.size());
        assertEquals(EnvelopeType.MESSAGES, received.getFirst().header().type());
        Envelope opened = Envelope.open(received.getFirst(), this.serverToClient);
        assertArrayEquals("echo:[]:".getBytes(StandardCharsets.UTF_8), opened.body());

        this.transport.send(request, 1500);
        assertArrayEquals("echo:[]:1500".getBytes(StandardCharsets.UTF_8), Envelope.open(received.get(1), this.serverToClient).body());

        this.mode.set("nothing");
        this.transport.send(request, 0);
        assertEquals(2, received.size());
    }

    @Test
    public void testErrors()
    {
        SealedEnvelope request = Envelope.seal(EnvelopeHeader.now(EnvelopeType.MESSAGES, UUID.randomUUID(), 1), this.clientToServer, new byte[0], null);

        this.mode.set("rate-limited");
        SocialboxException limited = assertThrows(SocialboxException.class, () -> this.transport.send(request, 0));
        assertEquals(StandardError.TOO_MANY_REQUESTS, limited.getError());
        assertEquals(Map.of("retry_after", 7L), limited.getData());

        this.mode.set("tampered");
        SocialboxException tampered = assertThrows(SocialboxException.class, () -> this.transport.send(request, 0));
        assertEquals(StandardError.RPC_BAD_REQUEST, tampered.getError());
    }

    @Test
    public void testClosingEndsARequestInFlight() throws InterruptedException
    {
        this.mode.set("hang");
        try
        {
            Thread.ofVirtual().start(() -> assertThrows(RuntimeException.class, this.transport::getInformation));
            this.hanging.await();
            assertTimeoutPreemptively(Duration.ofSeconds(5), this.transport::close);
        }
        finally
        {
            this.release.countDown();
        }
    }

    private void info(HttpExchange exchange) throws IOException
    {
        if(this.mode.get().equals("hang"))
        {
            this.hanging.countDown();
            try
            {
                this.release.await();
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
        }

        SigningKeyPair host = SigningKeyPair.generate();
        ServerInfo information = ServerInfo.create("example.com", CryptographyParameters.DEFAULT,
                List.of(new HostKey(host.publicKey(), 0)), List.of(TransportType.HTTP), List.of(), ServerProperty.defaults(), null, host, List.of());
        this.respond(exchange, 200, Map.of(HttpHeader.CONTENT_TYPE.getName(), Protocol.CONTENT_TYPE_JSON), Codec.encode(Encoding.JSON, information));
    }

    private void rpc(HttpExchange exchange) throws IOException
    {
        byte[] payload = exchange.getRequestBody().readAllBytes();
        if(!Protocol.CONTENT_TYPE_SEALED.equals(exchange.getRequestHeaders().getFirst(HttpHeader.CONTENT_TYPE.getName())) ||
                !HttpRoute.RPC.getMode().equals(exchange.getRequestHeaders().getFirst(HttpHeader.MODE.getName())))
        {
            this.error(exchange, StandardError.BAD_REQUEST, Map.of());
            return;
        }

        EnvelopeHeader header = HttpEnvelopes.fromHeaders(name -> exchange.getRequestHeaders().getFirst(name));
        if(this.mode.get().equals("tampered"))
        {
            header = new EnvelopeHeader(header.version(), header.type(), header.sessionUuid(), header.seq() + 1, header.time());
        }

        Envelope request;
        try
        {
            request = Envelope.open(new SealedEnvelope(header, payload), this.clientToServer);
        }
        catch(CryptographyException e)
        {
            // As on a server, a request that does not open is a malformed request
            this.error(exchange, StandardError.RPC_BAD_REQUEST, Map.of());
            return;
        }

        switch(this.mode.get())
        {
            case "nothing" -> this.respond(exchange, 204, Map.of(), null);
            case "rate-limited" -> this.error(exchange, StandardError.TOO_MANY_REQUESTS, Map.of(HttpHeader.RETRY_AFTER.getName(), "7"));
            default ->
            {
                String wait = exchange.getRequestHeaders().getFirst(HttpHeader.WAIT.getName());
                byte[] body = ("echo:" + new String(request.body(), StandardCharsets.UTF_8) + ":" + (wait == null ? "" : wait)).getBytes(StandardCharsets.UTF_8);
                SealedEnvelope response = Envelope.seal(EnvelopeHeader.now(EnvelopeType.MESSAGES, header.sessionUuid(), 1), this.serverToClient, body, null);
                Map<String, String> headers = new LinkedHashMap<>(HttpEnvelopes.toHeaders(response.header()));
                headers.put(HttpHeader.CONTENT_TYPE.getName(), Protocol.CONTENT_TYPE_SEALED);
                this.respond(exchange, 200, headers, response.payload());
            }
        }
    }

    private void error(HttpExchange exchange, StandardError error, Map<String, String> headers) throws IOException
    {
        Map<String, String> all = new LinkedHashMap<>(headers);
        all.put(HttpHeader.ERROR.getName(), Integer.toString(error.getCode()));
        all.put(HttpHeader.CONTENT_TYPE.getName(), Protocol.CONTENT_TYPE_JSON);
        this.respond(exchange, error.getHttpStatus(), all, Codec.encode(Encoding.JSON, new TransportError(error.getCode(), error.name(), 0, null)));
    }

    private void respond(HttpExchange exchange, int status, Map<String, String> headers, byte[] body) throws IOException
    {
        headers.forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
        exchange.sendResponseHeaders(status, body == null ? -1 : body.length);
        if(body != null)
        {
            try(OutputStream output = exchange.getResponseBody())
            {
                output.write(body);
            }
        }

        exchange.close();
    }
}
