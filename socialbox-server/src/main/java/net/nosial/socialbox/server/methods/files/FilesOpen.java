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
