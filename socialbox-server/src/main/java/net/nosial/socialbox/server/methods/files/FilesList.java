package net.nosial.socialbox.server.methods.files;

import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.objects.methods.FilesMethods;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.FILES_LIST)
public final class FilesList implements MethodInterface<FilesMethods.FilesList, Page<FileInfo>>
{
    @Override
    public Page<FileInfo> execute(RequestContext context, FilesMethods.FilesList parameters)
    {
        return FileManager.list(context.requireAccount().uuid(), parameters.container(), parameters.page().number(), Configuration.getLimitsConfiguration().pageSize(parameters.page().limit()));
    }
}
