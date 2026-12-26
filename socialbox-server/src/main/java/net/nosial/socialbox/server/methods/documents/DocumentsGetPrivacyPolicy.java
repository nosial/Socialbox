package net.nosial.socialbox.server.methods.documents;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.server.ServerDocument;
import net.nosial.socialbox.enums.DocumentType;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Documents;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.DOCUMENTS_GET_PRIVACY_POLICY, requireAuthentication = false)
public final class DocumentsGetPrivacyPolicy implements MethodInterface<CoreMethods.DocumentsGetPrivacyPolicy, ServerDocument>
{
    @Override
    public ServerDocument execute(RequestContext context, CoreMethods.DocumentsGetPrivacyPolicy parameters)
    {
        return Documents.getDocument(DocumentType.PRIVACY_POLICY);
    }
}
