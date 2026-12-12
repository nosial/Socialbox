package net.nosial.socialbox.client.transports;

import net.nosial.socialbox.client.classes.ProxyTunnel;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.HttpRoute;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.objects.transfer.Transfer;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpOption;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import java.util.concurrent.Semaphore;
import java.util.function.LongConsumer;

public final class DataTransferClient implements AutoCloseable
{
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration CHUNK_TIMEOUT = Duration.ofMinutes(10);

    private final HttpClient client;
    private final URI endpoint;
    private final ProxyTunnel tunnel;
    private final boolean http3;
    private final Semaphore slots;

    /**
     * Creates a data plane client, optionally through the account's home server (proxy).
     *
     * @param httpEndpoint The target's HTTP endpoint.
     * @param tunnel The tunnel, null to connect directly.
     * @param maxTransfers The most data requests to run at once, the server's {@code max_transfers}.
     */
    public DataTransferClient(String httpEndpoint, ProxyTunnel tunnel, int maxTransfers)
    {
        this(httpEndpoint, tunnel, maxTransfers, false);
    }

    /**
     * Creates a data plane client that follows its RPC transport. Over HTTP/3, transfers run as parallel streams of one
     * connection, and over HTTP/1.1 each takes a connection of its own.
     *
     * @param httpEndpoint The target's HTTP endpoint.
     * @param tunnel The tunnel, null to connect directly. A tunnel always uses HTTP/1.1.
     * @param maxTransfers The most data requests to run at once, the server's {@code max_transfers}.
     * @param http3 Whether to use HTTP/3, as the RPC does.
     */
    public DataTransferClient(String httpEndpoint, ProxyTunnel tunnel, int maxTransfers, boolean http3)
    {
        this.http3 = http3 && tunnel == null;
        this.tunnel = tunnel;
        this.slots = new Semaphore(maxTransfers, true);
        String base = httpEndpoint.endsWith("/") ? httpEndpoint.substring(0, httpEndpoint.length() - 1) : httpEndpoint;
        this.client = HttpClient.newBuilder().version(this.http3 ? HttpClient.Version.HTTP_3 : HttpClient.Version.HTTP_1_1).connectTimeout(CONNECT_TIMEOUT).build();
        this.endpoint = URI.create(base + HttpRoute.DATA_PUT.getPath());
    }

    /**
     * Takes one of the slots that keep this client within the server's {@code max_transfers}, waiting for one to free.
     * Take it before reading or sealing a chunk, so waiting transfers hold no chunk in memory, and give it back with
     * {@link #release()}.
     */
    public void acquire()
    {
        this.slots.acquireUninterruptibly();
    }

    /**
     * Gives back a slot taken with {@link #acquire()}.
     */
    public void release()
    {
        this.slots.release();
    }

    /**
     * Uploads one sealed chunk.
     *
     * @param transfer The upload transfer.
     * @param index The chunk index.
     * @param sealed The sealed chunk, of exactly the size its position requires.
     * @param sent Told how many bytes of the body went out, piece by piece, on an HTTP client thread.
     * @return True if the chunk was stored now, false if an identical upload had already stored it.
     * @throws SocialboxException The server's error (TRANSFER_INVALID once the ticket expired or access ended).
     */
    public boolean put(Transfer transfer, long index, byte[] sealed, LongConsumer sent)
    {
        HttpRequest request = this.request(transfer, index).PUT(counted(sealed, sent)).build();
        HttpResponse<byte[]> response = this.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if(response.statusCode() == 201 || response.statusCode() == 200)
        {
            return response.statusCode() == 201;
        }

        HttpTransport.requireSuccess(response, true);
        throw new TransportException("Unexpected HTTP " + response.statusCode());
    }

    /**
     * Downloads one sealed chunk.
     *
     * @param transfer The download transfer.
     * @param index The chunk index.
     * @param maxSize The largest size the chunk may have; the download stops as soon as the body grows past it.
     * @param received Told how many bytes of the body arrived, piece by piece, on an HTTP client thread.
     * @return The sealed chunk.
     * @throws SocialboxException The server's error (TRANSFER_INVALID once the file is gone or access ended).
     */
    public byte[] get(Transfer transfer, long index, int maxSize, LongConsumer received)
    {
        HttpRequest request = this.request(transfer, index).GET().build();
        HttpResponse<byte[]> response = this.send(request, info -> info.statusCode() == 200 ? new CappedBody(maxSize, received) : HttpResponse.BodySubscribers.ofByteArray());
        if(response.statusCode() == 200)
        {
            return response.body();
        }

        HttpTransport.requireSuccess(response, true);
        throw new TransportException("Unexpected HTTP " + response.statusCode());
    }

