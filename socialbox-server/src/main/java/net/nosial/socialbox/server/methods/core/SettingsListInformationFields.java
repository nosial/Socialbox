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
import java.util.List;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.InformationFieldManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SETTINGS_LIST_INFORMATION_FIELDS, allowedFlags = {SessionFlag.REGISTRATION_REQUIRED})
public final class SettingsListInformationFields implements MethodInterface<CoreMethods.SettingsListInformationFields, List<InformationField>>
{
    @Override
    public List<InformationField> execute(RequestContext context, CoreMethods.SettingsListInformationFields parameters)
    {
        return InformationFieldManager.getFields(context.requireAccount().uuid());
    }
}
