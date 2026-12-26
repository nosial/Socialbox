package net.nosial.socialbox.server.methods.documents;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.DOCUMENTS_ACCEPT_COMMUNITY_GUIDELINES, allowedFlags = {SessionFlag.VER_COMMUNITY_GUIDELINES})
public final class DocumentsAcceptCommunityGuidelines implements MethodInterface<CoreMethods.DocumentsAcceptCommunityGuidelines, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, CoreMethods.DocumentsAcceptCommunityGuidelines parameters)
    {
        if(context.getSession().hasFlag(SessionFlag.VER_COMMUNITY_GUIDELINES))
        {
            SessionManager.updateFlow(context.getSession(), SessionFlag.VER_COMMUNITY_GUIDELINES);
        }

        return true;
    }
}
