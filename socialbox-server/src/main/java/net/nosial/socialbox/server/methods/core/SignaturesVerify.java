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
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.classes.cryptography.ContentSignature;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.SignatureStatus;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.SignatureVerification;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.PeerResolver;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 150, seconds = 60)
@RpcMethod(value = StandardMethod.SIGNATURES_VERIFY, requireAuthentication = false)
public final class SignaturesVerify implements MethodInterface<CoreMethods.SignaturesVerify, SignatureVerification>
{
    private static final String ERROR_HASH = "sha256 must be a 32 byte hash";

    @Override
    public SignatureVerification execute(RequestContext context, CoreMethods.SignaturesVerify parameters)
    {
        if(parameters.sha256().length != Cryptography.HASH_LENGTH)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, ERROR_HASH);
        }

        long time = parameters.time() == null ? 0 : parameters.time();
        long now = System.currentTimeMillis();
        AccountState state;
        try
        {
            state = PeerResolver.resolveAccountState(parameters.peer());
        }
        catch(SocialboxException e)
        {
            return new SignatureVerification(e.getError() == StandardError.PEER_NOT_FOUND ? SignatureStatus.NOT_FOUND : SignatureStatus.RESOLUTION_ERROR,
                    null);
        }

        AccountSession session = state.getSession(parameters.sessionKey());
        if(session == null)
        {
            return new SignatureVerification(SignatureStatus.NOT_FOUND, null);
        }

        if(!Cryptography.verify(parameters.sessionKey(), ContentSignature.input(parameters.peer(), parameters.sha256(), time, parameters.sessionKey()),
                parameters.signature()))
        {
            return new SignatureVerification(SignatureStatus.INVALID, session);
        }

        // A retired session vouches for what it dated before its revocation; a compromised one for nothing asked now
        if(!session.vouchesFor(time, now))
        {
            return new SignatureVerification(SignatureStatus.REVOKED, session);
        }

        if(time > now + Configuration.getLimitsConfiguration().get(ProtocolConstant.MAX_CLOCK_SKEW))
        {
            return new SignatureVerification(SignatureStatus.EXPIRED, session);
        }

        return new SignatureVerification(SignatureStatus.VERIFIED, session);
    }
}
