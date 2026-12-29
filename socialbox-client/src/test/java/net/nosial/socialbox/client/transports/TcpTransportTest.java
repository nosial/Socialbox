package net.nosial.socialbox.client.transports;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.TransportException;
import org.junit.jupiter.api.Test;

import javax.net.SocketFactory;
import javax.net.ssl.SSLSocketFactory;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TcpTransportTest
{
    private static final InetSocketAddress SILENT = InetSocketAddress.createUnresolved("silent.example", 1);
    private static final InetSocketAddress REFUSING = InetSocketAddress.createUnresolved("refusing.example", 1);

    @Test
    public void testAnAddressThatNeverAnswersDoesNotHoldUpTheNext() throws IOException
    {
        CountDownLatch end = new CountDownLatch(1);
        try(ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress()))
        {
            InetSocketAddress working = new InetSocketAddress(server.getInetAddress(), server.getLocalPort());
            long start = System.currentTimeMillis();
            try(Socket socket = TcpTransport.connect(new Sockets(end), List.of(REFUSING, SILENT, working)))
            {
                assertEquals(working.getPort(), socket.getPort());
            }

            assertTrue(System.currentTimeMillis() - start < 10_000);
        }
        finally
        {
            end.countDown();
        }
    }

    @Test
    public void testFailsWhenEveryAddressDoes()
    {
        assertThrows(IOException.class, () -> TcpTransport.connect(new Sockets(null), List.of(REFUSING, REFUSING)));
    }

    @Test
    public void testASilentServerEndsTheTlsHandshake() throws IOException
    {
        try(ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
            Socket socket = SSLSocketFactory.getDefault().createSocket(server.getInetAddress(), server.getLocalPort()))
        {
            assertTimeoutPreemptively(Duration.ofSeconds(10), () -> assertThrows(IOException.class, () -> TcpTransport.greet(socket, 200)));
        }
    }

    @Test
    public void testAnHttpAnswerMeansNoTcp() throws Exception
    {
        try(ServerSocket server = new ServerSocket(0, 2, InetAddress.getLoopbackAddress()))
        {
            Thread.ofVirtual().start(() ->
            {
                while(!server.isClosed())
                {
                    try(Socket socket = server.accept())
                    {
                        socket.getOutputStream().write("HTTP/1.1 400 Bad Request\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                        socket.shutdownOutput();
                        socket.getInputStream().readAllBytes();
                    }
                    catch(IOException ignored)
                    {
                        // The test is over
                    }
                }
            });

            String endpoint = server.getInetAddress().getHostAddress() + ":" + server.getLocalPort();
            TcpTransport asked = new TcpTransport(endpoint);
            assertEquals(StandardError.TRANSPORT_DISABLED, assertThrows(TransportException.class, asked::getInformation).getError());

            TcpTransport late = new TcpTransport(endpoint);
            while(late.isConnected())
            {
                Thread.sleep(1);
            }

            assertEquals(StandardError.TRANSPORT_DISABLED, assertThrows(TransportException.class, late::getInformation).getError());
        }
    }

    private static final class Sockets extends SocketFactory
    {
        private final CountDownLatch end;

        private Sockets(CountDownLatch end)
        {
            this.end = end;
        }

        @Override
        public Socket createSocket()
        {
            return new Socket()
            {
                @Override
                public void connect(SocketAddress address, int timeout) throws IOException
                {
                    if(address == SILENT)
                    {
                        try
                        {
                            Sockets.this.end.await();
                        }
                        catch(InterruptedException e)
                        {
                            Thread.currentThread().interrupt();
                        }
                    }

                    if(address == SILENT || address == REFUSING)
                    {
                        throw new IOException("Refused");
                    }

                    super.connect(address, timeout);
                }
            };
        }

        @Override
        public Socket createSocket(String host, int port)
        {
            throw new UnsupportedOperationException();
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort)
        {
            throw new UnsupportedOperationException();
        }

        @Override
        public Socket createSocket(InetAddress host, int port)
        {
            throw new UnsupportedOperationException();
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
        {
            throw new UnsupportedOperationException();
        }
    }
}
