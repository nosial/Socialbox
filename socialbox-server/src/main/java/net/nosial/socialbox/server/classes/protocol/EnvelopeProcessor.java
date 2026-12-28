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

package net.nosial.socialbox.server.classes.protocol;

import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.classes.Admission;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.objects.protocol.Envelope;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import net.nosial.socialbox.objects.protocol.FinishResult;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.SessionKeyManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.classes.rpc.SessionRpc;
import net.nosial.socialbox.classes.rpc.RpcMethods;
import net.nosial.socialbox.classes.rpc.RpcState;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.server.classes.transport.Errors;
import net.nosial.socialbox.server.interfaces.ConnectionInterface;
import net.nosial.socialbox.server.objects.PendingHandshake;
import net.nosial.socialbox.server.objects.SessionRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.util.Map;

public final class EnvelopeProcessor
{
    private static final Logger log = LoggerFactory.getLogger(EnvelopeProcessor.class);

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
        if(envelope.payload().length > ProtocolConstant.MAX_FRAME_SIZE.getValue())
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The envelope is too large");
        }

        EnvelopeHeader header = envelope.header();
        if(!Protocol.isCompatible(header.version()))
        {
            throw new SocialboxException(StandardError.UNSUPPORTED_VERSION, "Unsupported envelope version");
        }

        return Admission.admit(() -> switch(header.type())
        {
            case FINISH -> finish(envelope);
            case MESSAGES -> request(envelope, transport, connection, remote);
        });
    }

    /**
     * Finishes a handshake. It opens the finish, verifies who the client is and creates or renews the session. Once the
     * finish opened, a refusal is sealed like the session would be, so nobody on the path learns whether a name exists.
     *
     * @param sealed The envelope.
     * @return The answering envelope with the session information, or why there is no session.
     */
    private static SealedEnvelope finish(SealedEnvelope sealed)
    {
        EnvelopeHeader header = sealed.header();
        PendingHandshake handshake = HandshakeManager.get(header.sessionUuid());
        if(handshake == null)
        {
            if(SessionManager.getSession(header.sessionUuid()) != null)
            {
                throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "The handshake was already finished");
            }

            throw new SocialboxException(StandardError.SESSION_NOT_FOUND, "Unknown or expired handshake");
        }

        Envelope envelope = open(sealed, handshake.keys().clientToServer());
        if(header.seq() != 1)
        {
            throw new SocialboxException(StandardError.HANDSHAKE_FAILED, "The finish must be the first envelope");
        }

        requireCurrent(header);
        if(!HandshakeManager.complete(handshake))
        {
            throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "The handshake was already finished");
        }

        FinishResult result;
        try
        {
            PendingHandshake finished = handshake.finished(Capnp.decode(envelope.body(), ClientFinish.class, ProtocolConstant.MAX_FRAME_SIZE.getInt()));
            HandshakeManager.verify(finished);
            SessionRow session = SessionEstablisher.establish(finished);
            TransientStore.barrier();
            result = new FinishResult(SessionManager.toInformation(session), null);
        }
        catch(RuntimeException e)
        {
            // Every code of a refusal is kept, also those that otherwise only travel as transport errors
            SocialboxException error = e instanceof SocialboxException refusal ? refusal : Errors.rpc(e);
            if(error.getError() == StandardError.INTERNAL_SERVER_ERROR)
            {
                log.error("Failed to finish a handshake", e);
                error = new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, "Internal server error");
            }
            else
            {
                log.debug("Refused handshake {}: {} {}", header.sessionUuid(), error.getError(), error.getMessage());
            }

            result = new FinishResult(null, new FinishResult.Failure(error.getError().getCode(), error.getMessage(), error.getData()));
        }

        return Envelope.seal(EnvelopeHeader.now(EnvelopeType.FINISH, header.sessionUuid(), 1), handshake.keys().serverToClient(), Capnp.encode(result));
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
            if(HandshakeManager.get(header.sessionUuid()) != null)
            {
                throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "The handshake is not finished");
            }

            throw new SocialboxException(StandardError.SESSION_NOT_FOUND, "Unknown session");
        }

        if(SessionManager.isExpired(session))
        {
            throw new SocialboxException(StandardError.SESSION_EXPIRED, "The session expired or was closed");
        }

        if(session.getClientKey().isDeleted(header.seq()))
        {
            throw new SocialboxException(StandardError.SESSION_EXPIRED, "The session moved past the keys of this envelope");
        }

        Envelope envelope = open(sealed, transportKey(session, header.seq()));
        requireCurrent(header);

        if(!session.getReplayWindow().accept(header.seq()))
        {
            return refuseReplay(session, header, envelope);
        }

        session.getClientKey().advance(header.seq());
        SessionManager.reserveClientSeq(session, header.seq());
        SessionManager.confirm(session);
        SessionManager.touchSession(session);
        if(session.getAccountUuid() != null && session.getIdentityKey() != null)
        {
            SessionKeyManager.touch(session.getAccountUuid(), session.getIdentityKey());
        }

        if(connection != null)
        {
            connection.attach(session);
        }

        if(isStandingDue(session))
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
        log.debug("Refused envelope {} of session {}, which is {}", header.seq(), session.getUuid(), seen ? "a replay" : "too old");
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
     * Returns whether a session of another domain must be confirmed again before it is served.
     *
     * @param session The session.
     * @return True once its standing or host key check ran out; never for this server's own accounts and operator.
     */
    public static boolean isStandingDue(SessionRow session)
    {
        return session.isExternal() && !ServerIdentity.isLocal(session.getAddress()) && System.currentTimeMillis() >= session.getStandingExpires();
    }

    /**
     * Re-confirms a remote peer session with the user's home server and account log, closing the session if the user
     * is no longer in good standing or the session was revoked. A session of another server is closed once its host key
     * is no longer trusted.
     *
     * @param session The session.
     */
    public static void refreshStanding(SessionRow session)
    {
        try
        {
            if(session.isHost())
            {
                if(!Federation.isTrustedHostKey(session.getAddress().domain(), session.getIdentityKey()))
                {
                    log.debug("The host key of session {} is no longer trusted for {}", session.getUuid(), session.getAddress().domain());
                    SessionManager.closeSession(session);
                    throw new SocialboxException(StandardError.SESSION_EXPIRED, "The session's host key is no longer trusted");
                }

                session.setStandingExpires(System.currentTimeMillis() + Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_STANDING_LIFETIME));
                SessionManager.updateSession(session);
                return;
            }

            Standing standing;
            try
            {
                standing = Federation.requireRemoteSession(session.getAddress(), session.getIdentityKey(), session.getVisit());
            }
            catch(SocialboxException e)
            {
                if(e.getError() != StandardError.STANDING_INVALID && e.getError() != StandardError.SESSION_NOT_ACTIVE && e.getError() != StandardError.FORBIDDEN)
                {
                    throw e;
                }

                log.debug("Session {} lost its standing: {} {}", session.getUuid(), e.getError(), e.getMessage());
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

    private static byte[] transportKey(SessionRow session, long seq)
    {
        try
        {
            return session.getClientKey().at(seq);
        }
        catch(CryptographyException e)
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
