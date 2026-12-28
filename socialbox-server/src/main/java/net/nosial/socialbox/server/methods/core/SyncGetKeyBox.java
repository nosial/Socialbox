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

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.SessionKeyManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;
import net.nosial.socialbox.server.objects.AccountRow;

@RpcMethod(value = StandardMethod.SYNC_GET_KEY_BOX)
public final class SyncGetKeyBox implements MethodInterface<CoreMethods.SyncGetKeyBox, KeyBox>
{
    @Override
    public KeyBox execute(RequestContext context, CoreMethods.SyncGetKeyBox parameters)
    {
        AccountRow peer = context.requireAccount();
        boolean account = parameters.account() != null && parameters.account();
        return SessionKeyManager.getBox(peer.uuid(), account ? AccountLogManager.getState(peer).getAccountKexKey() :
                context.getSession().getIdentityKey());
    }
}
