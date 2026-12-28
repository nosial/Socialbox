package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.server.classes.rpc.MethodDefinition;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.ServerMethod;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RpcMethod(value = StandardMethod.SESSIONS_LIST_METHODS, requireAuthentication = false)
public final class SessionsListMethods implements MethodInterface<CoreMethods.SessionsListMethods, Map<String, List<String>>>
{
    @Override
    public Map<String, List<String>> execute(RequestContext context, CoreMethods.SessionsListMethods parameters)
    {
        Map<String, List<String>> methods = new LinkedHashMap<>();
        for(MethodDefinition method : ServerMethod.definitions())
        {
            if(method.isEnabled() && method.allowsSession(context.getSession()) && method.allowsTransport(context.getTransport()) &&
                    method.allowsState(context.getSession()) && allowedForBot(context, method))
            {
                methods.computeIfAbsent(method.getFunctionSet().getName(), set -> new ArrayList<>()).add(method.getName());
            }
        }

        return methods;
    }

    /**
     * Returns whether a bot's features allow a method; true for accounts that are not bots.
     *
     * @param context The request context.
     * @param method The method.
     * @return True if it may be called.
     */
    private static boolean allowedForBot(RequestContext context, MethodDefinition method)
    {
        try
        {
            BotPolicy.requireFeature(context, method.getStandardMethod());
            return true;
        }
        catch(SocialboxException e)
        {
            return false;
        }
    }
}
