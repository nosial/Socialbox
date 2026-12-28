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
import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.SecondFactors;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.OtpManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.SETTINGS_SET_OTP, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED})
public final class SettingsSetOtp implements MethodInterface<CoreMethods.SettingsSetOtp, String>
{
    private static final String ERROR_ALREADY_SET = "A one-time password is already set";

    @Override
    public String execute(RequestContext context, CoreMethods.SettingsSetOtp parameters)
    {
        AccountRow peer = context.requireAccount();
        SecondFactors.requireAccountKey(context, StandardMethod.SETTINGS_SET_OTP, null, parameters.authorization());
        if(OtpManager.hasOtp(peer.uuid()))
        {
            throw new SocialboxException(StandardError.CONFLICT, ERROR_ALREADY_SET);
        }

        if(!context.getSession().hasFlag(SessionFlag.REGISTRATION_REQUIRED))
        {
            SecondFactors.requirePasswordIfSet(context, peer.uuid(), StandardMethod.SETTINGS_SET_OTP, parameters.password());
        }

        byte[] secret = Totp.generateSecret();
        if(!OtpManager.setSecret(peer.uuid(), secret))
        {
            throw new SocialboxException(StandardError.CONFLICT, ERROR_ALREADY_SET);
        }

        SecondFactors.changed(peer, "set up one-time passwords");
        if(context.getSession().hasFlag(SessionFlag.SET_OTP))
        {
            SessionManager.updateFlow(context.getSession(), SessionFlag.SET_OTP);
        }

        return Totp.buildUri(ServerIdentity.getDomain(), peer.getAddress().toString(), secret);
    }
}
