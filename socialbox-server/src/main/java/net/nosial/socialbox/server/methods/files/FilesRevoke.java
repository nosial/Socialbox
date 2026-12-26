package net.nosial.socialbox.server.methods.files;

import net.nosial.socialbox.objects.methods.FilesMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 1500, seconds = 60)
@RpcMethod(value = StandardMethod.FILES_REVOKE, external = true)
public final class FilesRevoke implements MethodInterface<FilesMethods.FilesRevoke, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, FilesMethods.FilesRevoke parameters)
    {
        FileInfo file = FileManager.requireOwned(context.getSession(), parameters.fileUuid());
        FileManager.revoke(file, parameters.grantees());
        return true;
    }
}
