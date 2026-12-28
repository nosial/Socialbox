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
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.SecondFactors;
import net.nosial.socialbox.server.classes.managers.PasswordManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.SETTINGS_DELETE_PASSWORD, allowedFlags = {SessionFlag.VER_PASSWORD})
public final class SettingsDeletePassword implements MethodInterface<CoreMethods.SettingsDeletePassword, Boolean>
{
    private static final String ERROR_REQUIRED = "The server requires a password";
    private static final String ERROR_NOT_SET = "No password is set";

    @Override
    public Boolean execute(RequestContext context, CoreMethods.SettingsDeletePassword parameters)
    {
        AccountRow peer = context.requireAccount();
        if(context.getSession().hasFlag(SessionFlag.VER_PASSWORD))
        {
            SecondFactors.requireRecoveryKey(context, parameters.authorization());
            this.delete(peer);
            SessionManager.updateFlow(context.getSession(), SessionFlag.VER_PASSWORD);
            return true;
        }

        if(Configuration.getRegistrationConfiguration().passwordRequired())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_REQUIRED);
        }

        SecondFactors.requireAccountKey(context, StandardMethod.SETTINGS_DELETE_PASSWORD, null, parameters.authorization());
        if(!PasswordManager.hasPassword(peer.uuid()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_SET);
        }

        if(parameters.password() != null)
        {
            SecondFactors.requirePassword(context, peer.uuid(), StandardMethod.SETTINGS_DELETE_PASSWORD, parameters.password());
        }

        this.delete(peer);
        return true;
    }

    /**
     * Deletes the password, forgets the attempts made on it and tells the account.
     *
     * @param peer The account.
     */
    private void delete(AccountRow peer)
    {
        PasswordManager.deletePassword(peer.uuid());
        SecondFactors.forget("password", peer.uuid());
        SecondFactors.changed(peer, "removed the password");
    }
}
