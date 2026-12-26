package net.nosial.socialbox.server.methods.boards;

import net.nosial.socialbox.objects.methods.BoardsMethods;
import java.util.List;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.BOARDS_GET_LOG, requireAuthentication = false)
public final class BoardsGetLog implements MethodInterface<BoardsMethods.BoardsGetLog, List<BoardEntry>>
{
    @Override
    public List<BoardEntry> execute(RequestContext context, BoardsMethods.BoardsGetLog parameters)
    {
        // Banned accounts read nothing of the board
        BoardManager.requireReader(parameters.board(), context.getSession().getAddress());
        return BoardManager.getLog(parameters.board(), parameters.after() == null ? -1 : parameters.after(),
                Configuration.getLimitsConfiguration().pageSize(parameters.limit()));
    }
}
