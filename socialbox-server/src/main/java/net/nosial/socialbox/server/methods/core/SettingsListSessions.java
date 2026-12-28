package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import java.util.List;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SETTINGS_LIST_SESSIONS)
public final class SettingsListSessions implements MethodInterface<CoreMethods.SettingsListSessions, List<AccountSession>>
{
    @Override
    public List<AccountSession> execute(RequestContext context, CoreMethods.SettingsListSessions parameters)
    {
        return AccountLogManager.getState(context.requireAccount()).getSessions();
    }
}
