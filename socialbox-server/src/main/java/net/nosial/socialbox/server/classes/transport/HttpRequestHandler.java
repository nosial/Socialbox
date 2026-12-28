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

package net.nosial.socialbox.server.classes.transport;

import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.classes.Admission;
import net.nosial.socialbox.server.classes.PeerAttestations;
import net.nosial.socialbox.server.classes.ProxyRelay;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaderValues;
import io.netty.handler.codec.http.HttpHeaders;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpUtil;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.timeout.IdleStateEvent;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.protocol.HttpEnvelopes;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.HttpHeader;
import net.nosial.socialbox.enums.HttpRoute;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.protocol.TransportError;
import net.nosial.socialbox.server.SocialboxServer;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.protocol.EnvelopeProcessor;
import net.nosial.socialbox.server.classes.protocol.HandshakeManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.SessionRpc;
import net.nosial.socialbox.server.objects.SessionRow;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.server.classes.Plugins;
import net.nosial.socialbox.server.interfaces.PluginHttpHandlerInterface;
import net.nosial.socialbox.server.objects.PluginHttpRequest;
import net.nosial.socialbox.server.objects.PluginHttpResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class HttpRequestHandler extends SimpleChannelInboundHandler<FullHttpRequest>
{
    private static final Logger log = LoggerFactory.getLogger(HttpRequestHandler.class);
    private static final String PLUGIN_PREFIX = "/plugins/";

    private final TransportType transport;
    private final boolean httpEnabled;
    private final boolean webSocketEnabled;
    private final int maxInFlight;
    private final long maxInFlightBytes;
    private final Map<Long, PendingResponse> completed;
    private long bytesInFlight;
    private long nextRequest;
    private long nextWrite;

    /**
     * Creates the handler.
     *
     * @param transport How requests arrive, {@link TransportType#HTTP} or {@link TransportType#HTTP3}, which follow the
     *                  same rules.
     * @param httpEnabled Whether that transport is enabled.
     * @param webSocketEnabled Whether the WebSocket transport is enabled (upgrades are handled before this handler).
     */
    public HttpRequestHandler(TransportType transport, boolean httpEnabled, boolean webSocketEnabled)
    {
        this.transport = transport;
        this.httpEnabled = httpEnabled;
        this.webSocketEnabled = webSocketEnabled;
        this.maxInFlight = Configuration.getTransportConfiguration().maxInFlight();
        this.maxInFlightBytes = ProtocolConstant.MAX_FRAME_SIZE.getValue();
        this.completed = new HashMap<>();
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, FullHttpRequest request)
    {
        String path = request.uri().contains("?") ? request.uri().substring(0, request.uri().indexOf('?')) : request.uri();
        String query = request.uri().contains("?") ? request.uri().substring(request.uri().indexOf('?') + 1) : "";
        HttpMethod method = request.method();
        byte[] body = ByteBufUtil.getBytes(request.content());
        HttpHeaders headers = request.headers().copy();
        boolean keepAlive = HttpUtil.isKeepAlive(request);
        InetAddress connection = ConnectionGuard.remoteOf(ctx.channel());
        InetAddress remote = clientAddress(connection, headers);

        // Only touched on the channel's event loop, because requests arrive there and completions are handed back to it
        long position = this.nextRequest++;
        long length = body.length;
        this.bytesInFlight += length;
        if(!this.canRead())
        {
            ctx.channel().config().setAutoRead(false);
        }

        SocialboxServer.EXECUTOR.execute(() ->
        {
            FullHttpResponse response;
            try
            {
                // A peer server forwarding for one of its users is counted as that user
                PeerAttestations.Attested attested = PeerAttestations.verify(headers.get(HttpHeader.PEER.getName()), method.name(), path, body, connection);
                response = PeerAttestations.within(attested, () -> this.route(method, path, query, headers, body, remote));
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                response = error(e, 0);
            }
            catch(RuntimeException e)
            {
                log.error("Failed to handle an HTTP request", e);
                response = error(new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, "Internal server error"), 0);
            }

            HttpUtil.setContentLength(response, response.content().readableBytes());
            FullHttpResponse finished = response;
            ctx.executor().execute(() ->
            {
                this.bytesInFlight -= length;
                this.complete(ctx, position, new PendingResponse(finished, keepAlive));
            });
        });
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object event) throws Exception
    {
        if(event instanceof IdleStateEvent)
        {
            // Long polls keep a request open for a while; only connections idle between requests are closed
            if(this.nextRequest == this.nextWrite)
            {
                ctx.close();
            }

            return;
        }

        super.userEventTriggered(ctx, event);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause)
    {
        log.debug("{} connection error: {}", this.transport.getName(), cause.getMessage());
        ctx.close();
    }

    /**
     * Returns whether every request of the connection has been answered. Only called on the channel's event loop.
     *
     * @return True if no response is pending.
     */
    public boolean isIdle()
    {
        return this.nextRequest == this.nextWrite;
    }

    /**
     * Writes every finished response whose turn has come, in request order.
     *
     * @param ctx The channel context.
     * @param position The position of the finished request.
     * @param response The finished response.
     */
    private void complete(ChannelHandlerContext ctx, long position, PendingResponse response)
    {
        this.completed.put(position, response);
        PendingResponse next;
        while((next = this.completed.remove(this.nextWrite)) != null)
        {
            this.nextWrite++;
            if(next.keepAlive())
            {
                next.response().headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.KEEP_ALIVE);
                ctx.writeAndFlush(next.response());
            }
            else
            {
                ctx.writeAndFlush(next.response()).addListener(ChannelFutureListener.CLOSE);
            }
        }

        if(this.canRead())
        {
            ctx.channel().config().setAutoRead(true);
        }
    }

    /**
     * Returns whether the connection may read more requests, which it may while fewer than {@code maxInFlight} are
     * unanswered and their bodies hold less than one frame's worth of memory. Called on the event loop only.
     *
     * @return Whether to keep reading.
     */
    private boolean canRead()
    {
        return this.nextRequest - this.nextWrite < this.maxInFlight && this.bytesInFlight < this.maxInFlightBytes;
    }

    /**
     * Routes a request.
     *
     * @param method The HTTP method.
     * @param path The path.
     * @param query The query, empty without one.
     * @param headers The request headers.
     * @param body The body.
     * @param remote The client's network address, null if unknown.
     * @return The response.
     */
    private FullHttpResponse route(HttpMethod method, String path, String query, HttpHeaders headers, byte[] body, InetAddress remote)
    {
        if(path.equals(Protocol.WEBSOCKET_PATH) && !this.webSocketEnabled)
        {
            return error(new SocialboxException(StandardError.TRANSPORT_DISABLED, "This server does not offer the WebSocket transport"), 0);
        }

        if(!this.httpEnabled)
        {
            return error(new SocialboxException(StandardError.TRANSPORT_DISABLED, "This server does not offer the " + this.transport.getName() + " transport"), 0);
        }

        HttpRoute route = HttpRoute.match(method.name(), path, headers.get(HttpHeader.MODE.getName()));
        if(route == null && path.startsWith(PLUGIN_PREFIX))
        {
            int slash = path.indexOf('/', PLUGIN_PREFIX.length());
            String name = path.substring(PLUGIN_PREFIX.length(), slash < 0 ? path.length() : slash);
            return plugin(name, Plugins.getHttpHandler(name), method, slash < 0 ? "/" : path.substring(slash), query, headers, body, remote);
        }

        int rootEnd = path.indexOf('/', 1);
        PluginHttpHandlerInterface claimed = rootEnd < 0 ? null : Plugins.getHttpRootHandler(path.substring(1, rootEnd));
        if(route == null && claimed != null)
        {
            return plugin(path.substring(0, rootEnd), claimed, method, path.substring(rootEnd), query, headers, body, remote);
        }

        if(route == null)
        {
            return error(path.equals(HttpRoute.RPC.getPath()) ? new SocialboxException(StandardError.RPC_BAD_REQUEST,
                    "Requests to / name their mode in " + HttpHeader.MODE.getName()) : new SocialboxException(StandardError.NOT_FOUND, "Not found"), 0);
        }

        return switch(route)
        {
            case PING -> response(HttpResponseStatus.OK, "text/plain", "OK".getBytes(StandardCharsets.UTF_8));
            case INFO -> response(HttpResponseStatus.OK, Protocol.CONTENT_TYPE_JSON, Codec.encode(Encoding.JSON, ServerIdentity.getServerInfo()));
            case HANDSHAKE ->
            {
                ClientHello hello = Codec.decode(Encoding.JSON, body, ClientHello.class);
                yield response(HttpResponseStatus.OK, Protocol.CONTENT_TYPE_JSON, Codec.encode(Encoding.JSON, Admission.admit(() -> HandshakeManager.hello(hello, remote))));
            }
            case RPC -> this.rpc(headers, body, remote);
            case DATA_GET, DATA_PUT -> error(new SocialboxException(StandardError.BAD_REQUEST, "Data requests are streamed"), 0);
            case PROXY_GET, PROXY_POST, PROXY_PUT -> Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.PROXY) ?
                    this.proxy(method, headers, body) : error(new SocialboxException(StandardError.NOT_FOUND, "Not found"), 0);
        };
    }

    /**
     * Returns the client's address, which is the connection's, or, behind a reverse proxy this server trusts
     * ({@code transport.trusted_proxies}), the last address the proxy added to {@code X-Forwarded-For}. Headers from
     * anyone else are ignored, so a client cannot choose the address it is counted under.
     *
     * @param connection The connection's address.
     * @param headers The request headers.
     * @return The client's address.
     */
    public static InetAddress clientAddress(InetAddress connection, HttpHeaders headers)
    {
        if(connection == null || !RateLimiter.isTrustedProxy(connection))
        {
            return connection;
        }

        String forwarded = headers.get("X-Forwarded-For");
        if(forwarded == null || forwarded.isBlank())
        {
            return connection;
        }

        String[] hops = forwarded.split(",");
        try
        {
            // A literal address only, never a name to look up
            return InetAddress.ofLiteral(hops[hops.length - 1].strip());
        }
        catch(IllegalArgumentException e)
        {
            return connection;
        }
    }

    /**
     * Forwards a proxied request; the tunnel is plain HTTP (not RPC), so its refusals keep their own codes.
     *
     * @param method The HTTP method.
     * @param headers The request headers.
     * @param body The body.
     * @return The response.
     */
    private FullHttpResponse proxy(HttpMethod method, HttpHeaders headers, byte[] body)
    {
        try
        {
            return ProxyRelay.forward(method, headers, body);
        }
        catch(SocialboxException e)
        {
            return dataError(e);
        }
    }

    /**
     * Processes an envelope. Its header travels as {@code Socialbox-*} headers and its sealed payload as the body; the
     * header is rebuilt and authenticated with the payload exactly as on the streaming transports. The answer travels
     * the same way, and holds the returns of the envelope's calls and whatever else waits for the session (pushes).
     * When nothing waits and the request has {@code Socialbox-Wait}, it is held until something does or the wait ends,
     * without an admission slot.
     *
     * @param headers The request headers.
     * @param body The sealed payload.
     * @param remote The client's network address, null if unknown.
     * @return The response.
     */
    private FullHttpResponse rpc(HttpHeaders headers, byte[] body, InetAddress remote)
    {
        long ref = 0;
        try
        {
            String contentType = headers.get(HttpHeaderNames.CONTENT_TYPE);
            if(contentType == null || !HttpUtil.getMimeType(contentType).toString().equalsIgnoreCase(Protocol.CONTENT_TYPE_SEALED))
            {
                throw new SocialboxException(StandardError.BAD_REQUEST, "Envelopes are sent as " + Protocol.CONTENT_TYPE_SEALED);
            }

            EnvelopeHeader header = HttpEnvelopes.fromHeaders(headers::get);
            ref = header.seq();
            SealedEnvelope answer = EnvelopeProcessor.process(new SealedEnvelope(header, body), this.transport, null, remote);
            long wait = waitMillis(headers);
            if(answer == null && wait > 0 && header.type() == EnvelopeType.MESSAGES)
            {
                SessionRow session = SessionManager.getSession(header.sessionUuid());
                SessionRpc rpc = session == null ? null : SessionRpc.of(session);
                byte[] waited = rpc == null ? null : rpc.await(wait);
                answer = waited == null ? null : rpc.seal(waited);
            }

            if(answer == null)
            {
                return response(HttpResponseStatus.NO_CONTENT, null, new byte[0]);
            }

            FullHttpResponse response = response(HttpResponseStatus.OK, Protocol.CONTENT_TYPE_SEALED, answer.payload());
            HttpEnvelopes.toHeaders(answer.header()).forEach((name, value) -> response.headers().set(name, value));
            response.headers().set(HttpHeaderNames.CACHE_CONTROL, "no-store");
            return response;
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return error(e, ref);
        }
    }

    /**
     * Returns how long an RPC request may wait for pushes, from {@code Socialbox-Wait}, capped by {@code updates.max_wait}.
     *
     * @param headers The request headers.
     * @return The wait in milliseconds, 0 for none.
     */
    private static long waitMillis(HttpHeaders headers)
    {
        String value = headers.get(HttpHeader.WAIT.getName());
        if(value == null || value.isBlank())
        {
            return 0;
        }

        try
        {
            return Math.clamp(Long.parseLong(value.strip()), 0, Configuration.getUpdatesConfiguration().maxWait());
        }
        catch(NumberFormatException e)
        {
            throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "Malformed " + HttpHeader.WAIT.getName());
        }
    }

    /**
     * Hands a request to a plugin's HTTP handler. Only GET and POST reach a
     * plugin, and a handler that fails is answered with a bare 500 that tells nothing of the failure.
     *
     * @param name What the log calls the handler, never the path, which may hold secrets of the plugin's clients.
     * @param handler The handler, null if there is none.
     * @param method The HTTP method.
     * @param path The path after the handler's prefix.
     * @param query The query, empty without one.
     * @param headers The request headers.
     * @param body The body.
     * @param remote The client's network address, null if unknown.
     * @return The response.
     */
    private static FullHttpResponse plugin(String name, PluginHttpHandlerInterface handler, HttpMethod method, String path, String query, HttpHeaders headers, byte[] body, InetAddress remote)
    {
        if(handler == null || (!HttpMethod.GET.equals(method) && !HttpMethod.POST.equals(method)))
        {
            return error(new SocialboxException(StandardError.NOT_FOUND, "Not found"), 0);
        }

        Map<String, String> named = new HashMap<>();
        headers.forEach(header -> named.put(header.getKey().toLowerCase(Locale.ROOT), header.getValue()));
        PluginHttpResponse answer;
        try
        {
            answer = handler.handle(new PluginHttpRequest(method.name(), path, query, Map.copyOf(named), body, remote));
        }
        catch(RuntimeException e)
        {
            log.error("The HTTP handler of plugin {} failed", name, e);
            return response(HttpResponseStatus.INTERNAL_SERVER_ERROR, "text/plain", new byte[0]);
        }

        if(answer == null)
        {
            return error(new SocialboxException(StandardError.NOT_FOUND, "Not found"), 0);
        }

        FullHttpResponse response = response(HttpResponseStatus.valueOf(answer.status()), answer.contentType(), answer.body() == null ? new byte[0] : answer.body());
        answer.headers().forEach((header, value) -> response.headers().set(header, value));
        return response;
    }

    /**
     * Builds a response.
     *
     * @param status The status.
     * @param contentType The content type, may be null.
     * @param body The body.
     * @return The response.
     */
    private static FullHttpResponse response(HttpResponseStatus status, String contentType, byte[] body)
    {
        FullHttpResponse response = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, status, Unpooled.wrappedBuffer(body));
        if(contentType != null)
        {
            response.headers().set(HttpHeaderNames.CONTENT_TYPE, contentType);
        }

        return response;
    }

    /**
     * Builds an error response with the status of the error, the error code in {@code Socialbox-Error}, a rate
     * limit's wait in {@code Retry-After}, and the transport error as JSON. Such errors are unauthenticated hints;
     * RPC errors never take this path, they stay inside the sealed response.
     *
     * @param failure The error.
     * @param ref The sequence number the error refers to.
     * @return The response.
     */
    public static FullHttpResponse error(Throwable failure, long ref)
    {
        // Only transport errors change the HTTP status; whatever else failed is mapped to one
        TransportException error = Errors.transport(failure);
        TransportError transportError = new TransportError(error.getError().getCode(), error.getMessage(), ref, error.getData());
        FullHttpResponse response = response(HttpResponseStatus.valueOf(error.getError().getHttpStatus()), Protocol.CONTENT_TYPE_JSON,
                Codec.encode(Encoding.JSON, transportError));
        response.headers().set(HttpHeader.ERROR.getName(), Integer.toString(error.getError().getCode()));
        Long retryAfter = error.getRetryAfter();
        if(retryAfter != null)
        {
            response.headers().set(HttpHeader.RETRY_AFTER.getName(), Long.toString(Math.max(1, retryAfter)));
        }

        return response;
    }

    /**
     * Answers a failed request of the data plane (mode {@code data}) or the proxy tunnel (mode {@code proxy}) in plain HTTP,
     * not RPC. Its standard error goes in the {@code Socialbox-Error} header and body, with the HTTP status that fits
     * it.
     *
     * @param failure The failure.
     * @return The response.
     */
    public static FullHttpResponse dataError(Throwable failure)
    {
        if(!(failure instanceof SocialboxException error) || error.getError().isTransport())
        {
            return error(failure, 0);
        }

        boolean internal = error.is(StandardError.INTERNAL_SERVER_ERROR);
        if(internal)
        {
            log.error("A data or proxy request failed inside the server", error);
        }

        int status = error.getError().getDataPlaneStatus();
        // What failed inside the server is for the log only, as it may quote a query
        TransportError body = new TransportError(error.getError().getCode(), internal ? "Internal server error" : error.getMessage(), 0,
                internal ? null : error.getData());
        FullHttpResponse response = response(HttpResponseStatus.valueOf(status), Protocol.CONTENT_TYPE_JSON, Codec.encode(Encoding.JSON, body));
        response.headers().set(HttpHeader.ERROR.getName(), Integer.toString(error.getError().getCode()));
        if(error.getRetryAfter() != null)
        {
            response.headers().set(HttpHeader.RETRY_AFTER.getName(), Long.toString(Math.max(1, error.getRetryAfter())));
        }

        return response;
    }

    /**
     * A response waiting for the responses of earlier requests to be written.
     *
     * @param response The response.
     * @param keepAlive Whether the connection stays open after it.
     */
    private record PendingResponse(FullHttpResponse response, boolean keepAlive)
    {
    }
}
