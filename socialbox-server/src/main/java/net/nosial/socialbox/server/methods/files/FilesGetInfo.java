package net.nosial.socialbox.server.methods.files;

import net.nosial.socialbox.objects.methods.FilesMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.ContainerRefs;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.FILES_GET_INFO, requireAuthentication = false)
public final class FilesGetInfo implements MethodInterface<FilesMethods.FilesGetInfo, FileInfo>
{
    @Override
    public FileInfo execute(RequestContext context, FilesMethods.FilesGetInfo parameters)
    {
        FileManager.requireCaller(context.getSession());
        FileInfo file = FileManager.requireReadable(context.getSession(), parameters.fileUuid(), null);
        return file.container() == null ? file : file.withItems(ContainerRefs.items(file.container(), file.fileUuid()));
    }
}
