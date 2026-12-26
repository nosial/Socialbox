package net.nosial.socialbox.server.methods.boards;

import net.nosial.socialbox.objects.methods.BoardsMethods;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.BOARDS_GET_ITEMS, requireAuthentication = false)
public final class BoardsGetItems implements MethodInterface<BoardsMethods.BoardsGetItems, List<BoardItemView>>
{
    @Override
    public List<BoardItemView> execute(RequestContext context, BoardsMethods.BoardsGetItems parameters)
    {
        return BoardManager.items(parameters.board(), parameters.itemUuids(), context.getSession().getAddress());
    }
}
