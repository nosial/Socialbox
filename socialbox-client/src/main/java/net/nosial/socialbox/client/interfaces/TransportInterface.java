package net.nosial.socialbox.client.interfaces;

import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.server.ServerHello;
import net.nosial.socialbox.objects.server.ServerInfo;

public interface TransportInterface extends AutoCloseable
{
    /**
     * Returns the transport type.
     *
     * @return The type.
     */
    TransportType getType();

    /**
     * Fetches the signed server information; the caller verifies it against DNS.
     *
     * @return The server information.
     * @throws SocialboxException If the server answers with an error or cannot be reached.
     */
    ServerInfo getInformation();

    /**
     * Sends the client hello and returns the server hello; the caller verifies it.
     *
     * @param hello The client hello.
     * @return The server hello.
     * @throws SocialboxException If the server answers with an error or cannot be reached.
     */
    ServerHello hello(ClientHello hello);

    /**
     * Sends an envelope. What the server sends back, on this request (HTTP) or whenever (TCP, WebSocket), goes to the
     * listener. On HTTP the listener has had the answer when this returns.
     *
     * @param envelope The FINISH or MESSAGES envelope.
     * @param waitMillis How long an HTTP request may wait for pushes when nothing waits yet, 0 for none; ignored by
     *                   streaming transports, which receive pushes as they come.
     * @throws SocialboxException If the server answers with a transport error (HTTP).
     * @throws TransportException If the server cannot be reached.
     */
    void send(SealedEnvelope envelope, long waitMillis);

    /**
     * Sets the listener of everything the server sends.
     *
     * @param listener The listener, called on one thread in arrival order.
     */
    void setListener(Listener listener);

    /**
     * Receives what the server sends on a transport.
     */
    interface Listener
    {
        /**
         * Receives an envelope.
         *
         * @param envelope The envelope.
         */
        void onEnvelope(SealedEnvelope envelope);

        /**
         * Receives a transport error about an envelope that was sent, or that ended the connection.
         *
         * @param ref The sequence number of the envelope it refers to, 0 for the connection.
         * @param error The error.
         */
        void onError(long ref, SocialboxException error);
    }

    /**
     * Returns whether the transport is open.
     *
     * @return True if open.
     */
    boolean isConnected();

    /**
     * Checks that the server still answers on this transport.
     *
     * @return True if it answered.
     * @throws TransportException If the transport failed.
     */
    boolean ping();

    @Override
    void close();
}
