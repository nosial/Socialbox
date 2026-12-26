package net.nosial.socialbox.server.methods.files;

import net.nosial.socialbox.objects.methods.FilesMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.files.TransferMode;
import net.nosial.socialbox.objects.files.FileDownload;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.DataTransfers;
import net.nosial.socialbox.server.classes.FileStorage;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.FILES_OPEN, requireAuthentication = false)
public final class FilesOpen implements MethodInterface<FilesMethods.FilesOpen, FileDownload>
{
    @Override
    public FileDownload execute(RequestContext context, FilesMethods.FilesOpen parameters)
    {
        FileManager.requireCaller(context.getSession());
        FileInfo file = FileManager.requireReadable(context.getSession(), parameters.fileUuid(), parameters.containerProof());
        return new FileDownload(file, DataTransfers.issue(FileStorage.getInstance(), file.fileUuid().toString(), context.getSession(), TransferMode.DOWNLOAD));
    }
}
