/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.client.transports;

import net.nosial.socialbox.client.classes.ProxyTunnel;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.TicketProof;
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
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.Flow;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongConsumer;

public final class DataTransferClient implements AutoCloseable
{
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration CHUNK_TIMEOUT = Duration.ofMinutes(10);
    private static final int MAX_ERROR_BODY = 64 * 1024;
    private static final Map<Transfer, AtomicLong> NUMBERS = Collections.synchronizedMap(new WeakHashMap<>());

    private final HttpClient client;
    private final URI endpoint;
    private final ProxyTunnel tunnel;
    private final boolean http3;
    private final Semaphore slots;
    private final int maxTransfers;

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
        this.maxTransfers = maxTransfers;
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
     * Returns how many data requests this client runs at once, the server's {@code max_transfers}.
     *
     * @return The number of slots.
     */
    public int maxTransfers()
    {
        return this.maxTransfers;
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
        HttpRequest request = this.request(transfer, index, HttpRoute.DATA_PUT, sealed).PUT(counted(sealed, sent)).build();
        HttpResponse<byte[]> response = this.send(request, CappedBody.handler(MAX_ERROR_BODY));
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
        HttpRequest request = this.request(transfer, index, HttpRoute.DATA_GET, null).GET().build();
        HttpResponse<byte[]> response = this.send(request, info -> new CappedBody(info.statusCode() == 200 ? maxSize : MAX_ERROR_BODY, info.statusCode() == 200 ? received : ignored -> {}));
        if(response.statusCode() == 200)
        {
            return response.body();
        }

        HttpTransport.requireSuccess(response, true);
        throw new TransportException("Unexpected HTTP " + response.statusCode());
    }

    /**
     * Creates an HTTP request builder for a transfer chunk request. Each one proves the ticket under a number of its own,
     * so a request is never sent twice as it is.
     *
     * @param transfer The transfer whose ticket identifies the data plane operation.
     * @param index The chunk index to send in the request headers.
     * @param route Download or upload.
     * @param body The chunk of an upload, null for a download.
     * @return The request builder.
     */
    private HttpRequest.Builder request(Transfer transfer, long index, HttpRoute route, byte[] body)
    {
        long number = NUMBERS.computeIfAbsent(transfer, ignored -> new AtomicLong()).incrementAndGet();
        byte[] bodyHash = body == null ? TicketProof.emptyHash() : Cryptography.hash(body);
        HttpRequest.Builder builder = this.tunnel != null ? this.tunnel.request(route, body) :
                HttpRequest.newBuilder(this.endpoint).header(HttpHeader.MODE.getName(), route.getMode());
        if(this.http3)
        {
            builder.setOption(HttpOption.H3_DISCOVERY, HttpOption.Http3DiscoveryMode.HTTP_3_URI_ONLY);
        }

        if(body != null)
        {
            builder.header(HttpHeader.BODY_HASH.getName(), Base64Url.encode(bodyHash));
        }

        return builder
                .timeout(CHUNK_TIMEOUT)
                .header(HttpHeader.TICKET.getName(), Base64Url.encode(TicketProof.id(transfer.ticket())))
                .header(HttpHeader.REQUEST.getName(), Long.toString(number))
                .header(HttpHeader.PROOF.getName(), Base64Url.encode(TicketProof.compute(transfer.ticket(), route.getMethod(), route.getMode(), route.getPath(), number,
                        index, null, body == null ? 0 : body.length, bodyHash)))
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

    @Override
    public void close()
    {
        this.client.shutdownNow();
    }
}
