package net.nosial.socialbox.server.methods.boards;

import net.nosial.socialbox.objects.methods.BoardsMethods;
import java.util.List;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.BOARDS_LIST_COMMENTS, requireAuthentication = false)
public final class BoardsListComments implements MethodInterface<BoardsMethods.BoardsListComments, List<BoardItemView>>
{
    @Override
    public List<BoardItemView> execute(RequestContext context, BoardsMethods.BoardsListComments parameters)
    {
        return BoardManager.comments(parameters.board(), parameters.postUuid(), context.getSession().getAddress(), parameters.after() == null ? 0 :
                parameters.after(), parameters.afterUuid(), Configuration.getLimitsConfiguration().pageSize(parameters.limit()));
    }
}
