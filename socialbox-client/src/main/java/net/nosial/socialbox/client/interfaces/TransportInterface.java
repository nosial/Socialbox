package net.nosial.socialbox.client.interfaces;

import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.server.ServerHello;
import net.nosial.socialbox.objects.server.ServerInfo;

import java.util.function.Consumer;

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
     * Sends an envelope and waits for the envelope answering it.
     *
     * @param request The FINISH or REQUEST envelope.
     * @param timeoutMillis How long to wait at least, in milliseconds.
     * @return The answering envelope, or null if the server answers nothing (a batch of notifications).
     * @throws SocialboxException If the server answers with a transport error.
     * @throws TransportException If the server cannot be reached or does not answer in time.
     */
    SealedEnvelope exchange(SealedEnvelope request, long timeoutMillis);

    /**
     * Sets the listener of envelopes the server pushes (events). Transports that cannot push ignore it.
     *
     * @param listener The listener, called on one thread in arrival order.
     */
    void setPushListener(Consumer<SealedEnvelope> listener);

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

    /**
     * Closes the transport; pending exchanges fail.
     */
    @Override
    void close();
}
