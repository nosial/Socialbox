package net.nosial.socialbox.server.methods.documents;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.DOCUMENTS_ACCEPT_PRIVACY_POLICY, allowedFlags = {SessionFlag.VER_PRIVACY_POLICY})
public final class DocumentsAcceptPrivacyPolicy implements MethodInterface<CoreMethods.DocumentsAcceptPrivacyPolicy, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.DocumentsAcceptPrivacyPolicy parameters)
    {
        if(context.getSession().hasFlag(SessionFlag.VER_PRIVACY_POLICY))
        {
            SessionManager.updateFlow(context.getSession(), SessionFlag.VER_PRIVACY_POLICY);
        }

        return true;
    }
}
