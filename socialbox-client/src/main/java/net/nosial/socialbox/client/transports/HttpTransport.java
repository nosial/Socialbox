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

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.client.classes.ProxyTunnel;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.protocol.HttpEnvelopes;
import net.nosial.socialbox.client.interfaces.TransportInterface;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.HttpRoute;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.interfaces.CodedEnumInterface;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.protocol.TransportError;
import net.nosial.socialbox.objects.server.ServerHello;
import net.nosial.socialbox.objects.server.ServerInfo;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpOption;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalLong;

public final class HttpTransport implements TransportInterface
{
    private static final int MAX_BODY = ProtocolConstant.MAX_FRAME_SIZE.getInt() + 1;
    private static final Duration TIMEOUT = Duration.ofMillis(SocialboxClient.DEFAULT_TIMEOUT);
    private static final Duration H3_CONNECT_TIMEOUT = Duration.ofSeconds(3);

    private final HttpClient client;
    private final String baseUrl;
    private final ProxyTunnel tunnel;
    private final TransportType type;
    private volatile boolean closed;
    private volatile Listener listener;

    /**
     * Creates an HTTP transport.
     *
     * @param endpoint The base URL, e.g. {@code https://socialbox.example.com}.
     */
    public HttpTransport(String endpoint)
    {
        this(endpoint, null);
    }

    /**
     * Creates an HTTP transport, optionally through the account's home server (proxy). Every request then goes to the
     * home server's {@code /} in mode {@code proxy}, which forwards it to the target.
     *
     * @param endpoint The target's HTTP endpoint.
     * @param tunnel The tunnel, null to connect directly.
     */
    public HttpTransport(String endpoint, ProxyTunnel tunnel)
    {
        this(endpoint, tunnel, TransportType.HTTP);
    }

    /**
     * Creates an HTTP transport over HTTP/1.1 ({@link TransportType#HTTP}) or HTTP/3 ({@link TransportType#HTTP3}).
     * Both carry the same requests. HTTP/3 never quietly falls back to TCP, so a network that blocks UDP fails the
     * connect and the client moves on to its next transport.
     *
     * @param endpoint The target's HTTP endpoint.
     * @param tunnel The tunnel, null to connect directly.
     * @param type The transport.
     */
    public HttpTransport(String endpoint, ProxyTunnel tunnel, TransportType type)
    {
        this.type = type;
        this.client = HttpClient.newBuilder().connectTimeout(type == TransportType.HTTP3 ? H3_CONNECT_TIMEOUT : TIMEOUT)
                .version(type == TransportType.HTTP3 ? HttpClient.Version.HTTP_3 : HttpClient.Version.HTTP_1_1).build();
        this.baseUrl = endpoint.endsWith("/") ? endpoint.substring(0, endpoint.length() - 1) : endpoint;
        this.tunnel = tunnel;
    }

    @Override
    public TransportType getType()
    {
        return this.type;
    }

    @Override
    public ServerInfo getInformation()
    {
        HttpResponse<byte[]> response = this.send(this.request(HttpRoute.INFO, null, null), TIMEOUT);
        requireSuccess(response);
        return Codec.decode(Encoding.JSON, response.body(), ServerInfo.class);
    }

    @Override
    public ServerHello hello(ClientHello hello)
    {
        HttpResponse<byte[]> response = this.send(this.request(HttpRoute.HANDSHAKE, Protocol.CONTENT_TYPE_JSON, Codec.encode(Encoding.JSON, hello)),
                TIMEOUT);
        requireSuccess(response);
        return Codec.decode(Encoding.JSON, response.body(), ServerHello.class);
    }

    @Override
    public void send(SealedEnvelope envelope, long waitMillis)
    {
        HttpRequest.Builder builder = this.request(HttpRoute.RPC, Protocol.CONTENT_TYPE_SEALED, envelope.payload());
        HttpEnvelopes.toHeaders(envelope.header()).forEach(builder::header);
        if(waitMillis > 0)
        {
            builder.header(HttpHeader.WAIT.getName(), Long.toString(waitMillis));
        }

        HttpResponse<byte[]> response = this.send(builder, Duration.ofMillis(TIMEOUT.toMillis() + waitMillis));
        if(response.statusCode() == 204)
        {
            return;
        }

        requireSuccess(response);
        EnvelopeHeader header = HttpEnvelopes.fromHeaders(name -> response.headers().firstValue(name).orElse(null));
        Listener listener = this.listener;
        if(listener != null)
        {
            listener.onEnvelope(new SealedEnvelope(header, response.body()));
        }
    }

    /**
     * Parses the "Retry-After" header from the given HTTP response to determine the recommended wait time before retrying.
     * The header can specify the wait time either as a duration in seconds or as an HTTP-date.
     *
     * @param response The HTTP response from which the "Retry-After" header value is extracted.
     * @return An {@code OptionalLong} containing the wait time in seconds if the "Retry-After" header is present
     * and valid; otherwise, an empty {@code OptionalLong}.
     */
    private static OptionalLong retryAfter(HttpResponse<?> response)
    {
        String value = response.headers().firstValue(HttpHeader.RETRY_AFTER.getName()).orElse(null);
        if(value == null || value.isBlank())
        {
            return OptionalLong.empty();
        }

        try
        {
            return OptionalLong.of(Math.max(0, Long.parseLong(value.strip())));
        }
        catch(NumberFormatException e)
        {
            try
            {
                ZonedDateTime date = ZonedDateTime.parse(value.strip(), DateTimeFormatter.RFC_1123_DATE_TIME);
                return OptionalLong.of(Math.max(0, Duration.between(ZonedDateTime.now(), date).toSeconds()));
            }
            catch(DateTimeParseException ignored)
            {
                return OptionalLong.empty();
            }
        }
    }

