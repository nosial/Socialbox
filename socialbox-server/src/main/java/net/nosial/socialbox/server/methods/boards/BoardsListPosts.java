package net.nosial.socialbox.server.methods.boards;

import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.objects.methods.BoardsMethods;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.enums.boards.BoardSort;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.BOARDS_LIST_POSTS, requireAuthentication = false)
public final class BoardsListPosts implements MethodInterface<BoardsMethods.BoardsListPosts, Page<BoardItemView>>
{
    @Override
    public Page<BoardItemView> execute(RequestContext context, BoardsMethods.BoardsListPosts parameters)
    {
        BoardSort sort = parameters.sort() == null ? BoardSort.NEW : parameters.sort();
        return BoardManager.listPosts(parameters.board(), context.getSession().getAddress(), sort, parameters.page().number(), Configuration.getLimitsConfiguration().pageSize(parameters.page().limit()));
    }
}
