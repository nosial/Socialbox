package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.protocol.ReplayWindow;
import net.nosial.socialbox.classes.protocol.Transcript;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.Envelope;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.protocol.SessionKeys;
import net.nosial.socialbox.objects.server.ServerHello;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public final class Session
{
    private static final int EVENT_WINDOW = 1 << 16;

    private final UUID sessionUuid;
    private final SessionKeys keys;
    private final SigningKeyPair identityKeyPair;
    private final AtomicLong seq;
    private final ReplayWindow eventWindow;
    private final long maxClockSkew;

    /**
     * Creates a session.
     *
     * @param sessionUuid The session identifier.
     * @param keys The session keys.
     * @param identityKeyPair The key that signs requests, null for anonymous sessions.
     * @param lastSeq The last sequence number used (0 for a new session).
     * @param replayWindow The server's {@code replay_window}.
     * @param maxClockSkew The server's {@code max_clock_skew} in milliseconds.
     */
    public Session(UUID sessionUuid, SessionKeys keys, SigningKeyPair identityKeyPair, long lastSeq, int replayWindow, long maxClockSkew)
    {
        this.sessionUuid = sessionUuid;
        this.keys = keys;
        this.identityKeyPair = identityKeyPair;
        this.seq = new AtomicLong(lastSeq);
        this.maxClockSkew = maxClockSkew;
        // Events share the server's sequence counter with answers, so under heavy traffic an event can arrive far
        // behind newer answers; the receiving side chooses how far back it accepts, and losing an event costs a resync
        this.eventWindow = new ReplayWindow(0, Math.max(replayWindow, EVENT_WINDOW));
    }

    /**
     * Completes a handshake. It checks the server's signature over the transcript with its host key (which the caller
     * has verified against DNS and the pins), derives the session keys and returns the session.
     *
     * @param clientHello The hello the client sent.
     * @param serverHello The hello the server answered.
     * @param ephemeral The client's ephemeral key pair.
     * @param identityKeyPair The key that signs requests, null for anonymous sessions.
     * @param replayWindow The server's {@code replay_window}.
     * @param maxClockSkew The server's {@code max_clock_skew} in milliseconds.
     * @return The session, and the transcript for the FINISH signature.
     * @throws SocialboxException If the server answered with another protocol version.
     * @throws SocialboxException If the server's signature is invalid.
     */
    public static Established establish(ClientHello clientHello, ServerHello serverHello, KeyExchangeKeyPair ephemeral, SigningKeyPair identityKeyPair, int replayWindow, long maxClockSkew)
    {
        if(!Protocol.isCompatible(serverHello.version()))
        {
            throw new IllegalArgumentException(String.format("The server answered with protocol version %s", serverHello.version()));
        }

        if(serverHello.sessionUuid() == null || serverHello.encapsulation() == null || serverHello.hostKey() == null)
        {
            throw new IllegalArgumentException("The server hello is incomplete");
        }

        byte[] transcript = Transcript.compute(clientHello, serverHello);
        if(!Cryptography.verify(serverHello.hostKey(), Transcript.serverSignatureInput(transcript), serverHello.signature()))
        {
            throw new CryptographyException("The server's handshake signature is invalid");
        }

        SessionKeys keys = SessionKeys.derive(transcript, ephemeral.decapsulate(serverHello.encapsulation()));
        return new Established(new Session(serverHello.sessionUuid(), keys, identityKeyPair, 0, replayWindow, maxClockSkew), transcript);
    }

    /**
     * Seals the FINISH envelope, proving possession of the identity key by signing the transcript (empty when
     * anonymous).
     *
     * @param transcript The handshake transcript.
     * @return The envelope.
     */
    public SealedEnvelope sealFinish(byte[] transcript)
    {
        byte[] signature = this.identityKeyPair == null ? new byte[0] : this.identityKeyPair.sign(Transcript.finishSignatureInput(transcript));
        return Envelope.seal(EnvelopeHeader.now(EnvelopeType.FINISH, this.sessionUuid, this.nextSeq(), 0), this.keys.clientToServer(), new byte[0], signature);
    }

    /**
     * Seals a REQUEST envelope, signed by the identity key over the header and the body.
     *
     * @param body The encoded RPC batch.
     * @return The envelope.
     */
    public SealedEnvelope sealRequest(byte[] body)
    {
        EnvelopeHeader header = EnvelopeHeader.now(EnvelopeType.REQUEST, this.sessionUuid, this.nextSeq(), 0);
        byte[] signature = this.identityKeyPair == null ? new byte[0] : this.identityKeyPair.sign(Envelope.requestSignatureInput(header.encode(), body));
        return Envelope.seal(header, this.keys.clientToServer(), body, signature);
    }

    /**
     * Opens the envelope answering a request.
     *
     * @param response The envelope the server answered with.
     * @param request The request it must answer.
     * @return The opened envelope.
     * @throws SocialboxException If it does not authenticate.
     * @throws SocialboxException If it is not this session's RESPONSE to the request, or outside the clock skew.
     */
    public Envelope openResponse(SealedEnvelope response, SealedEnvelope request)
    {
        if(response == null)
        {
            throw new IllegalArgumentException("The server did not answer the request");
        }

        Envelope envelope = Envelope.open(response, this.keys.serverToClient());
        EnvelopeHeader header = envelope.header();
        if(header.type() != EnvelopeType.RESPONSE || header.ref() != request.header().seq() || !this.sessionUuid.equals(header.sessionUuid()))
        {
            throw new IllegalArgumentException("The server answered with an unexpected envelope");
        }

        if(!isFresh(header))
        {
            throw new IllegalArgumentException("The server's envelope time is outside the allowed clock skew");
        }

        return envelope;
    }

    /**
     * Opens a pushed EVENT envelope.
     *
     * @param event The envelope.
     * @return The opened envelope, or null if it is not a fresh event of this session or was seen before.
     * @throws SocialboxException If it does not authenticate.
     */
    public Envelope openEvent(SealedEnvelope event)
    {
        Envelope envelope = Envelope.open(event, this.keys.serverToClient());
        EnvelopeHeader header = envelope.header();
        if(header.type() != EnvelopeType.EVENT || !this.sessionUuid.equals(header.sessionUuid()) || !isFresh(header))
        {
            return null;
        }

        // Responses are bound to their request by ref; events have none, so their sequence numbers drop replays
        return this.eventWindow.accept(header.seq()) ? envelope : null;
    }

    /**
     * Returns the session identifier.
     *
     * @return The identifier.
     */
    public UUID getSessionUuid()
    {
        return this.sessionUuid;
    }

    /**
     * Returns the session keys.
     *
     * @return The keys.
     */
    public SessionKeys getKeys()
    {
        return this.keys;
    }

    /**
     * Returns the last sequence number used.
     *
     * @return The sequence number.
     */
    public long getSeq()
    {
        return this.seq.get();
    }

    /**
     * Continues after the highest sequence number the server received, as its authenticated replay refusal said. The
     * counter only moves forward, so concurrent refusals do not add up. Their requests are sent again just past the
     * server's window instead of spread over several windows (where the lower ones would be refused once more).
     *
     * @param highest The server's highest received sequence number (or its restored floor).
     * @return False if the value is unusable (negative, or leaving no sequence numbers); the counter is unchanged then.
     */
    public boolean advancePast(long highest)
    {
        if(highest < 0 || highest >= EnvelopeHeader.MAX_SEQ)
        {
            return false;
        }

        this.seq.accumulateAndGet(highest, Math::max);
        return true;
    }

    /**
     * Returns the next sequence number.
     *
     * @return The sequence number.
     * @throws SocialboxException If the session ran out of sequence numbers.
     */
    private long nextSeq()
    {
        long next = this.seq.incrementAndGet();
        if(next <= 0 || next > EnvelopeHeader.MAX_SEQ)
        {
            throw new IllegalArgumentException("The session exhausted its sequence numbers");
        }

        return next;
    }

    /**
     * Returns whether an envelope's time is within the allowed clock skew.
     *
     * @param header The header.
     * @return True if fresh.
     */
    private boolean isFresh(EnvelopeHeader header)
    {
        return header.isFresh(System.currentTimeMillis(), this.maxClockSkew);
    }

    /**
     * A session right after the server's hello was verified, with the transcript the FINISH signs.
     *
     * @param session The session.
     * @param transcript The transcript hash.
     */
    public record Established(Session session, byte[] transcript)
    {
    }
}
