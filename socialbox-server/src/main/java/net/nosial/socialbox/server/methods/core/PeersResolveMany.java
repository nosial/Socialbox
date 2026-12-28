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

package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.PeerResolver;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.PictureManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

@RateLimit(scope = RateLimitScope.DOMAIN, permits = 30000, seconds = 60)
@RpcMethod(value = StandardMethod.PEERS_RESOLVE_MANY, requireAuthentication = false)
public final class PeersResolveMany implements MethodInterface<CoreMethods.PeersResolveMany, List<Peer>>
{
    @Override
    public List<Peer> execute(RequestContext context, CoreMethods.PeersResolveMany parameters)
    {
        if(new LinkedHashSet<>(parameters.peers()).size() != parameters.peers().size())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Each peer is asked once");
        }

        List<ReachPass> passes = parameters.passes() == null ? List.of() : parameters.passes();
        if(passes.size() > parameters.peers().size())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "There are more passes than peers");
        }

        PictureManager.getMany(parameters.peers().stream().filter(ServerIdentity::isLocal).map(PeerAddress::toString).toList());
        List<Peer> peers = new ArrayList<>(parameters.peers().size());
        for(int i = 0; i < parameters.peers().size(); i++)
        {
            PeerAddress peer = parameters.peers().get(i);
            ReachPass pass = i < passes.size() && passes.get(i) != null && passes.get(i).isWellFormed() ? passes.get(i) : null;
            if(context.isRemoteHost() && !ServerIdentity.isLocal(peer))
            {
                peers.add(null);
                continue;
            }

            try
            {
                peers.add(PeerResolver.resolvePeer(context, peer, pass));
            }
            catch(SocialboxException e)
            {
                peers.add(null);
            }
        }

        return peers;
    }
}
