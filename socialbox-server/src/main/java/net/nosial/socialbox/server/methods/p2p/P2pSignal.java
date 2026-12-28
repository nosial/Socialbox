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

package net.nosial.socialbox.server.methods.p2p;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.enums.p2p.P2pEnvelopeType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.methods.P2pMethods;
import net.nosial.socialbox.objects.p2p.P2pDelivery;
import net.nosial.socialbox.objects.p2p.P2pEnvelope;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.Calls;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.SignalForwarder;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

import java.util.List;
import java.util.UUID;

@RateLimit(scope = RateLimitScope.SESSION, permits = 1200, seconds = 60)
@RpcMethod(value = StandardMethod.P2P_SIGNAL, requireAuthentication = false, external = true, requires = {FunctionSet.CHATS, FunctionSet.BOARDS})
public final class P2pSignal implements MethodInterface<P2pMethods.P2pSignal, Boolean>
{
    private static final int MAX_RINGS = 3;

    @Override
    public Boolean execute(RequestContext context, P2pMethods.P2pSignal parameters)
    {
        List<P2pEnvelope> envelopes = parameters.envelopes();
        int maxSize = ProtocolConstant.P2P_MAX_SIGNAL.getInt();
        if(envelopes == null || envelopes.isEmpty() || envelopes.size() > P2pMethods.MAX_ENVELOPES)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Send 1 to " + P2pMethods.MAX_ENVELOPES + " envelopes");
        }

        for(P2pEnvelope envelope : envelopes)
        {
            if(envelope == null || !envelope.isWellFormed(maxSize) || !envelope.scope().equals(parameters.scope()))
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Envelopes are well formed, within p2p_max_signal, and of the scope named");
            }
        }

        UUID chatUuid = ChatMessage.parseDirect(parameters.scope());
        if(chatUuid != null)
        {
            direct(context, chatUuid, envelopes);
            return true;
        }

        SpaceAddressInterface space = P2pScopes.require(context, parameters.scope(), parameters.proof(), StandardMethod.P2P_SIGNAL.getName());
        Calls.signal(context.getSession(), space.toString(), space.isPrivate(), space.isPrivate() ? null :
                P2pScopes.standing(space, context.getAddress()), RateLimiter.networkKey(context.getRemoteAddress()), envelopes);
        return true;
    }

    /**
     * Passes a direct chat's envelopes on.
     *
     * @param context The request context.
     * @param chatUuid The chat.
     * @param envelopes The envelopes.
     * @throws SocialboxException With NOT_FOUND if this server runs no direct chats, FORBIDDEN for a session that is
     * not signed in.
     */
    private static void direct(RequestContext context, UUID chatUuid, List<P2pEnvelope> envelopes)
    {
        if(!Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.CHATS))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "This server runs no direct chats");
        }

        if(!context.getSession().isAuthenticated())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Sign in to call");
        }

        BotPolicy.requireFeature(context, BotFeature.DIRECT_CHATS);
        AccountRow self = context.requireAccount();
        PeerAddress peer = DirectChatManager.peerOf(self.uuid(), chatUuid);
        if(peer == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, DirectChatManager.ERROR_NOT_FOUND);
        }

        long ringTtl = ProtocolConstant.P2P_RING_TTL.getValue();
        for(P2pEnvelope envelope : envelopes)
        {
            if(!isDirectShape(envelope))
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A direct chat's envelopes are sealed rings and signals without routes");
            }

            if(envelope.type() == P2pEnvelopeType.RING)
            {
                RateLimiter.acquire("p2p-ring/" + self.uuid() + "/" + chatUuid, MAX_RINGS, (int) Math.max(1, ringTtl / 1000));
            }
        }

        AccountRow local = ServerIdentity.isLocal(peer) ? AccountManager.getAccountByUsername(peer.username()) : null;
        boolean reachesLocal = local != null && self.getAddress().equals(DirectChatManager.peerOf(local.uuid(), chatUuid)) &&
                !RelationshipManager.isBlocked(local, self.getAddress());
        for(P2pEnvelope envelope : envelopes)
        {
            P2pEnvelope stamped = envelope.stamped(self.getAddress(), 0, System.currentTimeMillis());
            if(!envelope.isDirected())
            {
                Calls.deliverToAccount(self.uuid(), stamped);
            }

            if(!ServerIdentity.isLocal(peer))
            {
                SignalForwarder.CALLS.add(new P2pDelivery(self.getAddress(), peer, chatUuid, stamped));
            }
            else if(reachesLocal)
            {
                Calls.deliverToAccount(local.uuid(), stamped);
            }
        }
    }

    /**
     * Returns whether an envelope has a direct chat's shape, a sealed ring or signal routed to no session.
     *
     * @param envelope The envelope.
     * @return True if it does.
     */
    static boolean isDirectShape(P2pEnvelope envelope)
    {
        return (envelope.type() == P2pEnvelopeType.RING || envelope.type() == P2pEnvelopeType.SIGNAL) && envelope.route() == null &&
                envelope.signal() == null && envelope.sealed() != null && (envelope.type() == P2pEnvelopeType.SIGNAL || !envelope.isDirected());
    }
}
