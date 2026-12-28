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

import java.nio.ByteBuffer;
import org.capnproto.MessageBuilder;
import org.capnproto.AnyPointer;
import net.nosial.socialbox.classes.encoding.capnp.CapnpSize;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.RemovalCause;
import net.nosial.socialbox.classes.encoding.capnp.CapnpMapper;
import net.nosial.socialbox.classes.encoding.capnp.CapnpStruct;
import net.nosial.socialbox.classes.encoding.capnp.StructSchema;
import net.nosial.socialbox.classes.rpc.RpcMethods;
import net.nosial.socialbox.classes.rpc.RpcState;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.protocol.Envelope;
import net.nosial.socialbox.objects.protocol.EnvelopeHeader;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.rpc.CapabilityIndex;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.objects.updates.UpdatePush;
import net.nosial.socialbox.server.classes.Administrators;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.PushWakes;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.interfaces.ConnectionInterface;
import net.nosial.socialbox.server.objects.SessionRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class SessionRpc
{
    private static final Logger log = LoggerFactory.getLogger(SessionRpc.class);
    private static final int PUSH_WINDOW = 8;
    private static final long WAIT_GRACE = 5_000L;
    private static final StructSchema PUSH = CapnpMapper.structOf(UpdatePush.class);
    private static final ScopedValue<SessionRpc> RECEIVING = ScopedValue.newInstance();
    private static final Cache<UUID, SessionRpc> SESSIONS = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofHours(1))
            .removalListener((UUID uuid, SessionRpc rpc, RemovalCause cause) ->
            {
                if(rpc != null)
                {
                    rpc.discard();
                }
            }).build();

    private final SessionRow session;
    private final Set<ConnectionInterface> connections = ConcurrentHashMap.newKeySet();
    private final AtomicInteger pushes = new AtomicInteger();
    private final AtomicInteger receiving = new AtomicInteger();
    private final AtomicInteger waiting = new AtomicInteger();
    private final Object sending = new Object();
    private volatile RpcState<RequestContext> state;
    private volatile RpcState.Ref.Import listener;
    private volatile long lastWait;
    private volatile long lastHeard;
    private int waiters;
    private volatile boolean closing;

    /**
     * Creates the RPC side of a session.
     *
     * @param session The session.
     */
    private SessionRpc(SessionRow session)
    {
        this.session = session;
        this.state = this.newState();
    }

    /**
     * Returns the RPC side of a session.
     *
     * @param session The session.
     * @return Its RPC side.
     */
    public static SessionRpc of(SessionRow session)
    {
        return SESSIONS.get(session.getUuid(), ignored -> new SessionRpc(session));
    }

    /**
     * Drops the RPC side of a session that closed or expired.
     *
     * @param sessionUuid The session.
     */
    public static void remove(UUID sessionUuid)
    {
        SessionRpc rpc = SESSIONS.getIfPresent(sessionUuid);
        if(rpc != null && RECEIVING.isBound() && RECEIVING.get() == rpc)
        {
            // A call of the session closes it (sessionsClose), so its answer goes out before the state is discarded
            rpc.closing = true;
            return;
        }

        SESSIONS.invalidate(sessionUuid);
    }

    /**
     * Forgets a streaming connection that closed. If it was the last one and pushes on it were never answered, the
     * session may have missed them, so it is woken unless it comes back soon.
     *
     * @param connection The connection.
     * @param session A session it carried.
     */
    public static void detach(ConnectionInterface connection, SessionRow session)
    {
        SessionRpc rpc = SESSIONS.getIfPresent(session.getUuid());
        if(rpc != null)
        {
            rpc.connections.remove(connection);
            if(rpc.pushes.get() > 0 && !rpc.isConnected())
            {
                PushWakes.lost(session);
            }
        }
    }

    /**
     * Returns whether a push would reach a session's client now, which is when a streaming connection is open, or an
     * HTTP request waits for pushes or did until a moment ago (the next one is on its way then). The lookup does not
     * count as a use, so a session nobody is connected to still leaves memory.
     *
     * @param sessionUuid The session.
     * @return True if it is reachable.
     */
    public static boolean isReachable(UUID sessionUuid)
    {
        SessionRpc rpc = SESSIONS.policy().getIfPresentQuietly(sessionUuid);
        return rpc != null && (rpc.isConnected() || rpc.waiting.get() > 0 || System.currentTimeMillis() - rpc.lastWait < WAIT_GRACE);
    }

    /**
     * Returns whether pushes to a session are unanswered and its client sent nothing since a time, so its connection
     * may be dead although it still looks open.
     *
     * @param sessionUuid The session.
     * @param since The time (ms).
     * @return True if it has been silent.
     */
    public static boolean isSilent(UUID sessionUuid, long since)
    {
        SessionRpc rpc = SESSIONS.policy().getIfPresentQuietly(sessionUuid);
        return rpc != null && rpc.pushes.get() > 0 && rpc.lastHeard < since;
    }

    /**
     * Creates an RPC state that holds nothing but the session's bootstrap capability.
     *
     * @return The state.
     */
    private RpcState<RequestContext> newState()
    {
        return new RpcState<>(new SessionTarget(), RpcState.Limits.DEFAULT, this::wake);
    }

    /**
     * Runs the messages of an envelope and returns what is to be answered at once. What the answer reports is on disk
     * before it leaves.
     *
     * @param body The envelope's body.
     * @param context The request context.
     * @param connection The streaming connection it arrived on, null for HTTP.
     * @return The body of the answering envelope for HTTP, or null if nothing waits or it went out on the streaming
     * connection already.
     * @throws SocialboxException If the body is malformed or breaks the RPC protocol.
     */
    public byte[] receive(byte[] body, RequestContext context, ConnectionInterface connection)
    {
        this.lastHeard = System.currentTimeMillis();
        this.receiving.incrementAndGet();
        try
        {
            return this.run(body, context, connection);
        }
        finally
        {
            this.receiving.decrementAndGet();
        }
    }

    /**
     * Runs the messages of an envelope, starting over if the client lost its RPC state.
     *
     * @param body The envelope's body.
     * @param context The request context.
     * @param connection The streaming connection it arrived on, null for HTTP.
     * @return The body of the answer for HTTP, null if nothing waits or it went out on the streaming connection.
     * @throws SocialboxException With RPC_BAD_REQUEST if the body is malformed or breaks the RPC protocol.
     */
    private byte[] run(byte[] body, RequestContext context, ConnectionInterface connection)
    {
        if(connection != null)
        {
            this.connections.add(connection);
        }

        CapnpStruct.Reader messages = read(body);
        if(RpcState.startsAfresh(messages))
        {
            this.reset();
        }

        RpcState<RequestContext> current = this.state;
        try
        {
            ScopedValue.where(RECEIVING, this).run(() -> current.receive(messages, context));
        }
        catch(RpcState.AbortException e)
        {
            this.reset();
            throw new SocialboxException(StandardError.RPC_BAD_REQUEST, e.getMessage());
        }
        catch(IllegalArgumentException | org.capnproto.DecodeException e)
        {
            this.reset();
            throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "Malformed RPC message");
        }

        if(connection != null)
        {
            this.deliver(connection);
            this.endIfClosed();
            return null;
        }

        byte[] replies = this.take(current);
        this.endIfClosed();
        return replies;
    }

    /**
     * Takes the next body to send. Whoever sends may carry the answers of an envelope another thread is still
     * receiving, so while one is, what its calls wrote goes to disk first. The lock keeps that thread from finishing
     * before the check.
     *
     * @param from The RPC state to take it from.
     * @return The body, or null if nothing waits.
     */
    private byte[] take(RpcState<RequestContext> from)
    {
        synchronized(this.sending)
        {
            byte[] body = from.flush();
            if(body != null && this.receiving.get() > 0)
            {
                TransientStore.barrier();
            }

            return body;
        }
    }

    /**
     * Forgets this session once a call of the envelope just answered closed it, now that its answer is on its way.
     */
    private void endIfClosed()
    {
        if(this.closing)
        {
            SESSIONS.invalidate(this.session.getUuid());
        }
    }

    /**
     * Reads the messages of an envelope.
     *
     * @param body The body.
     * @return The messages.
     * @throws SocialboxException If the body is malformed.
     */
    public static CapnpStruct.Reader read(byte[] body)
    {
        try
        {
            return RpcState.readMessages(body, ProtocolConstant.MAX_FRAME_SIZE.getInt());
        }
        catch(RuntimeException e)
        {
            throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "Malformed RPC messages");
        }
    }

    /**
     * Waits until something is to be sent to the client or the time runs out, for an HTTP request with
     * {@code Socialbox-Wait}. A newer waiting request of the session ends an older one.
     *
     * @param millis The longest wait.
     * @return The body of an envelope, or null if nothing came.
     */
    public byte[] await(long millis)
    {
        long deadline = System.currentTimeMillis() + millis;
        this.waiting.incrementAndGet();
        synchronized(this)
        {
            int turn = ++this.waiters;
            try
            {
                while(!this.state.hasOutbox() && turn == this.waiters)
                {
                    long remaining = deadline - System.currentTimeMillis();
                    if(remaining <= 0)
                    {
                        break;
                    }

                    this.wait(remaining);
                }
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
            finally
            {
                this.lastWait = System.currentTimeMillis();
                this.waiting.decrementAndGet();
                this.notifyAll();
            }
        }

        return this.take(this.state);
    }

    /**
     * Seals the body of an envelope to the client.
     *
     * @param body The body.
     * @return The envelope.
     */
    public SealedEnvelope seal(byte[] body)
    {
        EnvelopeHeader header = EnvelopeHeader.now(EnvelopeType.MESSAGES, this.session.getUuid(), SessionManager.nextServerSeq(this.session));
        byte[] key = this.session.getServerKey().at(header.seq());
        this.session.getServerKey().advance(header.seq());
        return Envelope.seal(header, key, body);
    }

    /**
     * Sends what waits on the first open streaming connection, or wakes the HTTP requests that wait for it.
     */
    private void wake()
    {
        if(RECEIVING.isBound() && RECEIVING.get() == this)
        {
            // The envelope being received is answered once all its messages ran
            return;
        }

        for(ConnectionInterface connection : this.connections)
        {
            if(!connection.isOpen())
            {
                this.connections.remove(connection);
                continue;
            }

            try
            {
                this.deliver(connection);
                return;
            }
            catch(RuntimeException e)
            {
                log.debug("Could not deliver to a connection of session {}", this.session.getUuid(), e);
                this.connections.remove(connection);
            }
        }

        synchronized(this)
        {
            this.notifyAll();
        }
    }

    /**
     * Sends everything waiting on a streaming connection, one envelope after another, in order.
     *
     * @param connection The connection.
     */
    private void deliver(ConnectionInterface connection)
    {
        synchronized(this.sending)
        {
            byte[] body;
            while((body = this.take(this.state)) != null)
            {
                connection.sendEnvelope(this.seal(body));
            }
        }
    }

    /**
     * Returns whether a streaming connection of the session is open.
     *
     * @return True if one is.
     */
    public boolean isConnected()
    {
        this.connections.removeIf(connection -> !connection.isOpen());
        return !this.connections.isEmpty();
    }

    /**
     * Sends what waits for the session once its streaming connection can take more.
     */
    public void resume()
    {
        this.wake();
        UpdateHub.resume(this);
    }

    /**
     * Fails everything under way and starts over with a new RPC state.
     */
    private void reset()
    {
        RpcState<RequestContext> old = this.state;
        this.listener = null;
        this.pushes.set(0);
        this.state = this.newState();
        old.fail(new SocialboxException(StandardError.RPC_BAD_REQUEST, "The session's RPC was reset"));
        UpdateHub.removeTarget(this);
    }

    /**
     * Fails everything under way, because the session ended.
     */
    private void discard()
    {
        this.listener = null;
        this.state.fail(new SocialboxException(StandardError.SESSION_EXPIRED, "The session ended"));
        UpdateHub.removeTarget(this);
    }

    /**
     * Returns the session.
     *
     * @return The session.
     */
    public SessionRow getSession()
    {
        return this.session;
    }

    /**
     * Keeps the update listener a call passed, replacing the one kept before.
     *
     * @param context The request context of the call.
     * @param listener The listener's index in the call's capability table.
     */
    public void listen(RequestContext context, CapabilityIndex listener)
    {
        RpcState.Ref.Import imported = context.getCall().retain(listener.index());
        RpcState.Ref.Import old = this.listener;
        this.listener = imported;
        if(old != null && !old.equals(imported))
        {
            this.state.release(old);
        }
    }

    /**
     * Returns whether the client registered a listener.
     *
     * @return True if pushes have somewhere to go.
     */
    public boolean isListening()
    {
        return this.listener != null && !this.state.isAborted();
    }

    /**
     * Returns whether another push may be sent now.
     *
     * @return True if the push window has room.
     */
    public boolean canPush()
    {
        if(!this.isListening() || this.pushes.get() >= PUSH_WINDOW)
        {
            return false;
        }

        // A streaming client that does not read its socket must not make the server buffer pushes for it
        for(ConnectionInterface connection : this.connections)
        {
            if(connection.isOpen() && !connection.canSend())
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns whether half of the push window is in use, so what can be missed (typing) leaves the rest to messages.
     *
     * @return True if it is.
     */
    public boolean isBusy()
    {
        return this.pushes.get() >= PUSH_WINDOW / 2;
    }

    /**
     * Pushes an update page to the client's listener.
     *
     * @param page The page.
     * @return True if it was queued, false if the window is full or no listener is registered.
     */
    public boolean push(UpdatePage page)
    {
        RpcState.Ref.Import target = this.listener;
        if(target == null || this.pushes.incrementAndGet() > PUSH_WINDOW)
        {
            this.pushes.decrementAndGet();
            return false;
        }

        try
        {
            RpcState.Pending pending = this.state.call(target, RpcMethods.LISTENER_INTERFACE, 0, (content, caps) ->
                    CapnpMapper.write(new UpdatePush(page), content.initAs(PUSH.factory())));
            pending.result().whenComplete((returned, error) ->
            {
                this.pushes.decrementAndGet();
                if(error != null && this.listener == target)
                {
                    // A listener that fails is gone (released, or its client broken); the client subscribes again
                    log.debug("Update listener of session {} failed", this.session.getUuid(), error);
                    this.listener = null;
                    UpdateHub.removeTarget(this);
                    return;
                }

                UpdateHub.resume(this);
            });
            return true;
        }
        catch(SocialboxException e)
        {
            this.pushes.decrementAndGet();
            return false;
        }
    }

    private static final class SessionTarget implements RpcState.Target<RequestContext>
    {
        @Override
        public RpcState.Results call(long interfaceId, int methodId, RpcState.Call<RequestContext> call)
        {
            if(interfaceId != RpcMethods.SESSION_INTERFACE)
            {
                throw new SocialboxException(StandardError.RPC_METHOD_NOT_FOUND, "Unknown interface");
            }

            FunctionSet functionSet = null;
            for(FunctionSet candidate : FunctionSet.values())
            {
                if(candidate.getIndex() == methodId)
                {
                    functionSet = candidate;
                }
            }

            // Management is handed out only to this server's administrators, and looks absent to everyone else
            if(functionSet == null || functionSet == FunctionSet.UNKNOWN || !Configuration.getCapabilitiesConfiguration().isEnabled(functionSet) ||
                    (functionSet == FunctionSet.MANAGEMENT && !Administrators.isAdministrator(call.context().getSession())))
            {
                throw new SocialboxException(StandardError.RPC_METHOD_NOT_FOUND, "This server does not run that function set");
            }

            return RpcState.Results.capability(FunctionSetTarget.of(functionSet));
        }
    }

    private static final class FunctionSetTarget implements RpcState.Target<RequestContext>
    {
        private static final FunctionSetTarget[] TARGETS = new FunctionSetTarget[FunctionSet.values().length];

        private final FunctionSet functionSet;
        private final long interfaceId;

        /**
         * Creates the capability of a function set.
         *
         * @param functionSet The function set.
         */
        private FunctionSetTarget(FunctionSet functionSet)
        {
            this.functionSet = functionSet;
            this.interfaceId = RpcMethods.interfaceOf(functionSet);
        }

        /**
         * Returns the capability of a function set, which every session shares.
         *
         * @param functionSet The function set.
         * @return The capability.
         */
        private static synchronized FunctionSetTarget of(FunctionSet functionSet)
        {
            if(TARGETS[functionSet.ordinal()] == null)
            {
                TARGETS[functionSet.ordinal()] = new FunctionSetTarget(functionSet);
            }

            return TARGETS[functionSet.ordinal()];
        }

        @Override
        public RpcState.Results call(long interfaceId, int methodId, RpcState.Call<RequestContext> call)
        {
            StandardMethod method = interfaceId == this.interfaceId ? RpcMethods.method(interfaceId, methodId) : null;
            if(method == null || method.getFunctionSet() != this.functionSet)
            {
                throw new SocialboxException(StandardError.RPC_METHOD_NOT_FOUND, "Unknown method");
            }

            RequestContext context = call.context();
            context.setCall(call);
            Object result;
            try
            {
                result = MethodDispatcher.dispatch(method, context, call.params());
            }
            catch(SocialboxException e)
            {
                return RpcState.Results.of(content -> RpcMethods.writeError(method, e, content));
            }

            long estimate = CapnpSize.estimate(result);
            if(estimate >= 0)
            {
                return new RpcState.Results()
                {
                    @Override
                    public <C> void write(AnyPointer.Builder content, RpcState.CapTable<C> caps)
                    {
                        try
                        {
                            RpcMethods.writeResults(method, result, content);
                        }
                        catch(RuntimeException e)
                        {
                            log.error("Could not write the result of {}", method.getName(), e);
                            RpcMethods.writeError(method, e, content);
                        }
                    }

                    @Override
                    public long size()
                    {
                        return estimate;
                    }
                };
            }

            MessageBuilder scratch = new MessageBuilder();
            AnyPointer.Builder root = scratch.getRoot(AnyPointer.factory);
            try
            {
                RpcMethods.writeResults(method, result, root);
            }
            catch(RuntimeException e)
            {
                log.error("Could not write the result of {}", method.getName(), e);
                return RpcState.Results.of(content -> RpcMethods.writeError(method, e, content));
            }

            long size = 0;
            for(ByteBuffer segment : scratch.getSegmentsForOutput())
            {
                size += segment.remaining();
            }

            AnyPointer.Reader written = root.asReader();
            long bytes = size;
            return new RpcState.Results()
            {
                @Override
                public <C> void write(AnyPointer.Builder content, RpcState.CapTable<C> caps)
                {
                    content.setAs(AnyPointer.factory, written);
                }

                @Override
                public long size()
                {
                    return bytes;
                }
            };
        }
    }
}
