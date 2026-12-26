package net.nosial.socialbox.server.methods.boards;

import net.nosial.socialbox.objects.methods.BoardsMethods;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 300, seconds = 60)
@RpcMethod(value = StandardMethod.BOARDS_SEND, external = true)
public final class BoardsSend implements MethodInterface<BoardsMethods.BoardsSend, BoardItemView>
{
    @Override
    public BoardItemView execute(RequestContext context, BoardsMethods.BoardsSend parameters)
    {
        return BoardManager.submit(context.getSession(), parameters.board(), parameters.item(), parameters.content());
    }
}
