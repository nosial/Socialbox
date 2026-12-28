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

import net.nosial.socialbox.classes.cryptography.PasswordAuthenticator;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.SecondFactors;
import net.nosial.socialbox.server.classes.managers.PasswordManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.SETTINGS_UPDATE_PASSWORD)
public final class SettingsUpdatePassword implements MethodInterface<CoreMethods.SettingsUpdatePassword, Boolean>
{
    private static final String ERROR_NOT_SET = "No password is set";

    @Override
    public Boolean execute(RequestContext context, CoreMethods.SettingsUpdatePassword parameters)
    {
        TypedKey key = PasswordManager.requireKey(parameters.password());
        AccountRow peer = context.requireAccount();
        SecondFactors.requireAccountKey(context, StandardMethod.SETTINGS_UPDATE_PASSWORD, PasswordAuthenticator.value(key), parameters.authorization());
        if(!PasswordManager.hasPassword(peer.uuid()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_SET);
        }

        SecondFactors.requirePassword(context, peer.uuid(), StandardMethod.SETTINGS_UPDATE_PASSWORD, parameters.existingPassword());

        PasswordManager.setPassword(peer.uuid(), key);
        SecondFactors.changed(peer, "changed the password");
        return true;
    }
}
