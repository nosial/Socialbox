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
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.management.ManagementAccountInfo;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 120, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_LIST_ACCOUNTS, permission = ManagementPermission.ACCOUNTS)
public final class ManagementListAccounts implements MethodInterface<ManagementMethods.ManagementListAccounts, Page<ManagementAccountInfo>>
{
    @Override
    public Page<ManagementAccountInfo> execute(RequestContext context, ManagementMethods.ManagementListAccounts parameters)
    {
        AccountStatus status = parameters.status() == null ? null : switch(parameters.status())
        {
            case ACTIVE -> AccountStatus.ACTIVE;
            case DISABLED -> AccountStatus.DISABLED;
            default -> throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Accounts are listed as active or disabled");
        };

        Page<AccountRow> rows = AccountManager.list(parameters.query(), status, parameters.page().number(),
                Configuration.getLimitsConfiguration().pageSize(parameters.page().limit()));
        return new Page<>(rows.items().stream().map(account -> Administrators.accountInfo(account, false)).toList(), rows.page(), rows.more());
    }
}
