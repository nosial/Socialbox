package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ServerBlocks;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 30, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_BLOCK, permission = ManagementPermission.BLOCKS)
public final class ManagementBlock implements MethodInterface<ManagementMethods.ManagementBlock, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementBlock parameters)
    {
        return DatabaseConnection.inTransaction(() -> this.change(context, parameters));
    }

    /**
     * Blocks the subject and records it in the audit log.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return False if nothing changed.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS for a subject of this server.
     */
    private boolean change(RequestContext context, ManagementMethods.ManagementBlock parameters)
    {
        if(ServerIdentity.isLocal(parameters.subject()))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Accounts of this server are disabled, not blocked");
        }

        if(!ServerBlocks.block(parameters.subject(), parameters.note(), context.getAddress()))
        {
            return false;
        }

        Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_BLOCK.getName(), parameters.subject().toString(), parameters.note());
        return true;
    }
}
