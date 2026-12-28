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
