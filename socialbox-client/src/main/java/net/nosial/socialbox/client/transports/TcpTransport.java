package net.nosial.socialbox.client.transports;

import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.client.abstracts.AbstractStreamingTransport;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.TransportException;

import javax.net.SocketFactory;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;

public final class TcpTransport extends AbstractStreamingTransport
{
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
            this.socket = factory.createSocket();
            this.socket.connect(new InetSocketAddress(uri.getHost(), port), (int) TIMEOUT);
            this.socket.setTcpNoDelay(true);
            this.output = new DataOutputStream(new BufferedOutputStream(this.socket.getOutputStream()));
            this.output.write(Protocol.TCP_PREAMBLE);
            this.output.flush();
            input = new DataInputStream(new BufferedInputStream(this.socket.getInputStream()));
        }
        catch(IOException | IllegalArgumentException e)
        {
            throw new TransportException(String.format("Failed to connect to %s: %s", endpoint, e.getMessage()), e);
        }

        Thread.ofVirtual().name("socialbox-tcp-reader").start(() -> this.readLoop(input));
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
                if(length <= 0 || length > this.getMaxFrameSize() + 1)
                {
                    throw new IOException("Invalid frame length " + length);
                }

                this.onFrame(input.readNBytes(length));
            }
        }
        catch(IOException e)
        {
            if(this.isConnected())
            {
                this.onFailure(e);
                this.closeConnection();
            }
        }
    }
}
