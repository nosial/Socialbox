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
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ServerBlocks;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_UNBLOCK, permission = ManagementPermission.BLOCKS)
public final class ManagementUnblock implements MethodInterface<ManagementMethods.ManagementUnblock, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementUnblock parameters)
    {
        return DatabaseConnection.inTransaction(() -> this.change(context, parameters));
    }

    /**
     * Lifts the block and records it in the audit log.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return False if the subject was not blocked.
     */
    private boolean change(RequestContext context, ManagementMethods.ManagementUnblock parameters)
    {
        if(!ServerBlocks.unblock(parameters.subject()))
        {
            return false;
        }

        Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_UNBLOCK.getName(), parameters.subject().toString(), null);
        return true;
    }
}
