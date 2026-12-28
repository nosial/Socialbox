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

package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.sync.SyncChange;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.SyncManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

import java.util.List;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 1500, seconds = 60)
@RpcMethod(value = StandardMethod.SYNC_PUT)
public final class SyncPut implements MethodInterface<CoreMethods.SyncPut, List<SyncChange>>
{
    @Override
    public List<SyncChange> execute(RequestContext context, CoreMethods.SyncPut parameters)
    {
        if(parameters.writes().isEmpty() || parameters.writes().size() > ProtocolConstant.SYNC_MAX_BATCH.getInt())
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "A syncPut holds between 1 and sync_max_batch writes");
        }

        AccountRow peer = context.requireAccount();
        AccountState state = AccountLogManager.getState(peer);
        int generation = state.getCurrentGeneration() == null ? 0 : state.getCurrentGeneration().number();
        List<SyncChange> changes = SyncManager.put(peer.uuid(), parameters.writes(), generation);
        UpdateHub.changed(peer.uuid(), UpdateStreams.SYNC);
        return changes;
    }
}
