package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.SESSIONS_CLOSE, requireAuthentication = false)
public final class SessionsClose implements MethodInterface<CoreMethods.SessionsClose, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.SessionsClose parameters)
    {
        SessionManager.closeSession(context.getSession());
        return true;
    }
}
