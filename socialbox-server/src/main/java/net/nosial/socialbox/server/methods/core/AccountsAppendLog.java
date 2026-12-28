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
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.RateLimiter;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 75, seconds = 60)
@RpcMethod(value = StandardMethod.ACCOUNTS_APPEND_LOG, requireAuthentication = false, allowedFlags = {SessionFlag.LOG_SESSION})
public final class AccountsAppendLog implements MethodInterface<CoreMethods.AccountsAppendLog, AccountLogHead>
{
    private static final String ERROR_SECOND_FACTORS = "Complete the other challenges before adding this session";
    private static final String ERROR_ONLY_SELF = "A session that is not in the account log may only add itself";

    @Override
    public AccountLogHead execute(RequestContext context, CoreMethods.AccountsAppendLog parameters)
    {
        SessionRow session = context.getSession();
        List<AccountLogEntry> entries = parameters.entries();
        List<KeyBox> boxes = parameters.boxes() == null ? List.of() : parameters.boxes();
        List<TransparencyProof> receipts = parameters.receipts() == null ? List.of() : parameters.receipts();
        if(parameters.peer() != null)
        {
            if(!context.isHost())
            {
                RateLimiter.acquireNetwork("accountsAppendLog/peer", context.getRemoteAddress(), 60, 60);
            }

            return AccountLogManager.prove(parameters.peer(), entries, boxes, parameters.link(), receipts);
        }

        AccountRow peer = context.requireAccount();
        if(!session.isAuthenticated())
        {
            if(!session.hasFlag(SessionFlag.LOG_SESSION) || session.getFlags().stream().anyMatch(flag -> flag.isChallenge() && flag != SessionFlag.LOG_SESSION))
            {
                throw new SocialboxException(StandardError.AUTHENTICATION_REQUIRED, ERROR_SECOND_FACTORS);
            }

            AccountState current = AccountLogManager.getState(peer);
            // A registration sets the recovery key first, in the same step
            boolean registers = current.getSeq() == 0 && !entries.isEmpty() && entries.getFirst().type() == AccountLogEntryType.RECOVERY_KEY_SET;
            List<AccountLogEntry> own = registers ? entries.subList(1, entries.size()) : entries;
            boolean firstGeneration = own.size() == 2 && own.get(1).type() == AccountLogEntryType.GENERATION && current.getGenerations().isEmpty();
            boolean addsSelf = !own.isEmpty() && own.getFirst().type() == AccountLogEntryType.SESSION_ADD && own.getFirst().key().equals(session.getIdentityKey());
            if(!isOverride(peer, entries) && ((own.size() != 1 && !firstGeneration) || !addsSelf))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, ERROR_ONLY_SELF);
            }
        }

        if(isOverride(peer, entries))
        {
            AccountState state = AccountLogManager.override(peer, entries, boxes, parameters.link(), receipts);
            if(state.getSessionStatus(session.getIdentityKey()) != SessionStatus.ACTIVE)
            {
                SessionManager.closeSessionsOfIdentity(session.getIdentityKey());
            }
            else if(session.hasFlag(SessionFlag.LOG_SESSION))
            {
                SessionManager.updateFlow(session, SessionFlag.LOG_SESSION);
            }

            return state.getHead();
        }

        AccountState state = AccountLogManager.append(peer, entries, boxes, parameters.link(), AccountLogManager::checkSessionLimit);

        if(session.hasFlag(SessionFlag.LOG_SESSION) && state.getSessionStatus(session.getIdentityKey()) == SessionStatus.ACTIVE)
        {
            SessionManager.updateFlow(session, SessionFlag.LOG_SESSION);
        }

        return state.getHead();
    }

    /**
     * Determines whether the supplied log entries would override existing account log state for the peer.
     *
     * @param peer The account whose current log state is checked.
     * @param entries The log entries to evaluate.
     * @return True if the entry list is not empty and its first sequence number is less than or equal to the peer's current state sequence number.
     */
    private static boolean isOverride(AccountRow peer, List<AccountLogEntry> entries)
    {
        return !entries.isEmpty() && entries.getFirst().seq() <= AccountLogManager.getState(peer).getSeq();
    }
}
