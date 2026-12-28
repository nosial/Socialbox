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

import java.util.List;
import java.util.ArrayList;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.server.classes.Notifier;
import net.nosial.socialbox.server.classes.SecondFactors;
import net.nosial.socialbox.server.classes.managers.OtpManager;
import net.nosial.socialbox.server.classes.managers.PasswordManager;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_DELETE_FACTORS, permission = ManagementPermission.ACCOUNTS)
public final class ManagementDeleteFactors implements MethodInterface<ManagementMethods.ManagementDeleteFactors, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementDeleteFactors parameters)
    {
        return DatabaseConnection.inTransaction(() -> this.change(context, parameters));
    }

    /**
     * Deletes the named second factors and records it in the audit log.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return False if the account had none of them.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if no factor is named.
     */
    private boolean change(RequestContext context, ManagementMethods.ManagementDeleteFactors parameters)
    {
        if(!parameters.password() && !parameters.otp())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Name a second factor to delete");
        }

        AccountRow account = Administrators.requireTarget(context.getSession(), parameters.account());
        List<String> deleted = new ArrayList<>();
        if(parameters.password() && PasswordManager.hasPassword(account.uuid()))
        {
            PasswordManager.deletePassword(account.uuid());
            SecondFactors.forget("password", account.uuid());
            deleted.add("password");
        }

        if(parameters.otp() && OtpManager.hasOtp(account.uuid()))
        {
            OtpManager.deleteSecret(account.uuid());
            SecondFactors.forget("otp", account.uuid());
            deleted.add("otp");
        }

        if(deleted.isEmpty())
        {
            return false;
        }

        Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_DELETE_FACTORS.getName(), account.getAddress().toString(), String.join(",", deleted),
                parameters.reason());
        Notifier.warn(account.getAddress(), NotificationCategory.ACCOUNT_FACTORS, null);
        return true;
    }
}
