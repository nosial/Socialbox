package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.objects.updates.UpdateSelection;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

import java.util.List;

@RpcMethod(value = StandardMethod.UPDATES_SET)
public final class UpdatesSet implements MethodInterface<CoreMethods.UpdatesSet, UpdateSelection>
{
    @Override
    public UpdateSelection execute(RequestContext context, CoreMethods.UpdatesSet parameters)
    {
        List<String> streams = parameters.streams() == null ? List.of() : parameters.streams();
        List<String> types = parameters.types() == null ? List.of() : parameters.types();
        if(streams.size() > Configuration.getLimitsConfiguration().getInt(ServerLimit.UPDATES_MAX_SUBSCRIPTIONS) ||
                streams.stream().distinct().count() != streams.size())
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Every stream is named once, within the subscription limit");
        }

        for(String stream : streams)
        {
            if(!UpdateStreams.isOwn(stream))
            {
                // Spaces are followed with a proof per call where they need one; only their names are kept
                UpdateHub.provider(stream);
            }
        }

        for(String type : types)
        {
            if(NamedEnumInterface.fromName(EventType.class, type) == EventType.UNKNOWN)
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Unknown event type: " + type);
            }
        }

        UpdateSelection selection = streams.isEmpty() && types.isEmpty() ? null : new UpdateSelection(streams, types);
        SessionManager.setUpdates(context.getSession(), selection);
        return selection == null ? new UpdateSelection(List.of(), List.of()) : selection;
    }
}
