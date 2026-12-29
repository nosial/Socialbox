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
import net.nosial.socialbox.exceptions.TransportException;

import javax.net.SocketFactory;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

public final class TcpTransport extends AbstractStreamingTransport
{
    private static final int MAX_ADDRESSES = 8;
    private static final long ADDRESS_DELAY = 250L;
    private static final int HTTP_ANSWER = 0x48545450;
    private final Socket socket;
    private final DataOutputStream output;
    private final Object writeLock;

    /**
     * Connects to a TCP endpoint.
     *
     * @param endpoint The endpoint, {@code host:port} or {@code tls://host:port}.
     * @throws TransportException If the connection fails.
     */
    public TcpTransport(String endpoint)
    {
        super();
        this.writeLock = new Object();
        boolean tls = endpoint.startsWith("tls://");
        URI uri = URI.create(endpoint.contains("://") ? endpoint : "tcp://" + endpoint);
        int port = uri.getPort() == -1 ? (tls ? Protocol.HTTPS_PORT : Protocol.HTTP_PORT) : uri.getPort();

        DataInputStream input;
        try
        {
            SocketFactory factory = tls ? SSLSocketFactory.getDefault() : SocketFactory.getDefault();
            this.socket = connect(factory, Stream.of(InetAddress.getAllByName(uri.getHost())).limit(MAX_ADDRESSES)
                    .map(address -> new InetSocketAddress(address, port)).toList());
            try
            {
                this.socket.setTcpNoDelay(true);
                this.output = greet(this.socket, (int) TIMEOUT);
                input = new DataInputStream(new BufferedInputStream(new FilterInputStream(this.socket.getInputStream())
                {
                    @Override
                    public int read(byte[] buffer, int offset, int length) throws IOException
                    {
                        int read = super.read(buffer, offset, length);
                        if(read > 0)
                        {
                            TcpTransport.this.heard();
                        }

                        return read;
                    }
                }));
            }
            catch(IOException e)
            {
                this.socket.close();
                throw e;
            }
        }
        catch(IOException | IllegalArgumentException e)
        {
            throw new TransportException(String.format("Failed to connect to %s: %s", endpoint, e.getMessage()), e);
        }

        Thread.ofVirtual().name("socialbox-tcp-reader").start(() -> this.readLoop(input));
    }

    /**
     * Sends the preamble, which over TLS runs the handshake first.
     *
     * @param socket The connected socket.
     * @param timeoutMillis How long each read of the handshake may wait for the server.
     * @return The stream to send frames on.
     * @throws IOException If the server does not answer in time or the connection fails.
     */
    static DataOutputStream greet(Socket socket, int timeoutMillis) throws IOException
    {
        socket.setSoTimeout(timeoutMillis);
        DataOutputStream output = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        output.write(Protocol.TCP_PREAMBLE);
        output.flush();
        socket.setSoTimeout(0);
        return output;
    }

    /**
     * Connects to the first of a host's addresses that answers. The next address is tried when one fails or has not
     * answered for a moment, so an address that never answers (broken IPv6) does not hold up the others.
     *
     * @param factory Creates the sockets.
     * @param addresses The addresses, at least one.
     * @return The connected socket. Attempts that come too late close theirs.
     * @throws IOException If no address can be connected to.
     */
    static Socket connect(SocketFactory factory, List<InetSocketAddress> addresses) throws IOException
    {
        CompletableFuture<Socket> connected = new CompletableFuture<>();
        AtomicInteger left = new AtomicInteger(addresses.size());
        try
        {
            for(InetSocketAddress address : addresses)
            {
                CompletableFuture<Void> failed = new CompletableFuture<>();
                Thread.ofVirtual().name("socialbox-tcp-connect").start(() ->
                {
                    try
                    {
                        Socket socket = factory.createSocket();
                        try
                        {
                            socket.connect(address, (int) TIMEOUT);
                        }
                        catch(IOException e)
                        {
                            socket.close();
                            throw e;
                        }

                        if(!connected.complete(socket))
                        {
                            socket.close();
                        }
                    }
                    catch(IOException | RuntimeException e)
                    {
                        if(left.decrementAndGet() == 0)
                        {
                            connected.completeExceptionally(e);
                        }

                        failed.complete(null);
                    }
                });

                try
                {
                    CompletableFuture.anyOf(connected, failed).get(ADDRESS_DELAY, TimeUnit.MILLISECONDS);
                }
                catch(TimeoutException ignored)
                {
                    // Still connecting, so the next address is tried alongside
                }

                if(connected.isDone())
                {
                    break;
                }
            }

            return connected.get();
        }
        catch(ExecutionException e)
        {
            throw e.getCause() instanceof IOException failure ? failure : new IOException(e.getCause());
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            if(!connected.completeExceptionally(e) && !connected.isCompletedExceptionally())
            {
                connected.join().close();
            }

            throw new IOException("Interrupted while connecting", e);
        }
    }

    @Override
    public TransportType getType()
    {
        return TransportType.TCP;
    }

    @Override
    protected void sendFrame(byte[] frame)
    {
        synchronized(this.writeLock)
        {
            try
            {
                this.output.writeInt(frame.length);
                this.output.write(frame);
                this.output.flush();
            }
            catch(IOException e)
            {
                this.onFailure(e);
                throw new TransportException("Failed to send a frame", e);
            }
        }
    }

    @Override
    protected void closeConnection()
    {
        try
        {
            this.socket.close();
        }
        catch(IOException ignored)
        {
            // Already closed
        }
    }

    /**
     * Reads frames until the connection closes.
     *
     * @param input The input stream.
     */
    private void readLoop(DataInputStream input)
    {
        try
        {
            while(!this.socket.isClosed())
            {
                int length = input.readInt();
                if(length == HTTP_ANSWER)
                {
                    // A web proxy in front of the server, which passes on the other transports only
                    this.onFailure(new TransportException(StandardError.TRANSPORT_DISABLED, "The server answered TCP with HTTP"));
                    return;
                }

                if(length <= 0 || length > ProtocolConstant.MAX_FRAME_SIZE.getInt() + 1)
                {
                    throw new IOException("Invalid frame length " + length);
                }

                this.onFrame(input.readNBytes(length));
            }
        }
        catch(IOException e)
        {
            this.onFailure(e);
        }
    }
}
