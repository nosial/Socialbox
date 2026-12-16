package net.nosial.socialbox.server.classes.protocol;

import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.classes.Admission;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.protocol.Transcript;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.protocol.Envelope;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.server.classes.managers.SessionKeyManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.classes.rpc.SessionRpc;
import net.nosial.socialbox.classes.rpc.RpcMethods;
import net.nosial.socialbox.classes.rpc.RpcState;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.server.interfaces.ConnectionInterface;
import net.nosial.socialbox.server.objects.PendingHandshake;
import net.nosial.socialbox.server.objects.SessionRow;


import java.net.InetAddress;
import java.util.Map;

public final class EnvelopeProcessor
{
    /**
     * Processes an envelope.
     *
     * @param envelope The sealed envelope, from a frame or rebuilt from HTTP headers and body.
     * @param transport The transport it arrived on.
     * @param connection The connection, null for HTTP.
     * @param remote The client's network address, null if unknown.
     * @return The answering envelope, or null if there is nothing to answer (only notifications).
     * @throws SocialboxException If the envelope is rejected; reported as an unauthenticated transport error.
     */
    public static SealedEnvelope process(SealedEnvelope envelope, TransportType transport, ConnectionInterface connection, InetAddress remote)
    {
        if(envelope.payload().length > Configuration.getLimitsConfiguration().get(ServerProperty.MAX_FRAME_SIZE))
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The envelope is too large");
        }

        EnvelopeHeader header = envelope.header();
        if(!Protocol.isCompatible(header.version()))
        {
            throw new SocialboxException(StandardError.UNSUPPORTED_VERSION, "Unsupported envelope version");
        }

        SealedEnvelope answer = Admission.admit(() -> switch(header.type())
        {
            case FINISH -> finish(envelope, transport);
            case MESSAGES -> request(envelope, transport, connection, remote);
        });

