package net.nosial.socialbox.server.methods.grants;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.contacts.RelationshipPage;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.GRANTS_LIST)
public final class GrantsList implements MethodInterface<CoreMethods.GrantsList, RelationshipPage>
{
    @Override
    public RelationshipPage execute(RequestContext context, CoreMethods.GrantsList parameters)
    {
        return RelationshipManager.list(context.requireAccount(), false, parameters.after() == null ? -1 : parameters.after(),
                Configuration.getLimitsConfiguration().pageSize(parameters.limit()));
    }
}
