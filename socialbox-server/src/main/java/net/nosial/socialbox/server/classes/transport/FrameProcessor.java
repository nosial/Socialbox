package net.nosial.socialbox.server.classes.transport;

import net.nosial.socialbox.server.classes.Admission;
import net.nosial.socialbox.server.classes.managers.SessionManager;

import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.classes.protocol.Frames;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FrameType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.protocol.TransportError;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.protocol.EnvelopeProcessor;
import net.nosial.socialbox.server.classes.protocol.HandshakeManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FrameProcessor
{
    private static final Logger log = LoggerFactory.getLogger(FrameProcessor.class);

    /**
     * Handles one frame.
     *
     * @param frame The frame bytes ({@code type || payload}).
     * @param connection The connection the frame arrived on.
     */
    public static void handle(byte[] frame, StreamingConnection connection)
    {
        FrameType type;
        try
        {
            type = Frames.type(frame);
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            connection.close();
            return;
        }

        byte[] payload = Frames.payload(frame);
        switch(type)
        {
            case HELLO -> handleHello(payload, connection);
            case ENVELOPE -> handleEnvelope(payload, connection);
            case INFO -> connection.sendFrame(Frames.build(FrameType.INFO_REPLY, Codec.encode(Encoding.MSGPACK, ServerIdentity.getServerInfo())));
            case PING ->
            {
                // A client that keeps its connection alive keeps the sessions on it alive too, including the anonymous
                // sessions of private spaces that only listen for pushes
                connection.getAttachedSessions().forEach(SessionManager::touchSession);
                connection.sendFrame(Frames.build(FrameType.PONG, null));
            }
            case PONG -> { }
            default -> connection.close();
        }
    }

    /**
     * Answers a client hello.
     *
     * @param payload The MessagePack client hello.
     * @param connection The connection.
     */
    private static void handleHello(byte[] payload, StreamingConnection connection)
    {
        try
        {
            ClientHello hello = Codec.decode(Encoding.MSGPACK, payload, ClientHello.class);
            connection.sendFrame(Frames.build(FrameType.HELLO_REPLY, Codec.encode(Encoding.MSGPACK, Admission.admit(() -> HandshakeManager.hello(hello, connection.getRemoteAddress())))));
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            sendError(connection, e, 0);
        }
        catch(RuntimeException e)
        {
            log.error("Failed to answer a hello", e);
            sendError(connection, e, 0);
        }
    }

    /**
     * Processes an envelope.
     *
     * @param payload The envelope bytes.
     * @param connection The connection.
     */
    private static void handleEnvelope(byte[] payload, StreamingConnection connection)
    {
        long ref = 0;
        try
        {
            SealedEnvelope envelope = SealedEnvelope.fromBytes(payload);
            ref = envelope.header().seq();
            SealedEnvelope response = EnvelopeProcessor.process(envelope, connection.getTransport(), connection, connection.getRemoteAddress());
            if(response != null)
            {
                connection.sendEnvelope(response);
            }
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            sendError(connection, e, ref);
        }
        catch(RuntimeException e)
        {
            log.error("Failed to process an envelope", e);
            sendError(connection, e, ref);
        }
    }

    /**
     * Sends an unauthenticated transport error.
     *
     * @param connection The connection.
     * @param failure The error.
     * @param ref The sequence number the error refers to.
     */
    private static void sendError(StreamingConnection connection, Throwable failure, long ref)
    {
        TransportException error = Errors.transport(failure);
        TransportError transportError = new TransportError(error.getError().getCode(), error.getMessage(), ref, error.getData());
        connection.sendFrame(Frames.build(FrameType.ERROR, Codec.encode(Encoding.MSGPACK, transportError)));
    }
}
