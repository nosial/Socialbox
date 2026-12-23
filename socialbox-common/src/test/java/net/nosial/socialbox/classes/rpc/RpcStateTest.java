package net.nosial.socialbox.classes.rpc;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.encoding.capnp.CapnpSchema;
import net.nosial.socialbox.classes.encoding.capnp.StructSchema;
import net.nosial.socialbox.classes.encoding.capnp.CapnpStruct;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import org.capnproto.MessageBuilder;
import org.capnproto.StructList;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RpcStateTest
{
    private static final long CORE = RpcMethods.interfaceOf(FunctionSet.CORE);

    private static RpcState<Void> server(RpcState.Limits limits)
    {
        RpcState.Target<Void> core = (interfaceId, methodId, call) ->
        {
            if(interfaceId != CORE || methodId != 0)
            {
                throw new SocialboxException(StandardError.RPC_METHOD_NOT_FOUND, "Unknown method");
            }

            return RpcState.Results.of(content -> RpcMethods.writeResults(StandardMethod.PING, true, content));
        };
        RpcState.Target<Void> session = (interfaceId, methodId, call) -> RpcState.Results.capability(core);
        return new RpcState<>(session, limits, null);
    }

    private static void pump(RpcState<Void> from, RpcState<Void> to)
    {
        byte[] body = from.flush();
        if(body != null)
        {
            to.receive(read(body), null);
        }
    }

    private static CapnpStruct.Reader read(byte[] body)
    {
        return RpcState.readMessages(body, 1 << 20);
    }

    private static RpcState.Pending ping(RpcState<Void> client)
    {
        RpcState.Pending bootstrap = client.bootstrap();
        RpcState.Pending core = client.call(bootstrap.pipeline(), RpcMethods.SESSION_INTERFACE, FunctionSet.CORE.getIndex(), (content, caps) -> {}, true);
        return client.call(core.pipeline(0), CORE, 0, (content, caps) -> RpcMethods.writeParams(StandardMethod.PING, Map.of(), content));
    }

    private static SocialboxException failure(CompletableFuture<?> future)
    {
        ExecutionException e = assertThrows(ExecutionException.class, () -> future.get(1, TimeUnit.SECONDS));
        return assertInstanceOf(SocialboxException.class, e.getCause());
    }

    @Test
    public void testPipelining() throws Exception
    {
        RpcState<Void> client = new RpcState<>(null, RpcState.Limits.DEFAULT, null);
        RpcState<Void> server = server(RpcState.Limits.DEFAULT);

        RpcState.Pending ping = ping(client);
        pump(client, server);
        pump(server, client);

        RpcState.Returned returned = ping.result().get(1, TimeUnit.SECONDS);
        assertEquals(Boolean.TRUE, RpcMethods.readResults(StandardMethod.PING, returned.content()));
        // Every question was answered; the held bootstrap and function-set questions only send no Finish
        assertEquals(0, client.pendingCalls());
    }

    @Test
    public void testACallOnItselfFailsAtOnce() throws Exception
    {
        RpcState<Void> client = new RpcState<>(null, RpcState.Limits.DEFAULT, null);
        RpcState<Void> server = server(RpcState.Limits.DEFAULT);

        // The client's first call is question 0, so this one is pipelined on its own answer
        RpcState.Pending own = client.call(new RpcState.Ref.Promise(0, new short[0]), CORE, 0, (content, caps) -> {});
        assertEquals(0, own.questionId());
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> pump(client, server));
        pump(server, client);
        assertEquals(StandardError.RPC_BAD_REQUEST, failure(own.result()).getError());

        RpcState.Pending ping = ping(client);
        pump(client, server);
        pump(server, client);
        assertEquals(Boolean.TRUE, RpcMethods.readResults(StandardMethod.PING, ping.result().get(1, TimeUnit.SECONDS).content()));
    }

    @Test
    public void testCrossEnvelopePipeliningWaits() throws Exception
    {
        RpcState<Void> client = new RpcState<>(null, RpcState.Limits.DEFAULT, null);
        RpcState<Void> server = server(RpcState.Limits.DEFAULT);

        RpcState.Pending bootstrap = client.bootstrap();
        RpcState.Pending core = client.call(bootstrap.pipeline(), RpcMethods.SESSION_INTERFACE, FunctionSet.CORE.getIndex(), (content, caps) -> {}, true);
        byte[] first = client.flush();
        RpcState.Pending ping = client.call(core.pipeline(0), CORE, 0, (content, caps) -> RpcMethods.writeParams(StandardMethod.PING, Map.of(), content));
        assertNull(client.flush());
        assertSame(core.result(), client.blocker());

        server.receive(read(first), null);
        pump(server, client);
        assertNull(client.blocker());
        pump(client, server);
        pump(server, client);
        assertEquals(Boolean.TRUE, RpcMethods.readResults(StandardMethod.PING, ping.result().get(1, TimeUnit.SECONDS).content()));
    }

    @Test
    public void testEnvelopesStayWithinTheByteBudget() throws Exception
    {
        RpcState.Target<Void> core = (interfaceId, methodId, call) -> new RpcState.Results()
        {
            @Override
            public <C> void write(org.capnproto.AnyPointer.Builder content, RpcState.CapTable<C> caps)
            {
                RpcMethods.writeResults(StandardMethod.PING, true, content);
            }

            @Override
            public long size()
            {
                return ProtocolConstant.MAX_FRAME_SIZE.getValue() / 2;
            }
        };
        RpcState<Void> server = new RpcState<>((interfaceId, methodId, call) -> RpcState.Results.capability(core), RpcState.Limits.DEFAULT, null);
        RpcState<Void> client = new RpcState<>(null, RpcState.Limits.DEFAULT, null);

        RpcState.Pending bootstrap = client.bootstrap();
        RpcState.Ref target = client.call(bootstrap.pipeline(), RpcMethods.SESSION_INTERFACE, FunctionSet.CORE.getIndex(), (content, caps) -> {}, true).pipeline(0);
        RpcState.Pending first = client.call(target, CORE, 0, (content, caps) -> RpcMethods.writeParams(StandardMethod.PING, Map.of(), content));
        RpcState.Pending second = client.call(target, CORE, 0, (content, caps) -> RpcMethods.writeParams(StandardMethod.PING, Map.of(), content));
        pump(client, server);

        pump(server, client);
        assertEquals(Boolean.TRUE, RpcMethods.readResults(StandardMethod.PING, first.result().get(1, TimeUnit.SECONDS).content()));
        assertFalse(second.result().isDone());

        pump(server, client);
        assertEquals(Boolean.TRUE, RpcMethods.readResults(StandardMethod.PING, second.result().get(1, TimeUnit.SECONDS).content()));
    }

    @Test
    public void testUnwritableMessagesFailAlone() throws Exception
    {
        RpcState.Target<Void> core = (interfaceId, methodId, call) -> methodId == 0
                ? RpcState.Results.of(content -> RpcMethods.writeResults(StandardMethod.PING, true, content))
                : RpcState.Results.of(content ->
                {
                    throw new IllegalStateException("Cannot be written");
                });
        RpcState<Void> server = new RpcState<>((interfaceId, methodId, call) -> RpcState.Results.capability(core), RpcState.Limits.DEFAULT, null);
        RpcState<Void> client = new RpcState<>(null, RpcState.Limits.DEFAULT, null);

        RpcState.Pending bootstrap = client.bootstrap();
        RpcState.Ref target = client.call(bootstrap.pipeline(), RpcMethods.SESSION_INTERFACE, FunctionSet.CORE.getIndex(), (content, caps) -> {}, true).pipeline(0);
        RpcState.Pending unwritableResults = client.call(target, CORE, 1, (content, caps) -> {});
        RpcState.Pending unwritableParams = client.call(target, CORE, 0, (content, caps) ->
        {
            throw new IllegalStateException("Cannot be written");
        });
        RpcState.Pending ping = client.call(target, CORE, 0, (content, caps) -> RpcMethods.writeParams(StandardMethod.PING, Map.of(), content));

        pump(client, server);
        ExecutionException params = assertThrows(ExecutionException.class, () -> unwritableParams.result().get(1, TimeUnit.SECONDS));
        assertInstanceOf(IllegalStateException.class, params.getCause());

        pump(server, client);
        assertEquals(StandardError.RPC_BAD_REQUEST, failure(unwritableResults.result()).getError());
        assertEquals(Boolean.TRUE, RpcMethods.readResults(StandardMethod.PING, ping.result().get(1, TimeUnit.SECONDS).content()));
        assertEquals(0, client.pendingCalls());
    }

    @Test
    public void testErrors()
    {
        RpcState<Void> client = new RpcState<>(null, RpcState.Limits.DEFAULT, null);
        RpcState<Void> server = server(RpcState.Limits.DEFAULT);

        RpcState.Pending bootstrap = client.bootstrap();
        RpcState.Pending core = client.call(bootstrap.pipeline(), RpcMethods.SESSION_INTERFACE, FunctionSet.CORE.getIndex(), (content, caps) -> {}, true);
        RpcState.Pending unknown = client.call(core.pipeline(0), CORE, 999, (content, caps) -> RpcMethods.writeParams(StandardMethod.PING, Map.of(), content));
        RpcState.Pending stray = client.call(new RpcState.Ref.Promise(4242, new short[0]), CORE, 0, (content, caps) -> {});
        pump(client, server);
        pump(server, client);

        assertEquals(StandardError.RPC_METHOD_NOT_FOUND, failure(unknown.result()).getError());
        assertEquals(StandardError.RPC_BAD_REQUEST, failure(stray.result()).getError());
        assertFalse(server.isAborted());
    }

    @Test
    public void testTooManyMessages()
    {
        RpcState<Void> client = new RpcState<>(null, RpcState.Limits.DEFAULT, null);
        RpcState<Void> server = server(new RpcState.Limits(2, 64, 256, 64, 64, 1024));

        ping(client);
        byte[] body = client.flush();
        assertThrows(RpcState.AbortException.class, () -> server.receive(read(body), null));
        assertTrue(server.isAborted());
    }

    @Test
    public void testRefuseAll() throws Exception
    {
        RpcState<Void> client = new RpcState<>(null, RpcState.Limits.DEFAULT, null);
        RpcState.Pending ping = ping(client);
        CapnpStruct.Reader sent = read(client.flush());
        assertTrue(RpcState.startsAfresh(sent));

        SocialboxException refusal = new SocialboxException(StandardError.REPLAY_DETECTED, "Seen", Map.of("reason", "stale",
                "highest", 7L));
        byte[] refusals = RpcState.refuseAll(sent, refusal, RpcMethods.errorResults());
        client.receive(read(refusals), null);

        RpcState.Returned returned = ping.result().get(1, TimeUnit.SECONDS);
        SocialboxException error = assertThrows(SocialboxException.class,
                () -> RpcMethods.readResults(StandardMethod.PING, returned.content()));
        assertEquals(StandardError.REPLAY_DETECTED, error.getError());
        assertEquals("stale", ((Map<?, ?>) error.getData()).get("reason"));

        assertNull(RpcState.refuseAll(read(RpcState.emptyMessages()), refusal, RpcMethods.errorResults()));
        assertFalse(RpcState.startsAfresh(read(RpcState.emptyMessages())));
    }

    @Test
    public void testErrorResults() throws Exception
    {
        RpcState.Target<Void> core = (interfaceId, methodId, call) -> RpcState.Results.of(content ->
                RpcMethods.writeError(StandardMethod.PING, new SocialboxException(StandardError.RATE_LIMITED, "Slow down",
                        Map.of("retry_after", 3L)), content));
        RpcState<Void> server = new RpcState<>((interfaceId, methodId, call) -> RpcState.Results.capability(core),
                RpcState.Limits.DEFAULT, null);
        RpcState<Void> client = new RpcState<>(null, RpcState.Limits.DEFAULT, null);

        RpcState.Pending ping = ping(client);
        pump(client, server);
        pump(server, client);

        RpcState.Returned returned = ping.result().get(1, TimeUnit.SECONDS);
        SocialboxException error = assertThrows(SocialboxException.class,
                () -> RpcMethods.readResults(StandardMethod.PING, returned.content()));
        assertEquals(StandardError.RATE_LIMITED, error.getError());
        assertEquals("Slow down", error.getMessage());
        assertEquals(3L, ((Map<?, ?>) error.getData()).get("retry_after"));
    }

    private static byte[] finish(int questionId)
    {
        StructSchema messages = CapnpSchema.get().struct("core.capnp:Messages");
        StructSchema message = CapnpSchema.get().struct("capnp/rpc.capnp:Message");
        StructSchema finish = CapnpSchema.get().struct("capnp/rpc.capnp:Finish");
        MessageBuilder builder = new MessageBuilder();
        StructList.Builder<CapnpStruct.Builder> list = builder.initRoot(messages.factory()).initList(messages.field("list"), 1);
        list.get(0).initStruct(message.field("finish")).setLong(finish.field("questionId"), questionId);
        return Capnp.pack(builder);
    }

    @Test
    public void testAnEarlyFinishDoesNotFreeARunningCall() throws Exception
    {
        RpcState.Deferred running = RpcState.Results.deferred();
        RpcState.Target<Void> core = (interfaceId, methodId, call) -> running;
        RpcState.Target<Void> session = (interfaceId, methodId, call) -> RpcState.Results.capability(core);
        // The session, its function set and one call
        RpcState<Void> server = new RpcState<>(session, new RpcState.Limits(128, 3, 256, 64, 64, 1024), null);
        RpcState<Void> client = new RpcState<>(null, RpcState.Limits.DEFAULT, null);

        RpcState.Pending bootstrap = client.bootstrap();
        RpcState.Pending core1 = client.call(bootstrap.pipeline(), RpcMethods.SESSION_INTERFACE, FunctionSet.CORE.getIndex(), (content, caps) -> {}, true);
        RpcState.Pending first = client.call(core1.pipeline(0), CORE, 0, (content, caps) -> RpcMethods.writeParams(StandardMethod.PING, Map.of(), content));
        pump(client, server);
        pump(server, client);
        server.receive(read(finish(first.questionId())), null);

        RpcState.Pending second = client.call(core1.pipeline(0), CORE, 0, (content, caps) -> RpcMethods.writeParams(StandardMethod.PING, Map.of(), content));
        pump(client, server);
        pump(server, client);
        assertEquals(StandardError.SERVER_UNAVAILABLE, failure(second.result()).getError());

        running.complete(RpcState.Results.of(content -> RpcMethods.writeResults(StandardMethod.PING, true, content)));
        pump(server, client);
        assertTrue(first.result().isDone());
        RpcState.Pending third = client.call(core1.pipeline(0), CORE, 0, (content, caps) -> RpcMethods.writeParams(StandardMethod.PING, Map.of(), content));
        pump(client, server);
        pump(server, client);
        assertEquals(Boolean.TRUE, RpcMethods.readResults(StandardMethod.PING, third.result().get(1, TimeUnit.SECONDS).content()));
    }
}
