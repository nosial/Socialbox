package net.nosial.socialbox.server.methods.accounts;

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
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 75, seconds = 60)
@RpcMethod(value = StandardMethod.ACCOUNTS_APPEND_LOG, allowedFlags = {SessionFlag.LOG_SESSION})
public final class AccountsAppendLog implements MethodInterface<CoreMethods.AccountsAppendLog, AccountLogHead>
{
    private static final String ERROR_SECOND_FACTORS = "Complete the other challenges before adding this session";
    private static final String ERROR_ONLY_SELF = "A session that is not in the account log may only add itself";
    private static final String ERROR_LIMIT = "The account reached its maximum number of sessions";

    @Override
    public AccountLogHead execute(RequestContext context, CoreMethods.AccountsAppendLog parameters)
    {
        SessionRow session = context.getSession();
        AccountRow peer = context.requireAccount();
        List<AccountLogEntry> entries = parameters.entries();
        if(!session.isAuthenticated())
        {
            if(session.getFlags().stream().anyMatch(flag -> flag.isChallenge() && flag != SessionFlag.LOG_SESSION))
            {
                throw new SocialboxException(StandardError.AUTHENTICATION_REQUIRED, ERROR_SECOND_FACTORS);
            }

            boolean firstGeneration = entries.size() == 2 && entries.get(1).type() == AccountLogEntryType.GENERATION &&
                    AccountLogManager.getState(peer).getGenerations().isEmpty();
            boolean addsSelf = !entries.isEmpty() && entries.getFirst().type() == AccountLogEntryType.SESSION_ADD &&
                    entries.getFirst().key().equals(session.getIdentityKey());
            if(!isOverride(peer, entries) && ((entries.size() != 1 && !firstGeneration) || !addsSelf))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, ERROR_ONLY_SELF);
            }
        }

        List<KeyBox> boxes = parameters.boxes() == null ? List.of() : parameters.boxes();
        if(isOverride(peer, entries))
        {
            AccountState state = AccountLogManager.override(peer, entries, boxes, parameters.link());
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

        int maxSessions = Configuration.getAuthenticationConfiguration().maxSessions();
        AccountState state = AccountLogManager.append(peer, entries, boxes, parameters.link(), (before, after) ->
        {
            if(after.countActiveSessions() > Math.max(maxSessions, before.countActiveSessions()))
            {
                throw new SocialboxException(StandardError.SESSION_LIMIT_REACHED, ERROR_LIMIT);
            }
        });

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
