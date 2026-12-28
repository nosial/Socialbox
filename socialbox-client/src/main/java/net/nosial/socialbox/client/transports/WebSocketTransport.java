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

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.client.abstracts.AbstractStreamingTransport;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

public final class WebSocketTransport extends AbstractStreamingTransport
{
    private final HttpClient client;
    private final WebSocket webSocket;
    private final Object writeLock;

    /**
     * Connects to a WebSocket endpoint.
     *
     * @param endpoint The endpoint, e.g. {@code wss://socialbox.example.com/ws} or {@code wss://...}.
     * @throws SocialboxException With TRANSPORT_DISABLED if the server does not offer WebSocket.
     * @throws TransportException If the connection fails.
     */
    public WebSocketTransport(String endpoint)
    {
        super();
        this.writeLock = new Object();
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(TIMEOUT)).build();
        try
        {
            this.webSocket = this.client.newWebSocketBuilder()
                    .subprotocols(Protocol.WEBSOCKET_SUBPROTOCOL)
                    .connectTimeout(Duration.ofMillis(TIMEOUT))
                    .buildAsync(URI.create(endpoint), new Listener())
                    .get(TIMEOUT, TimeUnit.MILLISECONDS);
        }
        catch(ExecutionException e)
        {
            this.client.shutdownNow();
            if(e.getCause() instanceof WebSocketHandshakeException handshake && handshake.getResponse().statusCode() == 404)
            {
                throw new SocialboxException(StandardError.TRANSPORT_DISABLED, "The server does not offer the WebSocket transport");
            }

            throw new TransportException(String.format("Failed to connect to %s: %s", endpoint, e.getMessage()), e);
        }
        catch(Exception e)
        {
            this.client.shutdownNow();
            if(e instanceof InterruptedException)
            {
                Thread.currentThread().interrupt();
            }

            throw new TransportException(String.format("Failed to connect to %s: %s", endpoint, e.getMessage()), e);
        }
    }

    @Override
    public TransportType getType()
    {
        return TransportType.WEBSOCKET;
    }

    @Override
    protected void sendFrame(byte[] frame)
    {
        synchronized(this.writeLock)
        {
            try
            {
                this.webSocket.sendBinary(ByteBuffer.wrap(frame), true).get(TIMEOUT, TimeUnit.MILLISECONDS);
            }
            catch(Exception e)
            {
                if(e instanceof InterruptedException)
                {
                    Thread.currentThread().interrupt();
                }

                this.onFailure(e);
                throw new TransportException("Failed to send a frame", e);
            }
        }
    }

    @Override
    protected void closeConnection()
    {
        // The listener can close before the constructor stored the socket
        WebSocket socket = this.webSocket;
        if(socket != null)
        {
            socket.sendClose(WebSocket.NORMAL_CLOSURE, "").exceptionally(throwable -> null);
            socket.abort();
        }

        this.client.shutdownNow();
    }

    /**
     * Receives WebSocket messages, reassembling fragmented binary messages into frames.
     */
    private final class Listener implements WebSocket.Listener
    {
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        /**
         * {@inheritDoc}
         */
        @Override
        public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last)
        {
            WebSocketTransport.this.heard();
            byte[] chunk = new byte[data.remaining()];
            data.get(chunk);
            this.buffer.writeBytes(chunk);
            if(this.buffer.size() > ProtocolConstant.MAX_FRAME_SIZE.getInt() + 1)
            {
                WebSocketTransport.this.close();
                return CompletableFuture.completedFuture(null);
            }

            if(last)
            {
                byte[] frame = this.buffer.toByteArray();
                this.buffer.reset();
                WebSocketTransport.this.onFrame(frame);
            }

            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason)
        {
            WebSocketTransport.this.close();
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error)
        {
            WebSocketTransport.this.onFailure(error);
        }
    }
}
