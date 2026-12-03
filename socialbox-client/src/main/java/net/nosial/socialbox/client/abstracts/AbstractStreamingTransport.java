package net.nosial.socialbox.client.abstracts;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.protocol.Frames;
import net.nosial.socialbox.client.interfaces.TransportInterface;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.EnvelopeType;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

public abstract class AbstractStreamingTransport implements TransportInterface
{
    protected static final long TIMEOUT = SocialboxClient.DEFAULT_TIMEOUT;
    private final Map<Long, CompletableFuture<SealedEnvelope>> pendingEnvelopes;
    private final ReentrantLock controlLock;
    private final ExecutorService pushExecutor;
    private volatile CompletableFuture<byte[]> pendingControl;
    private volatile FrameType expectedControl;
    private volatile Consumer<SealedEnvelope> pushListener;
    private volatile boolean closed;
    private volatile int maxFrameSize = (int) ServerProperty.MAX_FRAME_SIZE.getMaximum();
    private volatile SocialboxException fatalError;

    /**
     * Initializes the shared state.
     */
    protected AbstractStreamingTransport()
    {
        this.pendingEnvelopes = new ConcurrentHashMap<>();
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
     * Lowers the largest frame this transport accepts to the server's {@code max_frame_size}, once the server's
     * information is known. Before that, frames are capped at the protocol's largest value.
     *
     * @param maxFrameSize The server's limit in bytes.
     */
    public void setMaxFrameSize(int maxFrameSize)
    {
        this.maxFrameSize = maxFrameSize;
    }

    /**
     * Returns the largest frame payload this transport accepts.
     *
     * @return The size in bytes.
     */
    protected int getMaxFrameSize()
    {
        return this.maxFrameSize;
    }

    /**
     * Closes the underlying connection.
     */
    protected abstract void closeConnection();

    /**
     * {@inheritDoc}
     */
    @Override
    public ServerInfo getInformation()
    {
        byte[] payload = this.control(FrameType.INFO, new byte[0], FrameType.INFO_REPLY);
        return Codec.decode(Encoding.MSGPACK, payload, ServerInfo.class);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ServerHello hello(ClientHello hello)
    {
        byte[] payload = this.control(FrameType.HELLO, Codec.encode(Encoding.MSGPACK, hello), FrameType.HELLO_REPLY);
        return Codec.decode(Encoding.MSGPACK, payload, ServerHello.class);
    }

    /**
     * Sends a keep-alive ping and waits for the pong.
     */
    @Override
    public boolean ping()
    {
        this.control(FrameType.PING, new byte[0], FrameType.PONG);
        return true;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SealedEnvelope exchange(SealedEnvelope request, long timeoutMillis)
    {
        this.requireUsable();
        long seq = request.header().seq();
        CompletableFuture<SealedEnvelope> future = new CompletableFuture<>();
        this.pendingEnvelopes.put(seq, future);
        try
        {
            this.send(Frames.build(FrameType.ENVELOPE, request.toBytes()));
            // The caller's timeout holds, short or long (a long poll); without one the transport's default applies
            return await(future, timeoutMillis > 0 ? timeoutMillis : TIMEOUT);
        }
        finally
        {
            this.pendingEnvelopes.remove(seq);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setPushListener(Consumer<SealedEnvelope> listener)
    {
        this.pushListener = listener;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isConnected()
    {
        return !this.closed;
    }

    /**
     * {@inheritDoc}
     */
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
            this.close();
        }
    }

    /**
     * Handles a connection failure, every pending request fails.
     *
     * @param cause The failure.
     */
    protected void onFailure(Throwable cause)
    {
        this.closed = true;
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
     * @return The reply payload.
     */
    private byte[] control(FrameType type, byte[] payload, FrameType reply)
    {
        this.controlLock.lock();
        try
        {
            this.requireUsable();
            CompletableFuture<byte[]> future = new CompletableFuture<>();
            this.expectedControl = reply;
            this.pendingControl = future;
            this.send(Frames.build(type, payload));
            return await(future, TIMEOUT);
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
     * Routes an envelope to the request it answers, or to the push listener.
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

        if(envelope.header().type() == EnvelopeType.RESPONSE)
        {
            CompletableFuture<SealedEnvelope> future = this.pendingEnvelopes.get(envelope.header().ref());
            if(future != null)
            {
                future.complete(envelope);
            }

            return;
        }

        Consumer<SealedEnvelope> listener = this.pushListener;
        if(envelope.header().type() == EnvelopeType.EVENT && listener != null && !this.pushExecutor.isShutdown())
        {
            this.pushExecutor.execute(() -> listener.accept(envelope));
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
            CompletableFuture<SealedEnvelope> future = this.pendingEnvelopes.get(error.ref());
            if(future != null)
            {
                future.completeExceptionally(exception);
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
     * Fails every pending request.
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

        for(CompletableFuture<SealedEnvelope> future : this.pendingEnvelopes.values())
        {
            future.completeExceptionally(failure);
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
