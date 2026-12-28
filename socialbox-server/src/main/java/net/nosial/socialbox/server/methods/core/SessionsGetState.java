package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.SessionInfo;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SESSIONS_GET_STATE, requireAuthentication = false)
public final class SessionsGetState implements MethodInterface<CoreMethods.SessionsGetState, SessionInfo>
{
    @Override
    public SessionInfo execute(RequestContext context, CoreMethods.SessionsGetState parameters)
    {
        return SessionManager.toInformation(context.getSession());
    }
}
