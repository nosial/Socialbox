package net.nosial.socialbox.server.methods.boards;

import net.nosial.socialbox.objects.methods.BoardsMethods;
import net.nosial.socialbox.objects.boards.BoardVote;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.BOARDS_GET_MY_VOTES, external = true)
public final class BoardsGetMyVotes implements MethodInterface<BoardsMethods.BoardsGetMyVotes, List<BoardVote>>
{
    @Override
    public List<BoardVote> execute(RequestContext context, BoardsMethods.BoardsGetMyVotes parameters)
    {
        BoardManager.requireReader(parameters.board(), context.getSession().getAddress());
        return BoardManager.getVotes(parameters.board(), context.getSession().getAddress(), parameters.itemUuids());
    }
}