    /**
     * Creates an HTTP request builder for a transfer chunk request.
     *
     * @param transfer The transfer whose ticket identifies the data plane operation.
     * @param index The chunk index to send in the request headers.
     * @return The request builder configured with the chunk timeout, transfer ticket, and chunk index headers.
     */
    private HttpRequest.Builder request(Transfer transfer, long index)
    {
        HttpRequest.Builder builder = this.tunnel != null ? this.tunnel.request(HttpRoute.DATA_PUT) :
                HttpRequest.newBuilder(this.endpoint).header(HttpHeader.MODE.getName(), HttpRoute.DATA_PUT.getMode());
        if(this.http3)
        {
            builder.setOption(HttpOption.H3_DISCOVERY, HttpOption.Http3DiscoveryMode.HTTP_3_URI_ONLY);
        }

        return builder
                .timeout(CHUNK_TIMEOUT)
                .header(HttpHeader.TICKET.getName(), Base64Url.encode(transfer.ticket()))
                .header(HttpHeader.CHUNK.getName(), Long.toString(index));
    }

    /**
     * Sends an HTTP request.
     *
     * @param request The request to send.
     * @param handler How the response body is read.
     * @return The HTTP response.
     * @throws TransportException If the request fails or the current thread is interrupted while waiting for the response.
     */
    private HttpResponse<byte[]> send(HttpRequest request, HttpResponse.BodyHandler<byte[]> handler)
    {
        try
        {
            return this.client.send(request, handler);
        }
        catch(IOException e)
        {
            throw new TransportException(String.format("Data request to %s failed: %s", this.endpoint, e.getMessage()), e);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new TransportException("Interrupted during a data request", e);
        }
    }

    /**
     * Returns a body publisher for a chunk that reports each piece as the HTTP client takes it to send, keeping the
     * exact Content-Length the server requires.
     *
     * @param body The chunk.
     * @param sent Told each piece's size.
     * @return The publisher.
     */
    private static HttpRequest.BodyPublisher counted(byte[] body, LongConsumer sent)
    {
        HttpRequest.BodyPublisher inner = HttpRequest.BodyPublishers.ofByteArray(body);
        return new HttpRequest.BodyPublisher()
        {
            @Override
            public long contentLength()
            {
                return body.length;
            }

            @Override
            public void subscribe(Flow.Subscriber<? super ByteBuffer> subscriber)
            {
                inner.subscribe(new Flow.Subscriber<>()
                {
                    @Override
                    public void onSubscribe(Flow.Subscription subscription)
                    {
                        subscriber.onSubscribe(subscription);
                    }

                    @Override
                    public void onNext(ByteBuffer item)
                    {
                        int size = item.remaining();
                        subscriber.onNext(item);
                        sent.accept(size);
                    }

                    @Override
                    public void onError(Throwable throwable)
                    {
                        subscriber.onError(throwable);
                    }

                    @Override
                    public void onComplete()
                    {
                        subscriber.onComplete();
                    }
                });
            }
        };
    }

    /**
     * Reads a chunk's body into a buffer of the largest size it may have, cancelling the response as soon as more
     * arrives, so a server cannot make the client hold more than one chunk.
     */
    private static final class CappedBody implements HttpResponse.BodySubscriber<byte[]>
    {
        private final CompletableFuture<byte[]> body = new CompletableFuture<>();
        private final byte[] buffer;
        private final LongConsumer received;
        private Flow.Subscription subscription;
        private int size;

        /**
         * Creates the reader.
         *
         * @param maxSize The largest size the body may have.
         * @param received Told each piece's size.
         */
        private CappedBody(int maxSize, LongConsumer received)
        {
            this.buffer = new byte[maxSize];
            this.received = received;
        }

        @Override
        public CompletionStage<byte[]> getBody()
        {
            return this.body;
        }

        @Override
        public void onSubscribe(Flow.Subscription subscription)
        {
            this.subscription = subscription;
            subscription.request(Long.MAX_VALUE);
        }

        @Override
        public void onNext(List<ByteBuffer> items)
        {
            for(ByteBuffer item : items)
            {
                if(this.body.isDone())
                {
                    return;
                }

                int length = item.remaining();
                if(length > this.buffer.length - this.size)
                {
                    this.subscription.cancel();
                    this.body.completeExceptionally(new IOException("The server sent a chunk larger than the file's shape allows"));
                    return;
                }

                item.get(this.buffer, this.size, length);
                this.size += length;
                this.received.accept(length);
            }
        }

        @Override
        public void onError(Throwable throwable)
        {
            this.body.completeExceptionally(throwable);
        }

        @Override
        public void onComplete()
        {
            this.body.complete(this.size == this.buffer.length ? this.buffer : Arrays.copyOf(this.buffer, this.size));
        }
    }

    @Override
    public void close()
    {
        this.client.close();
    }
}
