package net.nosial.socialbox.server.methods.boards;

import net.nosial.socialbox.objects.methods.BoardsMethods;
import net.nosial.socialbox.objects.boards.BoardInfo;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.BOARDS_RESOLVE, requireAuthentication = false)
public final class BoardsResolve implements MethodInterface<BoardsMethods.BoardsResolve, BoardInfo>
{
    @Override
    public BoardInfo execute(RequestContext context, BoardsMethods.BoardsResolve parameters)
    {
        // Banned accounts read nothing of the board
        return BoardManager.info(parameters.board(), BoardManager.requireReader(parameters.board(), context.getSession().getAddress()));
    }
}
