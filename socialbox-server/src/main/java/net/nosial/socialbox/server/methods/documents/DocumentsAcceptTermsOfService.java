package net.nosial.socialbox.server.methods.documents;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.DOCUMENTS_ACCEPT_TERMS_OF_SERVICE, allowedFlags = {SessionFlag.VER_TERMS_OF_SERVICE})
public final class DocumentsAcceptTermsOfService implements MethodInterface<CoreMethods.DocumentsAcceptTermsOfService, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.DocumentsAcceptTermsOfService parameters)
    {
        if(context.getSession().hasFlag(SessionFlag.VER_TERMS_OF_SERVICE))
        {
            SessionManager.updateFlow(context.getSession(), SessionFlag.VER_TERMS_OF_SERVICE);
        }

        return true;
    }
}
