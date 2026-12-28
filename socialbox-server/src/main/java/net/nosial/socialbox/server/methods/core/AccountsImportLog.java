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

import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.List;

@RpcMethod(value = StandardMethod.ACCOUNTS_IMPORT_LOG, allowedFlags = {SessionFlag.LOG_IMPORT})
public final class AccountsImportLog implements MethodInterface<CoreMethods.AccountsImportLog, AccountLogHead>
{
    @Override
    public AccountLogHead execute(RequestContext context, CoreMethods.AccountsImportLog parameters)
    {
        SessionRow session = context.getSession();
        AccountRow peer = context.requireAccount();
        PeerAddress address = context.getAddress();
        if(!session.hasFlag(SessionFlag.LOG_IMPORT) || peer.status() != AccountStatus.PENDING || parameters.entries().isEmpty())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Only a session moving an account here takes its log in");
        }

        AccountState state = AccountLogManager.importLog(peer, parameters.entries(), parameters.boxes() == null ? List.of() : parameters.boxes(),
                parameters.link(), parameters.receipts() == null ? List.of() : parameters.receipts(), (before, after) ->
                {
                    if(after.getSeq() >= 0 && after.getAddress().equals(address) && (!after.getAccountKey().equals(peer.accountKey()) ||
                            after.getSessionStatus(session.getIdentityKey()) != SessionStatus.ACTIVE))
                    {
                        throw new SocialboxException(StandardError.FORBIDDEN, "The log moves another account here, or does not list this session");
                    }
                });

        if(state.getAddress().equals(address))
        {
            SessionManager.updateFlow(session, SessionFlag.LOG_IMPORT);
        }

        return state.getHead();
    }
}
