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

package net.nosial.socialbox.server.methods.management;

import java.util.List;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.server.classes.Federation;
import net.nosial.socialbox.server.classes.ServerStatus;
import net.nosial.socialbox.objects.management.ManagementHostKeys;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_GET_HOST_KEYS, permission = ManagementPermission.SERVER)
public final class ManagementGetHostKeys implements MethodInterface<ManagementMethods.ManagementGetHostKeys, ManagementHostKeys>
{
    @Override
    public ManagementHostKeys execute(RequestContext context, ManagementMethods.ManagementGetHostKeys parameters)
    {
        String domain = ServerStatus.requireOther(parameters.domain());
        ServerResolver resolver = Federation.getResolver();
        List<HostKeyFingerprint> known = resolver.getHostKeyStore().getPinnedKeys(domain);
        return new ManagementHostKeys(domain, known, Federation.resolveDomain(domain).getActiveKeys(System.currentTimeMillis()));
    }
}
