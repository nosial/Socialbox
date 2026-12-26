package net.nosial.socialbox.server.objects;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.server.classes.rpc.RequestContext;

import java.util.function.Supplier;

public final class MethodCall
{
    private final StandardMethod method;
    private final RequestContext context;
    private final Supplier<Record> binder;
    private Record parameters;

    /**
     * Creates a call.
     *
     * @param method The method.
     * @param context The request context.
     * @param binder Reads the parameters from the request.
     */
    public MethodCall(StandardMethod method, RequestContext context, Supplier<Record> binder)
    {
        this.method = method;
        this.context = context;
        this.binder = binder;
    }

    /**
     * Returns the method called.
     *
     * @return The method.
     */
    public StandardMethod getMethod()
    {
        return this.method;
    }

    /**
     * Returns the request context, with the session, transport and connection.
     *
     * @return The context.
     */
    public RequestContext getContext()
    {
        return this.context;
    }

    /**
     * Returns the call's parameters, read on first use.
     *
     * @return The parameter record of the method.
     * @throws net.nosial.socialbox.exceptions.SocialboxException If the parameters are invalid.
     */
    public Record getParameters()
    {
        // A call runs on one thread, so the lazy read needs no lock
        if(this.parameters == null)
        {
            this.parameters = this.binder.get();
        }

        return this.parameters;
    }

    /**
     * Returns the call with other parameters.
     *
     * @param parameters The parameters, already checked to be the method's parameter record.
     * @return The call.
     */
    public MethodCall withParameters(Record parameters)
    {
        return new MethodCall(this.method, this.context, () -> parameters);
    }
}
