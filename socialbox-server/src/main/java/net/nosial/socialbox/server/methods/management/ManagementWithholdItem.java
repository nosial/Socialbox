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

package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_WITHHOLD_ITEM, permission = ManagementPermission.CONTENT, requires = {FunctionSet.BOARDS, FunctionSet.CHATS})
public final class ManagementWithholdItem implements MethodInterface<ManagementMethods.ManagementWithholdItem, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementWithholdItem parameters)
    {
        return DatabaseConnection.inTransaction(() -> this.change(context, parameters));
    }

    /**
     * Withholds the item and records it in the audit log.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return True once withheld.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS for an item of a private space.
     */
    private boolean change(RequestContext context, ManagementMethods.ManagementWithholdItem parameters)
    {
        SpaceAddressInterface space = Spaces.requireHosted(parameters.space());
        if(space.isPrivate())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Items of a private space cannot be withheld one by one");
        }

        if(space instanceof BoardAddress board)
        {
            BoardManager.withholdItem(board, parameters.itemUuid());
        }
        else
        {
            ChatManager.withholdItem((ChatAddress) space, parameters.itemUuid());
        }

        Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_WITHHOLD_ITEM.getName(), space + "#" + parameters.itemUuid(), null, parameters.reason());
        return true;
    }
}
