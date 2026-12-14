package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.server.classes.rpc.RequestContext;

public interface MethodInterface<P extends Record & MethodParametersInterface<R>, R>
{
    /**
     * Executes the method.
     *
     * @param context The request context.
     * @param parameters The bound parameters.
     * @return The result.
     * @throws SocialboxException If the request fails.
     */
    R execute(RequestContext context, P parameters);
}
