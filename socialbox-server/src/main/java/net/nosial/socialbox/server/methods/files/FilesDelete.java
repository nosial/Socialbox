package net.nosial.socialbox.server.methods.files;

import net.nosial.socialbox.objects.methods.FilesMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.DataTransfers;
import net.nosial.socialbox.server.classes.FileStorage;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.FILES_DELETE, external = true)
public final class FilesDelete implements MethodInterface<FilesMethods.FilesDelete, List<UUID>>
{
    @Override
    public List<UUID> execute(RequestContext context, FilesMethods.FilesDelete parameters)
    {
        // FileManager.delete tells the owner's devices
        List<UUID> deleted = new ArrayList<>();
        for(UUID fileUuid : parameters.fileUuids())
        {
            FileInfo file = FileManager.get(fileUuid);
            if(file == null || !FileManager.isOwner(context.getSession(), file) || !FileManager.delete(file))
            {
                continue;
            }

            DataTransfers.revoke(FileStorage.TARGET, fileUuid.toString());
            deleted.add(fileUuid);
        }

        return deleted;
    }
}