    @Override
    public boolean ping()
    {
        return this.send(this.request(HttpRoute.PING, null, null), TIMEOUT).statusCode() == 200;
    }

    @Override
    public void setListener(Listener listener)
    {
        this.listener = listener;
    }

    @Override
    public boolean isConnected()
    {
        return !this.closed;
    }

    @Override
    public void close()
    {
        this.closed = true;
        this.client.shutdownNow();
    }

    /**
     * Builds a request to a route.
     *
     * @param route The route.
     * @param contentType The content type of the body, null without a body.
     * @param body The body, null for none.
     * @return The request builder.
     */
    private HttpRequest.Builder request(HttpRoute route, String contentType, byte[] body)
    {
        HttpRequest.Builder builder = this.tunnel != null ? this.tunnel.request(route, body) :
                HttpRequest.newBuilder(URI.create(this.baseUrl + route.getPath()));
        if(this.tunnel == null && route.getMode() != null)
        {
            builder.header(HttpHeader.MODE.getName(), route.getMode());
        }
        if(contentType != null)
        {
            builder.header(HttpHeader.CONTENT_TYPE.getName(), contentType);
        }

        if(this.type == TransportType.HTTP3)
        {
            builder.setOption(HttpOption.H3_DISCOVERY, HttpOption.Http3DiscoveryMode.HTTP_3_URI_ONLY);
        }

        return builder.method(route.getMethod(), body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(body));
    }

    /**
     * Sends a request.
     *
     * @param builder The request builder.
     * @param timeout How long to wait for the response.
     * @return The response.
     * @throws TransportException If the transport is closed or the request fails.
     */
    private HttpResponse<byte[]> send(HttpRequest.Builder builder, Duration timeout)
    {
        if(this.closed)
        {
            throw new TransportException("The transport is closed");
        }

        try
        {
            return this.client.send(builder.timeout(timeout).build(), CappedBody.handler(MAX_BODY));
        }
        catch(IOException e)
        {
            throw new TransportException(String.format("HTTP request to %s failed: %s", this.baseUrl, e.getMessage()), e);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new TransportException("Interrupted during an HTTP request", e);
        }
    }

    /**
     * Throws the server's error if the response is not successful. The error code comes from the
     * {@code Socialbox-Error} header, the message and data from the JSON body if it has one, and a rate limit's wait
     * from {@code Retry-After} (as {@code retry_after} in the data).
     *
     * @param response The response.
     * @throws TransportException If the response is an error.
     */
    static void requireSuccess(HttpResponse<byte[]> response)
    {
        requireSuccess(response, false);
    }

    /**
     * Throws if a response is an error. On the data plane (mode {@code data}, plain HTTP, not RPC) a refusal keeps its
     * standard code (for example {@code TRANSFER_INVALID}); elsewhere only transport errors are expected here.
     *
     * @param response The response.
     * @param dataPlane Whether the request was a data request.
     * @throws SocialboxException If the response is an error.
     */
    static void requireSuccess(HttpResponse<byte[]> response, boolean dataPlane)
    {
        if(response.statusCode() == 200)
        {
            return;
        }

        TransportError body = null;
        try
        {
            if(response.body() != null && response.body().length > 0)
            {
                body = Codec.decode(Encoding.JSON, response.body(), TransportError.class);
            }
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException ignored)
        {
            // A proxy's error page, where the status alone explains it
        }

        StandardError error = null;
        String code = response.headers().firstValue(HttpHeader.ERROR.getName()).orElse(null);
        try
        {
            if(code != null)
            {
                error = CodedEnumInterface.fromCode(StandardError.class, Integer.parseInt(code.strip()));
            }
        }
        catch(NumberFormatException ignored)
        {
            // Fall back to the body or the status
        }

        if(error == null && body != null)
        {
            error = CodedEnumInterface.fromCode(StandardError.class, body.code());
        }

        if(dataPlane && error != null && !error.isTransport())
        {
            String text = body != null && body.message() != null ? body.message() : String.format("The server answered with HTTP %d", response.statusCode());
            throw new SocialboxException(error, text, body == null ? null : body.data());
        }

        if(error == null || !error.isTransport())
        {
            // A status without a transport code (an intermediary, or a server's front end) tells what failed by itself
            error = StandardError.fromHttpStatus(response.statusCode());
        }

        Object data = body == null ? null : body.data();
        OptionalLong retryAfter = retryAfter(response);
        if(retryAfter.isPresent() && data == null)
        {
            Map<String, Object> retry = new LinkedHashMap<>();
            retry.put(SocialboxException.RETRY_AFTER, retryAfter.getAsLong());
            data = retry;
        }

        String message = body != null && body.message() != null ? body.message() : String.format("The server answered with HTTP %d", response.statusCode());
        throw new TransportException(error, message, data, null, response.statusCode(), retryAfter.isPresent() ? retryAfter.getAsLong() : null, null);
    }
}
