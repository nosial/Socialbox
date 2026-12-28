package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ServerBlocks;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_UNBLOCK, permission = ManagementPermission.BLOCKS)
public final class ManagementUnblock implements MethodInterface<ManagementMethods.ManagementUnblock, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementUnblock parameters)
    {
        return DatabaseConnection.inTransaction(() -> this.change(context, parameters));
    }

    /**
     * Lifts the block and records it in the audit log.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return False if the subject was not blocked.
     */
    private boolean change(RequestContext context, ManagementMethods.ManagementUnblock parameters)
    {
        if(!ServerBlocks.unblock(parameters.subject()))
        {
            return false;
        }

        Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_UNBLOCK.getName(), parameters.subject().toString(), null);
        return true;
    }
}
