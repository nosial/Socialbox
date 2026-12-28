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

package net.nosial.socialbox.server.classes.rpc;

import net.nosial.socialbox.classes.rpc.RpcMethods;
import net.nosial.socialbox.server.interfaces.MethodHandlerInterface;
import net.nosial.socialbox.server.objects.MethodCall;

import java.util.function.Function;

public final class MethodChain
{
    private final MethodHandlerInterface[] handlers;
    private final int position;
    private final MethodCall call;
    private final Function<MethodCall, Object> terminal;

    /**
     * Creates the rest of a chain.
     *
     * @param handlers All handlers of the call, in order.
     * @param position The next handler to run.
     * @param call The call.
     * @param terminal The server's own step.
     */
    private MethodChain(MethodHandlerInterface[] handlers, int position, MethodCall call, Function<MethodCall, Object> terminal)
    {
        this.handlers = handlers;
        this.position = position;
        this.call = call;
        this.terminal = terminal;
    }

    /**
     * Runs a call through handlers and then the server's own step.
     *
     * @param handlers The handlers, in order.
     * @param call The call.
     * @param terminal The server's own step.
     * @return The result.
     */
    public static Object run(MethodHandlerInterface[] handlers, MethodCall call, Function<MethodCall, Object> terminal)
    {
        return handlers.length == 0 ? terminal.apply(call) : new MethodChain(handlers, 0, call, terminal).proceed();
    }

    /**
     * Runs the rest of the chain with the call as it is.
     *
     * @return The result.
     */
    public Object proceed()
    {
        if(this.position == this.handlers.length)
        {
            return this.terminal.apply(this.call);
        }

        return this.handlers[this.position].handle(this.call, new MethodChain(this.handlers, this.position + 1, this.call, this.terminal));
    }

    /**
     * Runs the rest of the chain with other parameters.
     *
     * @param parameters The parameters, of the method's parameter record type.
     * @return The result.
     * @throws IllegalStateException If the record is not the method's parameter record, which is a plugin bug.
     */
    public Object proceed(Record parameters)
    {
        Class<? extends Record> expected = RpcMethods.parameterClass(this.call.getMethod());
        if(parameters == null || parameters.getClass() != expected)
        {
            throw new IllegalStateException(String.format("%s takes %s, not %s", this.call.getMethod().getName(), expected.getName(),
                    parameters == null ? "null" : parameters.getClass().getName()));
        }

        return new MethodChain(this.handlers, this.position, this.call.withParameters(parameters), this.terminal).proceed();
    }
}
