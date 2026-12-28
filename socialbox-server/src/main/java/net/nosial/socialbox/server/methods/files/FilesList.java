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
