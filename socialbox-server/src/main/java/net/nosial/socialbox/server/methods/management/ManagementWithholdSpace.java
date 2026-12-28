package net.nosial.socialbox.server.methods.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.methods.ManagementMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(value = StandardMethod.MANAGEMENT_WITHHOLD_SPACE, permission = ManagementPermission.CONTENT, requires = {FunctionSet.BOARDS, FunctionSet.CHATS})
public final class ManagementWithholdSpace implements MethodInterface<ManagementMethods.ManagementWithholdSpace, Boolean>
{
    @Override
    public Boolean execute(RequestContext context, ManagementMethods.ManagementWithholdSpace parameters)
    {
        return DatabaseConnection.inTransaction(() -> this.change(context, parameters));
    }

    /**
     * Withholds the space and records it in the audit log.
     *
     * @param context The request context.
     * @param parameters The parameters.
     * @return True once withheld.
     */
    private boolean change(RequestContext context, ManagementMethods.ManagementWithholdSpace parameters)
    {
        SpaceAddressInterface space = Spaces.requireHosted(parameters.space());
        if(space.isPrivate())
        {
            PrivateSpaceManager.withhold(space);
        }
        else if(space instanceof BoardAddress board)
        {
            BoardManager.withhold(board);
        }
        else
        {
            ChatManager.withhold((ChatAddress) space);
        }

        Administrators.audit(context.getSession(), StandardMethod.MANAGEMENT_WITHHOLD_SPACE.getName(), space.toString(), null, parameters.reason());
        return true;
    }
}
