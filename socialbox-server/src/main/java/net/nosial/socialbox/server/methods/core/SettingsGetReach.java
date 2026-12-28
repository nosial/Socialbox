package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.contacts.ReachSettings;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 60, seconds = 60)
@RpcMethod(StandardMethod.SETTINGS_GET_REACH)
public final class SettingsGetReach implements MethodInterface<CoreMethods.SettingsGetReach, ReachSettings>
{
    @Override
    public ReachSettings execute(RequestContext context, CoreMethods.SettingsGetReach parameters)
    {
        AccountRow account = context.requireAccount();
        if(account.reachKey() == null)
        {
            AccountManager.updateReach(account.uuid(), Cryptography.randomBytes(ReachPass.LENGTH), null);
            account = AccountManager.getAccount(account.uuid());
        }

        return new ReachSettings(account.reachKey(), account.discoverable());
    }
}
