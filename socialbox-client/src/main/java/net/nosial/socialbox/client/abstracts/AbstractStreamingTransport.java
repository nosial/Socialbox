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

package net.nosial.socialbox.client.abstracts;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.protocol.Frames;
import net.nosial.socialbox.client.interfaces.TransportInterface;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FrameType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.interfaces.CodedEnumInterface;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.protocol.TransportError;
import net.nosial.socialbox.objects.server.ServerHello;
import net.nosial.socialbox.objects.server.ServerInfo;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;

public abstract class AbstractStreamingTransport implements TransportInterface
{
    protected static final long TIMEOUT = SocialboxClient.DEFAULT_TIMEOUT;
    private static final long PING_TIMEOUT = 15_000L;
    private final ReentrantLock controlLock;
    private final ExecutorService pushExecutor;
    private volatile CompletableFuture<byte[]> pendingControl;
    private volatile FrameType expectedControl;
    private volatile Listener listener;
    private volatile boolean closed;
    private volatile SocialboxException fatalError;
    private volatile long heardAt = System.nanoTime();
    private volatile boolean answered;

    /**
     * Initializes the shared state.
     */
    protected AbstractStreamingTransport()
    {
        this.controlLock = new ReentrantLock();
        this.pushExecutor = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("socialbox-push").factory());
    }

    /**
     * Sends one frame ({@code type || payload}).
     *
     * @param frame The frame bytes.
     * @throws TransportException If the frame cannot be sent.
     */
    protected abstract void sendFrame(byte[] frame);

    /**
     * Closes the underlying connection.
     */
    protected abstract void closeConnection();

    @Override
    public ServerInfo getInformation()
    {
        byte[] payload = this.control(FrameType.INFO, new byte[0], FrameType.INFO_REPLY, TIMEOUT);
        return Codec.decode(Encoding.MSGPACK, payload, ServerInfo.class);
    }

    @Override
    public ServerHello hello(ClientHello hello)
    {
        byte[] payload = this.control(FrameType.HELLO, Codec.encode(Encoding.MSGPACK, hello), FrameType.HELLO_REPLY, TIMEOUT);
        return Codec.decode(Encoding.MSGPACK, payload, ServerHello.class);
    }

    @Override
    public boolean ping()
    {
        long sent = System.nanoTime();
        try
        {
            this.control(FrameType.PING, new byte[0], FrameType.PONG, PING_TIMEOUT);
            return true;
        }
        catch(TransportException e)
        {
            if(e.getCause() instanceof TimeoutException && this.isConnected() && this.heardAt - sent > 0)
            {
                return true;
            }

            throw e;
        }
    }

    /**
     * Notes that bytes arrived from the server.
     */
    protected void heard()
    {
        this.heardAt = System.nanoTime();
        this.answered = true;
    }

    /**
     * Returns how long nothing has arrived from the server.
     *
     * @return The time in milliseconds, since the connection opened if nothing arrived yet.
     */
    public long getSilence()
    {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - this.heardAt);
    }

    /**
     * Returns whether the server ever sent anything on this connection.
     *
     * @return True if it did.
     */
    public boolean isAnswered()
    {
        return this.answered;
    }

    @Override
    public void send(SealedEnvelope envelope, long waitMillis)
    {
        this.requireUsable();
        this.send(Frames.build(FrameType.ENVELOPE, envelope.toBytes()));
    }

    @Override
    public void setListener(Listener listener)
    {
        this.listener = listener;
    }

    @Override
    public boolean isConnected()
    {
        return !this.closed && this.fatalError == null;
    }

    @Override
    public void close()
    {
        if(this.closed)
        {
            return;
        }

        this.closed = true;
        this.closeConnection();
        this.pushExecutor.shutdown();
        this.failAll(new TransportException("The connection was closed"));
    }

    /**
     * Handles a frame received from the server; a frame that cannot be handled closes the connection.
     *
     * @param frame The frame bytes.
     */
    protected void onFrame(byte[] frame)
    {
        try
        {
            this.handleFrame(frame);
        }
        catch(RuntimeException e)
        {
            this.onFailure(e);
        }
    }

    /**
     * Handles the failure scenario for the connection. When invoked, this method ensures the connection
     * is closed, resources are released, and pending operations are notified of the failure. If the
     * connection is already closed, it does nothing.
     *
     * @param cause The throwable that caused the failure. It provides details about what went wrong.
     */
    protected void onFailure(Throwable cause)
    {
        if(this.closed)
        {
            return;
        }

        if(cause instanceof TransportException refusal)
        {
            this.fatalError = refusal;
        }

        this.closed = true;
        this.closeConnection();
        this.pushExecutor.shutdown();
        this.failAll(new TransportException("The connection failed: " + cause.getMessage(), cause));
    }

    /**
     * Dispatches a received frame by its type.
     *
     * @param frame The frame bytes.
     * @throws SocialboxException If the frame is malformed or of an unknown type.
     */
    private void handleFrame(byte[] frame)
    {
        FrameType type = Frames.type(frame);
        byte[] payload = Frames.payload(frame);
        switch(type)
        {
            case HELLO_REPLY, INFO_REPLY, PONG -> this.completeControl(type, payload);
            case ENVELOPE -> this.onEnvelope(payload);
            case ERROR -> this.onError(payload);
            case PING -> this.sendFrame(Frames.build(FrameType.PONG, null));
            default -> throw new IllegalArgumentException("Unexpected frame " + type);
        }
    }

    /**
     * Sends a control frame and waits for its reply. Only one control exchange runs at a time.
     *
     * @param type The frame type to send.
     * @param payload The payload.
     * @param reply The expected reply frame type.
     * @param timeoutMillis How long to wait for it.
     * @return The reply payload.
     */
    private byte[] control(FrameType type, byte[] payload, FrameType reply, long timeoutMillis)
    {
        this.controlLock.lock();
        try
        {
            this.requireUsable();
            CompletableFuture<byte[]> future = new CompletableFuture<>();
            this.expectedControl = reply;
            this.pendingControl = future;
            this.send(Frames.build(type, payload));
            return await(future, timeoutMillis);
        }
        finally
        {
            this.pendingControl = null;
            this.expectedControl = null;
            this.controlLock.unlock();
        }
    }

    /**
     * Completes the pending control exchange if the frame is the reply it waits for.
     *
     * @param type The received frame type.
     * @param payload The payload.
     */
    private void completeControl(FrameType type, byte[] payload)
    {
        CompletableFuture<byte[]> future = this.pendingControl;
        if(future != null && this.expectedControl == type)
        {
            future.complete(payload);
        }
    }

    /**
     * Hands an envelope to the listener, on the transport's one delivery thread, in arrival order.
     *
     * @param bytes The envelope bytes.
     */
    private void onEnvelope(byte[] bytes)
    {
        SealedEnvelope envelope;
        try
        {
            envelope = SealedEnvelope.fromBytes(bytes);
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return;
        }

        Listener current = this.listener;
        if(current != null)
        {
            this.deliver(() -> current.onEnvelope(envelope));
        }
    }

    /**
     * Submits a delivery task to the executor for execution. If the task cannot be executed
     * because the executor has been shut down or closed, the exception is silently ignored.
     *
     * @param delivery The {@link Runnable} task to be executed.
     */
    private void deliver(Runnable delivery)
    {
        try
        {
            this.pushExecutor.execute(delivery);
        }
        catch(RejectedExecutionException ignored)
        {
            // Closed meanwhile
        }
    }

    /**
     * Fails the request a transport error refers to, or remembers an error that ends the connection.
     *
     * @param payload The error payload.
     */
    private void onError(byte[] payload)
    {
        TransportError error;
        try
        {
            error = Codec.decode(Encoding.MSGPACK, payload, TransportError.class);
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            error = new TransportError(StandardError.UNKNOWN.getCode(), "Malformed transport error", 0, null);
        }

        TransportException exception = toException(error);
        if(error.ref() != 0)
        {
            Listener current = this.listener;
            long ref = error.ref();
            if(current != null)
            {
                this.deliver(() -> current.onError(ref, exception));
            }

            return;
        }

        CompletableFuture<byte[]> control = this.pendingControl;
        if(control != null)
        {
            control.completeExceptionally(exception);
        }
        else
        {
            this.fatalError = exception;
        }
    }

    /**
     * Fails the pending control exchange and tells the listener the connection ended.
     *
     * @param cause The failure.
     */
    private void failAll(SocialboxException cause)
    {
        SocialboxException failure = this.fatalError == null ? cause : this.fatalError;
        CompletableFuture<byte[]> control = this.pendingControl;
        if(control != null)
        {
            control.completeExceptionally(failure);
        }

        Listener current = this.listener;
        if(current != null)
        {
            // Not through the delivery thread, which close() shuts down
            current.onError(0, failure);
        }
    }

    /**
     * Throws the error the server closed the connection with, if any.
     */
    private void requireUsable()
    {
        SocialboxException error = this.fatalError;
        if(error != null)
        {
            throw error;
        }

        if(this.closed)
        {
            throw new TransportException("The connection is closed");
        }
    }

    /**
     * Sends a frame, reporting the server's closing error rather than the failed write if there is one.
     *
     * @param frame The frame.
     */
    private void send(byte[] frame)
    {
        try
        {
            this.sendFrame(frame);
        }
        catch(TransportException e)
        {
            this.requireUsable();
            throw e;
        }
    }

    /**
     * Returns the exception to a transport error.
     *
     * @param error The transport error.
     * @return The exception.
     */
    protected static TransportException toException(TransportError error)
    {
        Long retryAfter = error.data() instanceof Map<?, ?> data && data.get(SocialboxException.RETRY_AFTER) instanceof Number wait ? wait.longValue() : null;
        return new TransportException(CodedEnumInterface.fromCode(StandardError.class, error.code()), error.message(), error.data(), null, 0, retryAfter, error.ref() == 0 ? null : error.ref());
    }

    /**
     * Waits for a future.
     *
     * @param future The future.
     * @param timeoutMillis How long to wait.
     * @param <T> The result type.
     * @return The result.
     */
    private static <T> T await(CompletableFuture<T> future, long timeoutMillis)
    {
        try
        {
            return future.get(timeoutMillis, TimeUnit.MILLISECONDS);
        }
        catch(ExecutionException e)
        {
            if(e.getCause() instanceof SocialboxException socialboxException)
            {
                throw socialboxException;
            }

            throw new TransportException("Request failed", e.getCause());
        }
        catch(TimeoutException e)
        {
            throw new TransportException("Timed out waiting for the server", e);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new TransportException("Interrupted while waiting for the server", e);
        }
    }
}
