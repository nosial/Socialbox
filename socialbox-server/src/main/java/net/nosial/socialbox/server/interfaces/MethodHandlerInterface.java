package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.server.classes.rpc.MethodChain;
import net.nosial.socialbox.server.objects.MethodCall;

public interface MethodHandlerInterface
{
    /**
     * Handles a call of a method. The handler runs the rest of the chain (later plugins' handlers, then the method
     * itself) with {@link MethodChain#proceed()}, or with other parameters through {@link MethodChain#proceed(Record)}.
     * It may act before, change the result after, or answer without proceeding to replace the method. Errors are
     * thrown as {@link net.nosial.socialbox.exceptions.SocialboxException} with a standard error; anything else
     * answers the caller with INTERNAL_SERVER_ERROR.
     *
     * @param call The call.
     * @param next The rest of the chain.
     * @return The result, of the method's result type.
     */
    Object handle(MethodCall call, MethodChain next);
}
