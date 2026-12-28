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

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.AccountErasure;
import net.nosial.socialbox.server.classes.SecondFactors;
import net.nosial.socialbox.server.classes.managers.OtpManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 5, seconds = 60)
@RpcMethod(StandardMethod.SETTINGS_ERASE_ACCOUNT)
public final class SettingsEraseAccount implements MethodInterface<CoreMethods.SettingsEraseAccount, Long>
{
    private static final String ERROR_REGISTERING = "A registering session cannot erase an account";
    private static final String ERROR_BOT = "Bots are deleted by their owner";
    private static final String ERROR_YOUNG = "This session is too new to erase the account";

    @Override
    public Long execute(RequestContext context, CoreMethods.SettingsEraseAccount parameters)
    {
        if(context.getSession().hasFlag(SessionFlag.REGISTRATION_REQUIRED))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_REGISTERING);
        }

        AccountRow peer = context.requireAccount();
        if(peer.getAddress().isBot())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_BOT);
        }

        long age = System.currentTimeMillis() - context.getSession().getCreated();
        if(age < ProtocolConstant.ERASE_SESSION_AGE.getValue())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_YOUNG);
        }

        SecondFactors.requireAccountKey(context, StandardMethod.SETTINGS_ERASE_ACCOUNT, null, parameters.authorization());
        SecondFactors.requirePasswordIfSet(context, peer.uuid(), StandardMethod.SETTINGS_ERASE_ACCOUNT, parameters.password());
        if(OtpManager.hasOtp(peer.uuid()))
        {
            SecondFactors.requireOtp(context, peer.uuid(), parameters.code());
        }

        return AccountErasure.schedule(peer, context.getSession().getUuid());
    }
}
