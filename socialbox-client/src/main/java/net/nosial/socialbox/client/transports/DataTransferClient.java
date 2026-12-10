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
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public final class DataTransferClient implements AutoCloseable
{
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration CHUNK_TIMEOUT = Duration.ofMinutes(10);

    private final HttpClient client;
    private final URI endpoint;
    private final ProxyTunnel tunnel;

    /**
     * Creates a data plane client.
     *
     * @param httpEndpoint The server's HTTP endpoint, e.g. {@code https://socialbox.example.com:443}.
     */
    public DataTransferClient(String httpEndpoint)
    {
        this(httpEndpoint, null);
    }

    /**
     * Creates a data plane client, optionally through the account's home server (proxy).
     *
     * @param httpEndpoint The target's HTTP endpoint.
     * @param tunnel The tunnel, null to connect directly.
     */
    public DataTransferClient(String httpEndpoint, ProxyTunnel tunnel)
    {
        this.tunnel = tunnel;
        String base = httpEndpoint.endsWith("/") ? httpEndpoint.substring(0, httpEndpoint.length() - 1) : httpEndpoint;
        this.client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(CONNECT_TIMEOUT).build();
        this.endpoint = URI.create(base + HttpRoute.DATA_PUT.getPath());
    }

    /**
     * Uploads one sealed chunk.
     *
     * @param transfer The upload transfer.
     * @param index The chunk index.
     * @param sealed The sealed chunk, of exactly the size its position requires.
     * @return True if the chunk was stored now, false if an identical upload had already stored it.
     * @throws SocialboxException The server's error (TRANSFER_INVALID once the ticket expired or access ended).
     */
    public boolean put(Transfer transfer, long index, byte[] sealed)
    {
        HttpRequest request = this.request(transfer, index).PUT(HttpRequest.BodyPublishers.ofByteArray(sealed)).build();
        HttpResponse<byte[]> response = this.send(request);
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
     * @param maxSize The largest size the chunk may have; a larger answer is refused before it is kept.
     * @return The sealed chunk.
     * @throws SocialboxException The server's error (TRANSFER_INVALID once the file is gone or access ended).
     */
    public byte[] get(Transfer transfer, long index, long maxSize)
    {
        HttpRequest request = this.request(transfer, index).GET().build();
        HttpResponse<byte[]> response = this.send(request);
        if(response.statusCode() == 200)
        {
            if(response.body().length > maxSize)
            {
                throw new TransportException("The server sent a chunk larger than the file's shape allows");
            }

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
        return (this.tunnel != null ? this.tunnel.request(HttpRoute.DATA_PUT) :
                HttpRequest.newBuilder(this.endpoint).header(HttpHeader.MODE.getName(), HttpRoute.DATA_PUT.getMode()))
                .timeout(CHUNK_TIMEOUT)
                .header(HttpHeader.TICKET.getName(), Base64Url.encode(transfer.ticket()))
                .header(HttpHeader.CHUNK.getName(), Long.toString(index));
    }

    /**
     * Sends an HTTP request and returns the response body as a byte array.
     *
     * @param request The request to send.
     * @return The HTTP response containing the response body bytes.
     * @throws TransportException If the request fails or the current thread is interrupted while waiting for the response.
     */
    private HttpResponse<byte[]> send(HttpRequest request)
    {
        try
        {
            return this.client.send(request, HttpResponse.BodyHandlers.ofByteArray());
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
     * {@inheritDoc}
     */
    @Override
    public void close()
    {
        this.client.close();
    }
}
