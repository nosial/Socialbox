package net.nosial.socialbox.server.methods.boards;

import net.nosial.socialbox.objects.methods.BoardsMethods;
import net.nosial.socialbox.objects.boards.BoardInfo;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 25, seconds = 60)
@RpcMethod(value = StandardMethod.BOARDS_CREATE, external = true)
public final class BoardsCreate implements MethodInterface<BoardsMethods.BoardsCreate, BoardInfo>
{
    @Override
    public BoardInfo execute(RequestContext context, BoardsMethods.BoardsCreate parameters)
    {
        return BoardManager.create(context.getSession(), parameters.entry());
    }
}
