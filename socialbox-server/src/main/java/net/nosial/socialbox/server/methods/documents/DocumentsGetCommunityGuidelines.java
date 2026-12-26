package net.nosial.socialbox.server.methods.documents;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.server.ServerDocument;
import net.nosial.socialbox.enums.DocumentType;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Documents;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.DOCUMENTS_GET_COMMUNITY_GUIDELINES, requireAuthentication = false)
public final class DocumentsGetCommunityGuidelines implements MethodInterface<CoreMethods.DocumentsGetCommunityGuidelines, ServerDocument>
{
    @Override
    public ServerDocument execute(RequestContext context, CoreMethods.DocumentsGetCommunityGuidelines parameters)
    {
        return Documents.getDocument(DocumentType.COMMUNITY_GUIDELINES);
    }
}
