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

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.protocol.ReplayWindow;
import net.nosial.socialbox.classes.protocol.Transcript;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.Envelope;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import net.nosial.socialbox.objects.protocol.FinishResult;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.protocol.SessionKeys;
import net.nosial.socialbox.objects.protocol.TransportKey;
import net.nosial.socialbox.objects.server.ServerHello;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public final class Session
{
    private static final int SERVER_WINDOW = TransportKey.EPOCH_LENGTH;

    private final UUID sessionUuid;
    private final TransportKey clientKey;
    private final TransportKey serverKey;
    private final AtomicLong seq;
    private final ReplayWindow serverWindow;
    private final long maxClockSkew;
    private final long created;

    /**
     * Creates a session.
     *
     * @param sessionUuid The session identifier.
     * @param clientKey The key of what the client sends.
     * @param serverKey The key of what the server sends.
     * @param replayWindow The server's {@code replay_window}.
     * @param maxClockSkew The server's {@code max_clock_skew} in milliseconds.
     */
    public Session(UUID sessionUuid, TransportKey clientKey, TransportKey serverKey, int replayWindow, long maxClockSkew)
    {
        this.sessionUuid = sessionUuid;
        this.clientKey = clientKey;
        this.serverKey = serverKey;
        this.created = System.currentTimeMillis();
        this.seq = new AtomicLong();
        this.maxClockSkew = maxClockSkew;
        // Server envelopes can arrive out of order (pushes and answers are sealed on different threads); the receiving
        // side chooses how far back it accepts, and a lost push costs a catch-up
        this.serverWindow = new ReplayWindow(0, Math.max(replayWindow, SERVER_WINDOW));
    }

    /**
     * Completes a handshake. It checks the server's signature over the transcript with its host key (which the caller
     * has verified against DNS and the pins), derives the session keys and returns the session.
     *
     * @param clientHello The hello the client sent.
     * @param serverHello The hello the server answered.
     * @param ephemeral The client's ephemeral key pair.
     * @param replayWindow The server's {@code replay_window}.
     * @param maxClockSkew The server's {@code max_clock_skew} in milliseconds.
     * @return The session, and the transcript for the FINISH signatures.
     * @throws SocialboxException If the server answered with another protocol version.
     * @throws SocialboxException If the server's signature is invalid.
     */
    public static Established establish(ClientHello clientHello, ServerHello serverHello, KeyExchangeKeyPair ephemeral, int replayWindow, long maxClockSkew)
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
        return new Established(new Session(serverHello.sessionUuid(), new TransportKey(0, keys.clientToServer()), new TransportKey(0, keys.serverToClient()), replayWindow, maxClockSkew), transcript);
    }

    /**
     * Seals the FINISH envelope, which says who the session is and proves it.
     *
     * @param transcript The handshake transcript.
     * @param finish What the client claims, without signatures.
     * @param identityKeyPair The session's signing key, null for anonymous sessions.
     * @param accountKeyPair The account key pair, which a session the account log does not list yet needs to sign in, null
     *                       without the identity file.
     * @return The envelope.
     */
    public SealedEnvelope sealFinish(byte[] transcript, ClientFinish finish, SigningKeyPair identityKeyPair, SigningKeyPair accountKeyPair)
    {
        ClientFinish signed = identityKeyPair == null ? finish : finish.signed(identityKeyPair.sign(Transcript.finishSignatureInput(transcript, finish)),
                accountKeyPair == null ? null : accountKeyPair.sign(Transcript.accountProofInput(transcript, finish)));
        return this.seal(EnvelopeType.FINISH, Capnp.encode(signed));
    }

    /**
     * Seals a MESSAGES envelope.
     *
     * @param body The packed RPC messages.
     * @return The envelope.
     */
    public SealedEnvelope sealMessages(byte[] body)
    {
        return this.seal(EnvelopeType.MESSAGES, body);
    }

    private SealedEnvelope seal(EnvelopeType type, byte[] body)
    {
        EnvelopeHeader header = EnvelopeHeader.now(type, this.sessionUuid, this.nextSeq());
        byte[] key = this.clientKey.at(header.seq());
        this.clientKey.advance(header.seq());
        return Envelope.seal(header, key, body);
    }

    /**
     * Opens the server's FINISH envelope.
     *
     * @param sealed The envelope.
     * @return The session, or why the server refused it.
     * @throws SocialboxException If it does not authenticate.
     * @throws IllegalArgumentException If it is not a fresh finish of this handshake.
     */
    public FinishResult openFinish(SealedEnvelope sealed)
    {
        return Capnp.decode(this.open(sealed, EnvelopeType.FINISH).body(), FinishResult.class, ProtocolConstant.MAX_FRAME_SIZE.getInt());
    }

    /**
     * Opens a MESSAGES envelope of the server. Its sequence number is checked against a
     * replay window, since none is bound to a request of the client.
     *
     * @param sealed The envelope.
     * @return The opened envelope.
     * @throws SocialboxException If it does not authenticate.
     * @throws IllegalArgumentException If it is not a fresh envelope of this session, or was seen before.
     */
    public Envelope open(SealedEnvelope sealed)
    {
        return this.open(sealed, EnvelopeType.MESSAGES);
    }

    private Envelope open(SealedEnvelope sealed, EnvelopeType type)
    {
        Envelope envelope = Envelope.open(sealed, this.serverKey.at(sealed.header().seq()));
        EnvelopeHeader header = envelope.header();
        if(header.type() != type || !this.sessionUuid.equals(header.sessionUuid()))
        {
            throw new IllegalArgumentException("The server sent an unexpected envelope");
        }

        if(!isFresh(header))
        {
            throw new IllegalArgumentException("The server's envelope time is outside the allowed clock skew");
        }

        if(!this.serverWindow.accept(header.seq()))
        {
            throw new IllegalArgumentException("The server's envelope was received before");
        }

        this.serverKey.advance(header.seq());
        return envelope;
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
     * Returns how long ago the handshake made the transport keys.
     *
     * @return The age in milliseconds.
     */
    public long getAge()
    {
        return System.currentTimeMillis() - this.created;
    }

    /**
     * Continues after the highest sequence number the server received, as its authenticated replay refusal said. The
     * counter only moves forward, so concurrent refusals do not add up. Their requests are sent again just past the
     * server's window instead of spread over several windows (where the lower ones would be refused once more).
     *
     * @param highest The server's highest received sequence number (or its restored floor).
     * @return False if the value is unusable (negative, too far ahead, or leaving no sequence numbers); the counter is unchanged then.
     */
    public boolean advancePast(long highest)
    {
        if(highest < 0 || highest >= EnvelopeHeader.MAX_SEQ || highest / TransportKey.EPOCH_LENGTH - this.clientKey.getEpoch() >= TransportKey.MAX_SKIPPED)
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
