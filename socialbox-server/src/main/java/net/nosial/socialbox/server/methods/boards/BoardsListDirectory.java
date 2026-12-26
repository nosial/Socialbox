package net.nosial.socialbox.server.methods.boards;

import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.objects.methods.BoardsMethods;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.boards.BoardInfo;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.NETWORK, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.BOARDS_LIST_DIRECTORY, requireAuthentication = false)
public final class BoardsListDirectory implements MethodInterface<BoardsMethods.BoardsListDirectory, Page<BoardInfo>>
{
    @Override
    public Page<BoardInfo> execute(RequestContext context, BoardsMethods.BoardsListDirectory parameters)
    {
        return BoardManager.directory(parameters.query(), parameters.page().number(), Configuration.getLimitsConfiguration().pageSize(parameters.page().limit()));
    }
}
