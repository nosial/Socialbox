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

import net.nosial.socialbox.objects.methods.FilesMethods;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.objects.files.FileChange;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.DataTransfers;
import net.nosial.socialbox.server.classes.EventJournal;
import net.nosial.socialbox.server.classes.FileStorage;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.FILES_COMPLETE, requireAuthentication = false)
public final class FilesComplete implements MethodInterface<FilesMethods.FilesComplete, FileInfo>
{
    @Override
    public FileInfo execute(RequestContext context, FilesMethods.FilesComplete parameters)
    {
        FileManager.requireCaller(context.getSession());
        FileInfo file = FileManager.requireOwned(context.getSession(), parameters.fileUuid());
        boolean wasUploading = file.status() == FileStatus.UPLOADING;
        FileInfo completed = FileManager.complete(file);
        if(wasUploading)
        {
            // Upload tickets have nothing left to do
            DataTransfers.revoke(FileStorage.TARGET, file.fileUuid().toString());
            if(context.getSession().getAccountUuid() != null)
            {
                EventJournal.publish(context.getSession().getAccountUuid(), EventType.FILES_CHANGED,
                        List.of(new FileChange(file.fileUuid(), FileStatus.COMPLETE)));
            }
        }

        return completed;
    }
}
