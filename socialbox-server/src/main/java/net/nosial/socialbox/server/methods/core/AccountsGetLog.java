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
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountLogPage;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.PeerResolver;
import net.nosial.socialbox.server.classes.Reach;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import java.util.List;
import java.util.UUID;

@RpcMethod(value = StandardMethod.ACCOUNTS_GET_LOG, requireAuthentication = false)
public final class AccountsGetLog implements MethodInterface<CoreMethods.AccountsGetLog, AccountLogPage>
{
    public static final int PAGE_SIZE = 500;
    private static final String ERROR_NO_RELAY = "Hosts can only read the account logs of this server's accounts";

    @Override
    public AccountLogPage execute(RequestContext context, CoreMethods.AccountsGetLog parameters)
    {
        if(context.isRemoteHost() && !ServerIdentity.isLocal(parameters.peer()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, ERROR_NO_RELAY);
        }

        long after = parameters.after() == null ? -1 : parameters.after();
        if(context.getSession().getAccountUuid() != null && parameters.peer().equals(context.getAddress()))
        {
            return page(context.getSession().getAccountUuid(), after);
        }

        if(ServerIdentity.isLocal(parameters.peer()))
        {
            Reach.Resolved resolved = Reach.require(context, parameters.peer(), Reach.Access.KEYS, parameters.pass(), parameters.known(), parameters.sessionKey());
            return page(resolved.account().uuid(), after);
        }

        return PeerResolver.getAccountLog(parameters.peer(), after, PAGE_SIZE, parameters.pass(), parameters.known(), parameters.sessionKey());
    }

    /**
     * Creates an {@link AccountLogPage} instance containing the log entries and receipts
     * for a given account, filtered by a timestamp.
     *
     * @param accountUuid The unique identifier of the account whose log is being fetched.
     * @param after A timestamp (in milliseconds) representing the point after which log entries should be included.
     * @return An {@link AccountLogPage} containing the filtered log entries and their corresponding receipts.
     */
    private static AccountLogPage page(UUID accountUuid, long after)
    {
        List<AccountLogEntry> entries = AccountLogManager.getEntries(accountUuid, after, PAGE_SIZE);
        return new AccountLogPage(entries, AccountLogManager.getReceipts(accountUuid, entries));
    }
}
