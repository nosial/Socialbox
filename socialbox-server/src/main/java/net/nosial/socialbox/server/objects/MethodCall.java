/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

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
