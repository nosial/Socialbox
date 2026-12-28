/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.server.methods.files;

import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.classes.cryptography.FileCryptography;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.enums.files.TransferMode;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.files.FileChange;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.objects.files.FileUpload;
import net.nosial.socialbox.objects.methods.FilesMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.DataTransfers;
import net.nosial.socialbox.server.classes.EventJournal;
import net.nosial.socialbox.server.classes.FileStorage;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.FILES_REHOST)
public final class FilesRehost implements MethodInterface<FilesMethods.FilesRehost, FileUpload>
{
    @Override
    public FileUpload execute(RequestContext context, FilesMethods.FilesRehost parameters)
    {
        if(!AccountLogManager.getState(context.requireAccount()).hasMoved())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Only an account that moved here hosts its files again");
        }

        int chunkSize = parameters.chunkSize();
        if(!FileCryptography.isAllowedChunkSize(chunkSize))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "chunk_size must be one of files_chunk_sizes");
        }

        FileInfo file = FileManager.create(context.getSession(), chunkSize, parameters.chunkCount(), parameters.finalSize(),
                null, null, parameters.fileUuid());
        EventJournal.publish(context.getSession().getAccountUuid(), EventType.FILES_CHANGED, List.of(new FileChange(file.fileUuid(), FileStatus.UPLOADING)));
        List<Long> missing = FileManager.getMissingChunks(file, FilesGetUpload.MISSING_PAGE);
        return new FileUpload(file, DataTransfers.issue(FileStorage.getInstance(), file.fileUuid().toString(), context.getSession(), TransferMode.UPLOAD),
                missing, file.chunkCount());
    }
}
