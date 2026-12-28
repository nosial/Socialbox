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
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.ContainerRefs;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.LinkedHashSet;
import java.util.Set;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 1500, seconds = 60)
@RpcMethod(value = StandardMethod.FILES_GRANT, external = true)
public final class FilesGrant implements MethodInterface<FilesMethods.FilesGrant, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, FilesMethods.FilesGrant parameters)
    {
        FileInfo file = FileManager.requireOwned(context.getSession(), parameters.fileUuid());
        if(file.container() != null && ContainerRefs.isCounted(file.container()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Files of a board or group chat are read through it");
        }

        Set<PeerAddress> grantees = new LinkedHashSet<>();
        for(PeerAddress grantee : parameters.grantees())
        {
            if(grantee.isHost())
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Files are granted to accounts, not hosts");
            }

            if(!grantee.equals(file.owner()))
            {
                grantees.add(grantee);
            }
        }

        long expires = parameters.expires() == null ? 0 : parameters.expires();
        if(expires != 0 && expires <= System.currentTimeMillis())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A grant must expire in the future");
        }

        FileManager.grant(file, grantees, expires);
        return true;
    }
}
