package net.nosial.socialbox.server.methods.files;

import net.nosial.socialbox.objects.methods.FilesMethods;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.enums.files.TransferMode;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.objects.files.FileUpload;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.DataTransfers;
import net.nosial.socialbox.server.classes.FileStorage;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 1500, seconds = 60)
@RpcMethod(value = StandardMethod.FILES_GET_UPLOAD, requireAuthentication = false)
public final class FilesGetUpload implements MethodInterface<FilesMethods.FilesGetUpload, FileUpload>
{
    public static final int MISSING_PAGE = 10_000;

    @Override
    public FileUpload execute(RequestContext context, FilesMethods.FilesGetUpload parameters)
    {
        FileManager.requireCaller(context.getSession());
        FileInfo file = FileManager.requireOwned(context.getSession(), parameters.fileUuid());
        if(file.status() != FileStatus.UPLOADING)
        {
            throw new SocialboxException(StandardError.FILE_IMMUTABLE, "The file is complete");
        }

        return new FileUpload(file, DataTransfers.issue(FileStorage.getInstance(), file.fileUuid().toString(), context.getSession(), TransferMode.UPLOAD),
                FileManager.getMissingChunks(file, MISSING_PAGE), file.chunkCount() - FileManager.countChunks(file.fileUuid()));
    }
}