        TransientStore.barrier();
        return answer;
    }

    /**
     * Finishes a handshake. It verifies the identity's signature over the transcript and creates the session.
     *
     * @param sealed The envelope.
     * @param transport The transport.
     * @return The answering envelope with the session information.
     */
    private static SealedEnvelope finish(SealedEnvelope sealed, TransportType transport)
    {
        EnvelopeHeader header = sealed.header();
        PendingHandshake handshake = HandshakeManager.get(header.sessionUuid());
        if(handshake == null)
        {
            throw new SocialboxException(StandardError.SESSION_NOT_FOUND, "Unknown or expired handshake");
        }

        Envelope envelope = open(sealed, handshake.keys().clientToServer());
        if(header.seq() != 1)
        {
            throw new SocialboxException(StandardError.HANDSHAKE_FAILED, "The finish must be the first envelope");
        }

        requireCurrent(header);
        if(handshake.hello().identityKey() != null &&
                !Cryptography.verify(handshake.hello().identityKey(), Transcript.finishSignatureInput(handshake.transcript()), envelope.signature()))
        {
            throw new SocialboxException(StandardError.INVALID_SIGNATURE, "The finish is not signed by the identity key");
        }

        if(!HandshakeManager.complete(handshake))
        {
            throw new SocialboxException(StandardError.SESSION_NOT_FOUND, "The handshake was already finished");
        }

        SessionRow session = SessionEstablisher.establish(handshake);
        return SessionRpc.of(session).seal(Capnp.encode(SessionManager.toInformation(session)));
    }

    /**
     * Processes a batch of requests.
     *
     * @param sealed The envelope.
     * @param transport The transport.
     * @param connection The connection, null for HTTP.
     * @param remote The client's network address, null if unknown.
     * @return The answering envelope, or null if the batch only held notifications.
     */
    private static SealedEnvelope request(SealedEnvelope sealed, TransportType transport, ConnectionInterface connection, InetAddress remote)
    {
        EnvelopeHeader header = sealed.header();
        SessionRow session = SessionManager.getSession(header.sessionUuid());
        if(session == null)
        {
            throw new SocialboxException(StandardError.SESSION_NOT_FOUND, "Unknown session");
        }

        if(SessionManager.isExpired(session))
        {
            throw new SocialboxException(StandardError.SESSION_EXPIRED, "The session expired or was closed");
        }

        Envelope envelope = open(sealed, session.getKeys().clientToServer());
        requireCurrent(header);

        if(session.getIdentityKey() != null &&
                !Cryptography.verify(session.getIdentityKey(), Envelope.requestSignatureInput(envelope.headerBytes(), envelope.body()), envelope.signature()))
        {
            throw new SocialboxException(StandardError.INVALID_SIGNATURE, "The request is not signed by the session's identity key");
        }

        if(!session.getReplayWindow().accept(header.seq()))
        {
            return refuseReplay(session, header, envelope);
        }

        SessionManager.reserveClientSeq(session, header.seq());
        SessionManager.touchSession(session);
        if(session.getAccountUuid() != null && session.getIdentityKey() != null)
        {
            SessionKeyManager.touch(session.getAccountUuid(), session.getIdentityKey());
        }

        if(connection != null)
        {
            connection.attach(session);
        }

        if(session.isExternal() && !session.isHost() && System.currentTimeMillis() >= session.getStandingExpires())
        {
            refreshStanding(session);
        }

        SessionRpc rpc = SessionRpc.of(session);
        byte[] answer = rpc.receive(envelope.body(), new RequestContext(session, transport, connection, remote), connection);
        if(rpc.isListening() && session.getAddress() != null && session.isAuthenticated())
        {
            UpdateHub.autoSubscribe(session, rpc);
        }

        return answer == null ? null : rpc.seal(answer);
    }

    /**
     * Creates a sealed refusal response for an envelope rejected by replay protection.
     *
     * @param session The session whose replay window identified the envelope as replayed or stale.
     * @param header The envelope header containing the sequence number checked against the replay window.
     * @param envelope The opened envelope whose contained RPC calls are refused.
     * @return A sealed envelope containing refusal results for the replayed or stale request.
     * @throws SocialboxException If the refusal response cannot be created.
     */
    private static SealedEnvelope refuseReplay(SessionRow session, EnvelopeHeader header, Envelope envelope)
    {
        boolean seen = session.getReplayWindow().wasSeen(header.seq());
        String message = seen ? "The envelope was already received" : "The request is older than the replay window and did not run";
        Map<String, Object> data = Map.of("reason", seen ? "seen" : "stale", "highest", session.getReplayWindow().getHighest());
        byte[] refusals = RpcState.refuseAll(SessionRpc.read(envelope.body()), new SocialboxException(StandardError.REPLAY_DETECTED, message, data),
                RpcMethods.errorResults());
        if(refusals == null)
        {
            throw new SocialboxException(StandardError.REPLAY_DETECTED, message);
        }

        return SessionRpc.of(session).seal(refusals);
    }

    /**
     * Re-confirms a remote peer session with the user's home server and account log, closing the session if the user
     * is no longer in good standing or the session was revoked.
     *
     * @param session The session.
     */
    public static void refreshStanding(SessionRow session)
    {
        try
        {
            Standing standing;
            try
            {
                standing = Federation.requireRemoteSession(session.getAddress(), session.getIdentityKey());
            }
            catch(SocialboxException e)
            {
                if(e.getError() != StandardError.STANDING_INVALID && e.getError() != StandardError.SESSION_NOT_ACTIVE)
                {
                    throw e;
                }

                SessionManager.closeSession(session);
                throw new SocialboxException(StandardError.SESSION_EXPIRED, "The home server no longer vouches for this session");
            }

            session.setStandingExpires(standing.expires());
            SessionManager.updateSession(session);
        }
        catch(SocialboxException e)
        {
            if(e.getError() == StandardError.SESSION_EXPIRED)
            {
                throw e;
            }

            throw new SocialboxException(StandardError.STANDING_INVALID, "The home server could not confirm the session: " + e.getMessage());
        }
    }

    /**
     * Opens an envelope, reporting authentication failures uniformly.
     *
     * @param sealed The envelope.
     * @param key The client to server key.
     * @return The opened envelope.
     */
    private static Envelope open(SealedEnvelope sealed, byte[] key)
    {
        try
        {
            return Envelope.open(sealed, key);
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            throw new SocialboxException(StandardError.CRYPTOGRAPHIC_ERROR, "The envelope does not authenticate");
        }
    }

    /**
     * Rejects envelopes whose time is outside the allowed clock skew.
     *
     * @param header The header.
     */
    private static void requireCurrent(EnvelopeHeader header)
    {
        if(!header.isFresh(System.currentTimeMillis(), Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_CLOCK_SKEW)))
        {
            throw new SocialboxException(StandardError.EXPIRED, "The envelope time is outside the allowed clock skew");
        }
    }
}
