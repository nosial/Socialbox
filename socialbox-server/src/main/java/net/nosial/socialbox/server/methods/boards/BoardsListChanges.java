package net.nosial.socialbox.server.methods.boards;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.methods.BoardsMethods;
import net.nosial.socialbox.objects.boards.BoardChanges;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.BOARDS_LIST_CHANGES, requireAuthentication = false)
public final class BoardsListChanges implements MethodInterface<BoardsMethods.BoardsListChanges, List<BoardChanges>>
{
    @Override
    public List<BoardChanges> execute(RequestContext context, BoardsMethods.BoardsListChanges parameters)
    {
        int max = ProtocolConstant.BOARDS_MAX_CHANGES.getInt();
        if(parameters.cursors().isEmpty() || parameters.cursors().size() > max)
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "Follow between 1 and boards_max_changes boards per call");
        }

        return BoardManager.changes(parameters.cursors(), context.getSession().getAddress(), Configuration.getLimitsConfiguration().pageSize(parameters.limit()));
    }
}
