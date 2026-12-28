package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.Reach;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.TransparencyLog;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RpcMethod(value = StandardMethod.TRANSPARENCY_GET_PROOF, requireAuthentication = false)
public final class TransparencyGetProof implements MethodInterface<CoreMethods.TransparencyGetProof, TransparencyProof>
{
    @Override
    public TransparencyProof execute(RequestContext context, CoreMethods.TransparencyGetProof parameters)
    {
        if(!ServerIdentity.isLocal(parameters.peer()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "A server answers only for its own accounts");
        }

        if(context.isHost() || context.getSession().getAccountUuid() == null || !parameters.peer().equals(context.getAddress()))
        {
            Reach.require(context, parameters.peer(), Reach.Access.KEYS, parameters.pass(), parameters.known(), null);
        }

        return TransparencyLog.prove(parameters.peer(), parameters.knownSize() == null ? 0 : parameters.knownSize());
    }
}
