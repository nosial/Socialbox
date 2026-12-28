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
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InformationFieldManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RpcMethod(value = StandardMethod.SETTINGS_ADD_INFORMATION_FIELD, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED})
public final class SettingsAddInformationField implements MethodInterface<CoreMethods.SettingsAddInformationField, Boolean>
{
    private static final String ERROR_INVALID_VALUE = "Invalid value for %s";

    @Override
    public Boolean execute(RequestContext context, CoreMethods.SettingsAddInformationField parameters)
    {
        if(!parameters.field().validate(parameters.value()))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, String.format(ERROR_INVALID_VALUE, parameters.field()));
        }

        AccountRow peer = context.requireAccount();
        if(InformationFieldManager.fieldExists(peer.uuid(), parameters.field()))
        {
            return false;
        }

        PrivacyState privacy = parameters.privacy() == null ? parameters.field().getDefaultPrivacy() : parameters.privacy();
        if(!InformationFieldManager.addField(peer.uuid(), parameters.field(), parameters.value(), privacy))
        {
            return false;
        }

        SessionFlag flag = parameters.field().getRegistrationFlag();
        if(flag != null && context.getSession().hasFlag(flag))
        {
            SessionManager.updateFlow(context.getSession(), flag);
        }

        return true;
    }
}
