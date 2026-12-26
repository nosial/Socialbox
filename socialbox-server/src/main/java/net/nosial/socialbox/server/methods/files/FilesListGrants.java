package net.nosial.socialbox.server.methods.files;

import net.nosial.socialbox.objects.methods.FilesMethods;
import java.util.List;
import net.nosial.socialbox.objects.files.FileGrant;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.FILES_LIST_GRANTS, external = true)
public final class FilesListGrants implements MethodInterface<FilesMethods.FilesListGrants, List<FileGrant>>
{
    @Override
    public List<FileGrant> execute(RequestContext context, FilesMethods.FilesListGrants parameters)
    {
        return FileManager.getGrants(FileManager.requireOwned(context.getSession(), parameters.fileUuid()));
    }
}
