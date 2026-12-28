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

package net.nosial.socialbox.client;

import net.nosial.socialbox.classes.rpc.RpcState;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.RpcException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.enums.StandardError;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class RpcBatch
{
    private final SocialboxClient client;
    private final List<Call<?>> calls;
    private boolean sent;

    /**
     * Creates a batch.
     *
     * @param client The client.
     */
    RpcBatch(SocialboxClient client)
    {
        this.client = client;
        this.calls = new ArrayList<>();
    }

    /**
     * Adds a call.
     *
     * @param method The method.
     * @param parameters The parameters, may be null.
     * @param type The result type.
     * @param <T> The result type.
     * @return The call's result, filled in by {@link #send()}.
     */
    public <T> Result<T> add(StandardMethod method, Map<String, Object> parameters, Class<T> type)
    {
        if(this.sent)
        {
            throw new IllegalStateException("The batch has been sent");
        }

        // Half the envelope limit leaves room for the queued Finish, Release and Return messages that share it
        if(this.calls.size() >= ProtocolConstant.MAX_MESSAGES.getValue() / 2)
        {
            throw new IllegalStateException("A batch holds at most " + ProtocolConstant.MAX_MESSAGES.getValue() / 2 + " calls");
        }

        Result<T> result = new Result<>(type);
        this.calls.add(new Call<>(method, parameters, result));
        return result;
    }

    /**
     * Adds a call.
     *
     * @param method The method name.
     * @param parameters The parameters, may be null.
     * @param type The result type.
     * @param <T> The result type.
     * @return The call's result, filled in by {@link #send()}.
     */
    public <T> Result<T> add(String method, Map<String, Object> parameters, Class<T> type)
    {
        StandardMethod standard = NamedEnumInterface.fromName(StandardMethod.class, method);
        if(standard == null || !standard.getName().equals(method))
        {
            throw new RpcException(StandardError.RPC_METHOD_NOT_FOUND, String.format("Unknown method '%s'", method), null, method);
        }

        return this.add(standard, parameters, type);
    }

    /**
     * Sends the calls together and fills in every result.
     *
     * @throws SocialboxException If the envelope as a whole failed (a transport error).
     */
    public void send()
    {
        if(this.sent)
        {
            throw new IllegalStateException("The batch has been sent");
        }

        this.sent = true;
        if(this.calls.isEmpty())
        {
            return;
        }

        List<RpcState.Pending> pending = new ArrayList<>(this.calls.size());
        for(Call<?> call : this.calls)
        {
            pending.add(this.client.start(call.method(), call.parameters()));
        }

        this.client.flushRpc(0);
        for(int i = 0; i < this.calls.size(); i++)
        {
            Call<?> call = this.calls.get(i);
            try
            {
                call.result().complete(this.client.await(call.method(), pending.get(i), 0));
            }
            catch(RpcException e)
            {
                call.result().fail(e);
            }
        }
    }

    /**
     * Represents a single RPC call queued for batch execution.
     *
     * @param <T> the expected result type of the call
     */
    private record Call<T>(StandardMethod method, Map<String, Object> parameters, Result<T> result)
    {
    }

    /**
     * The result of one call of a batch.
     *
     * @param <T> The result type.
     */
    public static final class Result<T>
    {
        private final Class<T> type;
        private T value;
        private SocialboxException error;
        private boolean done;

        private Result(Class<T> type)
        {
            this.type = type;
        }

        private void complete(Object result)
        {
            this.done = true;
            this.value = SocialboxClient.as(result, this.type);
        }

        private void fail(SocialboxException error)
        {
            this.done = true;
            this.error = error;
        }

        /**
         * Returns whether the call succeeded.
         *
         * @return True when it was answered without an error.
         */
        public boolean isSuccess()
        {
            return this.done && this.error == null;
        }

        /**
         * Returns the call's error.
         *
         * @return The error, or null.
         */
        public SocialboxException getError()
        {
            return this.error;
        }

        /**
         * Returns the call's value.
         *
         * @return The value, null if the server returned none.
         * @throws SocialboxException The call's error.
         */
        public T get()
        {
            if(!this.done)
            {
                throw new IllegalStateException("The batch has not been sent");
            }

            if(this.error != null)
            {
                throw this.error;
            }

            return this.value;
        }
    }
}
