package net.nosial.socialbox.classes.rpc;

import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.classes.encoding.Capabilities;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.classes.encoding.capnp.CapnpMapper;
import net.nosial.socialbox.classes.encoding.capnp.CapnpSchema;
import net.nosial.socialbox.classes.encoding.capnp.CapnpStruct;
import net.nosial.socialbox.classes.encoding.capnp.FieldSchema;
import net.nosial.socialbox.classes.encoding.capnp.StructSchema;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.CodedEnumInterface;
import org.capnproto.AnyPointer;
import org.capnproto.MessageBuilder;
import org.capnproto.StructList;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

public final class RpcState<C>
{
    private static final System.Logger LOG = System.getLogger(RpcState.class.getName());

    private final Target<C> bootstrap;
    private final Limits limits;
    private final Runnable wake;
    private final Map<Integer, Question> questions = new HashMap<>();
    private final Map<Integer, Answer> answers = new HashMap<>();
    // The errors of the last calls that failed, so a call pipelined on one fails with that error as Cap'n Proto says, not as unknown
    private final Map<Integer, Throwable> broken = new LinkedHashMap<>()
    {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Throwable> eldest)
        {
            return this.size() > 64;
        }
    };
    private final Map<Integer, Export<C>> exports = new HashMap<>();
    private final Map<Target<C>, Integer> exportIds = new IdentityHashMap<>();
    private final Map<Integer, Integer> imports = new HashMap<>();
    private final ArrayDeque<Reply> replies = new ArrayDeque<>();
    private volatile long maxEnvelopeBytes = (long) ServerProperty.MAX_FRAME_SIZE.getMaximum() - ServerProperty.MAX_FRAME_SIZE.getMaximum() / 16;
    private final ArrayDeque<Outgoing> calls = new ArrayDeque<>();
    private final List<Runnable> failedWrites = new ArrayList<>(0);
    private int nextQuestion;
    private int nextExport;
    private int envelopes;
    private boolean aborted;

    /**
     * Creates a side of a session's RPC.
     *
     * @param bootstrap What a Bootstrap message is answered with, or null if this side offers nothing.
     * @param limits The limits on what the peer may hold.
     * @param wake Called, outside the lock, when a message is queued outside {@link #receive}, so the owner can send it.
     */
    public RpcState(Target<C> bootstrap, Limits limits, Runnable wake)
    {
        this.bootstrap = bootstrap;
        this.limits = limits;
        this.wake = wake == null ? () -> {} : wake;
    }

    /**
     * Something that answers calls.
     *
     * @param <C> The call context.
     */
    @FunctionalInterface
    public interface Target<C>
    {
        /**
         * Answers a call.
         *
         * @param interfaceId The interface called.
         * @param methodId The method's ordinal.
         * @param call The call.
         * @return The results.
         * @throws SocialboxException If the call fails.
         */
        Results call(long interfaceId, int methodId, Call<C> call);
    }

    /**
     * A received call.
     *
     * @param context The context.
     * @param params The parameters' content.
     * @param capTable The import ids of the capabilities in the parameters, by table index.
     * @param retained The table indexes the target keeps; the rest are released when the call returns.
     * @param <C> The context.
     */
    public record Call<C>(C context, AnyPointer.Reader params, List<Integer> capTable, List<Integer> retained)
    {
        /**
         * Keeps a capability of the parameters beyond the call.
         *
         * @param index The capability table index.
         * @return The capability.
         * @throws SocialboxException If the index is not in the table.
         */
        public Ref.Import retain(int index)
        {
            if(index < 0 || index >= this.capTable.size())
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "No such capability");
            }

            this.retained.add(index);
            return new Ref.Import(this.capTable.get(index));
        }
    }

    @FunctionalInterface
    public interface Writer<C>
    {
        void write(AnyPointer.Builder content, CapTable<C> caps);
    }

    @FunctionalInterface
    public interface CapTable<C>
    {
        /**
         * Exports a capability in the payload.
         *
         * @param target The capability.
         * @return Its index in the table.
         */
        int add(Target<C> target);
    }

    public interface Results
    {
        <C> void write(AnyPointer.Builder content, CapTable<C> caps);

        /**
         * Returns about how many bytes the results take when written, so envelopes are packed within the frame
         * limit. Results that do not know report 0.
         *
         * @return The size in bytes.
         */
        default long size()
        {
            return 0;
        }

        /**
         * Returns the capability at a pointer path of the results, for calls pipelined on them.
         *
         * @param path The pointer field indexes.
         * @return The capability, or null if there is none there.
         */
        default Target<?> pipeline(short[] path)
        {
            return null;
        }

        /**
         * Results written by a function that exports no capability.
         *
         * @param writer The writer.
         * @return The results.
         */
        static Results of(Consumer<AnyPointer.Builder> writer)
        {
            return new Results()
            {
                @Override
                public <C> void write(AnyPointer.Builder content, CapTable<C> caps)
                {
                    writer.accept(content);
                }
            };
        }

        /**
         * Results the target finishes later, from another thread; the call's Return waits for them.
         *
         * @return The results to complete.
         */
        static Deferred deferred()
        {
            return new Deferred();
        }

        /**
         * Results that are one capability, as {@code CapResult}.
         *
         * @param target The capability.
         * @return The results.
         */
        static Results capability(Target<?> target)
        {
            return new Results()
            {
                @Override
                @SuppressWarnings("unchecked")
                public <C> void write(AnyPointer.Builder content, CapTable<C> caps)
                {
                    content.initAs(Schema.CAP_RESULT.factory()).setCapability(Schema.CAP_RESULT_CAP,
                            caps.add((Target<C>) target));
                }

                @Override
                public Target<?> pipeline(short[] path)
                {
                    return path.length == 1 && path[0] == 0 ? target : null;
                }
            };
        }
    }

    /**
     * Results completed later. Calls pipelined on them wait.
     */
    public static final class Deferred implements Results
    {
        private final CompletableFuture<Results> future = new CompletableFuture<>();

        /**
         * Completes the call.
         *
         * @param results The results.
         */
        public void complete(Results results)
        {
            this.future.complete(results);
        }

        /**
         * Fails the call.
         *
         * @param error The error.
         */
        public void fail(Throwable error)
        {
            this.future.completeExceptionally(error);
        }

        @Override
        public <C> void write(AnyPointer.Builder content, CapTable<C> caps)
        {
            throw new IllegalStateException("Deferred results are written once complete");
        }
    }

    /**
     * A capability of the peer to call: an import, or a capability still to come in the results of a question.
     */
    public sealed interface Ref
    {
        record Import(int id) implements Ref
        {
        }

        record Promise(int questionId, short[] path) implements Ref
        {
        }
    }

    /**
     * A call sent and not yet answered.
     *
     * @param questionId The question id.
     * @param result Completes with the call's return.
     */
    public record Pending(int questionId, CompletableFuture<Returned> result)
    {
        /**
         * Returns the capability the results will hold at a pointer path, to call before they arrive.
         *
         * @param path The pointer field indexes.
         * @return The capability.
         */
        public Ref pipeline(int... path)
        {
            short[] ops = new short[path.length];
            for(int i = 0; i < path.length; i++)
            {
                ops[i] = (short) path[i];
            }

            return new Ref.Promise(this.questionId, ops);
        }
    }

    /**
     * The results of a call this side made.
     *
     * @param content The results' content.
     * @param caps The capabilities the results hold, imported, by table index.
     */
    public record Returned(AnyPointer.Reader content, List<Ref.Import> caps)
    {
        /**
         * Returns the capability of a {@code CapResult}.
         *
         * @return The capability.
         * @throws SocialboxException If the results hold none.
         */
        public Ref.Import capability()
        {
            int index = this.content.getAs(Schema.CAP_RESULT.factory()).getCapability(Schema.CAP_RESULT_CAP);
            if(index < 0 || index >= this.caps.size())
            {
                throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "The results hold no capability");
            }

            return this.caps.get(index);
        }
    }

    /**
     * How much one side lets the other hold.
     *
     * @param maxMessages Messages one envelope may carry.
     * @param maxAnswers Calls of the peer running or holding capabilities at once.
     * @param maxQuestions Calls of this side waiting for their return at once.
     * @param maxImports Capabilities of the peer this side may hold.
     * @param maxExports Capabilities this side may export.
     * @param maxOutbox Messages waiting to be sent before new calls are refused.
     */
    public record Limits(int maxMessages, int maxAnswers, int maxQuestions, int maxImports, int maxExports, int maxOutbox)
    {
        public static final Limits DEFAULT = new Limits((int) ProtocolConstant.MAX_MESSAGES.getValue(), 64, 256, 64, 64,
                1024);
    }

    public static final class AbortException extends RuntimeException
    {
        public AbortException(String message)
        {
            super(message);
        }
    }

    private static final class Question
    {
        private final CompletableFuture<Returned> result = new CompletableFuture<>();
        private final boolean held;
        private List<Integer> sentCaps = List.of();
        // The envelope it went out in, 0 until it is sent
        private int envelope;

        private Question(boolean held)
        {
            this.held = held;
        }
    }

    private static final class Answer
    {
        private final CompletableFuture<Results> results = new CompletableFuture<>();
        private List<Integer> resultExports = List.of();
    }

    private static final class Export<C>
    {
        private final Target<C> target;
        private int references;

        private Export(Target<C> target)
        {
            this.target = target;
        }
    }

    /**
     * Reads the body of an envelope, a packed {@code Messages}.
     *
     * @param body The packed bytes.
     * @param maxBytes The largest unpacked size accepted.
     * @return The messages.
     * @throws IllegalArgumentException If the body is malformed or too large.
     */
    public static CapnpStruct.Reader readMessages(byte[] body, int maxBytes)
    {
        return Capnp.unpack(body, maxBytes).getRoot(Schema.MESSAGES.factory());
    }

    /**
     * Handles the messages of one envelope. Calls run here, in order, on the calling thread.
     *
     * @param messages The envelope's {@code Messages}, see {@link #readMessages}.
     * @param context The context calls run with.
     * @throws AbortException If the peer broke the protocol; the state is then aborted.
     */
    public void receive(CapnpStruct.Reader messages, C context)
    {
        List<CapnpStruct.Reader> list = list(messages);
        if(list.size() > this.limits.maxMessages())
        {
            throw this.abort("Too many messages in one envelope");
        }

        for(CapnpStruct.Reader message : list)
        {
            synchronized(this)
            {
                if(this.aborted)
                {
                    throw new AbortException("The session's RPC was aborted");
                }
            }

            int which = message.which();
            if(which == Schema.MESSAGE_CALL.discriminant())
            {
                this.handleCall(message.getStruct(Schema.MESSAGE_CALL), context);
            }
            else if(which == Schema.MESSAGE_RETURN.discriminant())
            {
                this.handleReturn(message.getStruct(Schema.MESSAGE_RETURN));
            }
            else if(which == Schema.MESSAGE_FINISH.discriminant())
            {
                this.handleFinish(message.getStruct(Schema.MESSAGE_FINISH));
            }
            else if(which == Schema.MESSAGE_RELEASE.discriminant())
            {
                this.handleRelease(message.getStruct(Schema.MESSAGE_RELEASE));
            }
            else if(which == Schema.MESSAGE_BOOTSTRAP.discriminant())
            {
                this.handleBootstrap(message.getStruct(Schema.MESSAGE_BOOTSTRAP));
            }
            else if(which == Schema.MESSAGE_ABORT.discriminant())
            {
                this.handleAbort(message.getStruct(Schema.MESSAGE_ABORT));
            }
            else if(which == Schema.MESSAGE_UNIMPLEMENTED.discriminant())
            {
                this.handleUnimplemented(message.getStruct(Schema.MESSAGE_UNIMPLEMENTED));
            }
            else
            {
                this.enqueue(builder -> builder.setStruct(Schema.MESSAGE_UNIMPLEMENTED, message));
            }
        }
    }

    /**
     * Handles an incoming bootstrap request by resolving the bootstrap capability for the requested
     * question and enqueueing either the bootstrap result or an exception response when no bootstrap
     * target is available.
     *
     * @param bootstrap the bootstrap request message containing the question identifier used to correlate the response
     */
    private void handleBootstrap(CapnpStruct.Reader bootstrap)
    {
        int questionId = (int) bootstrap.getLong(Schema.BOOTSTRAP_QUESTION_ID);
        if(this.bootstrap == null)
        {
            this.enqueue(this.exceptionReturn(questionId, new SocialboxException(StandardError.RPC_METHOD_NOT_FOUND,
                    "Nothing to bootstrap")));
            return;
        }

        Answer answer = this.newAnswer(questionId);
        if(answer == null)
        {
            return;
        }

        Target<C> session = this.bootstrap;
        Results results = new Results()
        {
            @Override
            @SuppressWarnings("unchecked")
            public <X> void write(AnyPointer.Builder content, CapTable<X> caps)
            {
                // A bootstrap's results are the capability itself, not a struct holding it
                Capabilities.set(content, caps.add((Target<X>) session));
            }

            @Override
            public Target<?> pipeline(short[] path)
            {
                return path.length == 0 ? session : null;
            }
        };

        answer.results.complete(results);
        this.enqueue(this.resultsReturn(questionId, answer, results, true), results.size());
    }

    /**
     * Handles an incoming call message by validating that results are returned to the caller, importing
     * parameter capabilities, creating an answer for the requested question, resolving the target, and
     * invoking the requested interface method.
     *
     * If the call is malformed, the question cannot be registered, or target invocation fails, an
     * exception return is enqueued and imported capabilities are released as appropriate. For successful
     * calls, either immediate results are returned or deferred results are completed asynchronously and
     * sent once available. Parameter capabilities are released unless retained by the received call.
     *
     * @param call the Cap'n Proto call message containing the question id, target, interface id,
     * method id, parameters, and result routing information
     * @param context the connection or dispatch context to associate with the received call
     */
    private void handleCall(CapnpStruct.Reader call, C context)
    {
        int questionId = (int) call.getLong(Schema.CALL_QUESTION_ID);
        CapnpStruct.Reader sendResultsTo = call.getGroup(Schema.CALL_SEND_RESULTS_TO);
        if(sendResultsTo.which() != Schema.SEND_RESULTS_TO_CALLER.discriminant())
        {
            this.enqueue(this.exceptionReturn(questionId, new SocialboxException(StandardError.RPC_BAD_REQUEST, "Results go to the caller only")));
            return;
        }

        CapnpStruct.Reader params = call.getStruct(Schema.CALL_PARAMS);
        List<Integer> capTable = this.importAll(params);
        Answer answer = this.newAnswer(questionId);
        if(answer == null)
        {
            this.releaseImports(capTable);
            return;
        }

        AnyPointer.Reader content = params == null ? null : params.getAnyPointer(Schema.PAYLOAD_CONTENT);
        Call<C> received = new Call<>(context, content, capTable, new ArrayList<>());
        Results results;
        try
        {
            Target<C> target = this.resolve(call.getStruct(Schema.CALL_TARGET));
            results = target.call(call.getLong(Schema.CALL_INTERFACE_ID), (int) call.getLong(Schema.CALL_METHOD_ID),
                    received);
        }
        catch(RuntimeException e)
        {
            synchronized(this)
            {
                this.answers.remove(questionId);
                this.broken.put(questionId, e);
            }

            answer.results.completeExceptionally(e);
            this.releaseImports(capTable);
            this.enqueue(this.exceptionReturn(questionId, e));
            return;
        }

        boolean releaseParamCaps = received.retained().isEmpty();
        if(!releaseParamCaps)
        {
            // Release what the target did not keep; Return's releaseParamCaps stays false for what it did
            List<Integer> dropped = new ArrayList<>();
            for(int i = 0; i < capTable.size(); i++)
            {
                if(!received.retained().contains(i))
                {
                    dropped.add(capTable.get(i));
                }
            }

            this.releaseImports(dropped);
            for(int id : dropped)
            {
                this.enqueue(builder -> writeRelease(builder, id, 1));
            }
        }
        else
        {
            this.releaseImports(capTable);
        }

        if(results instanceof Deferred deferred)
        {
            deferred.future.whenComplete((done, error) ->
            {
                if(error != null)
                {
                    synchronized(this)
                    {
                        this.answers.remove(questionId);
                        this.broken.put(questionId, error);
                    }

                    answer.results.completeExceptionally(error);
                    this.enqueue(this.exceptionReturn(questionId, error));
                    return;
                }

                answer.results.complete(done);
                this.enqueue(this.resultsReturn(questionId, answer, done, releaseParamCaps), done.size());
            });
            return;
        }

        answer.results.complete(results);
        this.enqueue(this.resultsReturn(questionId, answer, results, releaseParamCaps), results.size());
    }

    /**
     * Handles a return message received for a previously issued question.
     * <p>
     * Resolves the matching pending question with returned content and imported
     * capabilities, or completes it exceptionally when the return contains an
     * exception, cancellation, or unsupported variant. If the question is no longer
     * pending, sends a finish message when required so the peer can release the
     * associated answer. Also releases parameter capabilities when instructed by
     * the return message.
     *
     * @param message the return message containing the answer identifier, return variant, payload, capability-release flags, and finish requirements
     */
    private void handleReturn(CapnpStruct.Reader message)
    {
        int questionId = (int) message.getLong(Schema.RETURN_ANSWER_ID);
        int which = message.which();
        Question question;
        synchronized(this)
        {
            question = this.questions.remove(questionId);
        }

        if(question == null)
        {
            if(which == Schema.RETURN_RESULTS.discriminant() && !message.getBool(Schema.RETURN_NO_FINISH_NEEDED))
            {
                // A call given up on; the peer still holds its answer until told to drop it
                this.enqueueCall(builder -> writeFinish(builder, questionId, true));
            }

            return;
        }

        if(message.getBool(Schema.RETURN_RELEASE_PARAM_CAPS))
        {
            this.releaseExports(question.sentCaps);
        }

        if(which == Schema.RETURN_RESULTS.discriminant())
        {
            CapnpStruct.Reader payload = message.getStruct(Schema.RETURN_RESULTS);
            List<Integer> ids = this.importAll(payload);
            List<Ref.Import> caps = new ArrayList<>(ids.size());
            for(int id : ids)
            {
                caps.add(new Ref.Import(id));
            }

            AnyPointer.Reader content = payload == null ? null : payload.getAnyPointer(Schema.PAYLOAD_CONTENT);
            question.result.complete(new Returned(content, caps));
            if(!message.getBool(Schema.RETURN_NO_FINISH_NEEDED) && !question.held)
            {
                // The results' capabilities are kept as imports, so the callee must not release them. Queued
                // behind this side's calls, so calls already pipelined on the answer reach the peer before it
                this.enqueueCall(builder -> writeFinish(builder, questionId, false));
            }
        }
        else if(which == Schema.RETURN_EXCEPTION.discriminant())
        {
            question.result.completeExceptionally(toSocialboxException(message.getStruct(Schema.RETURN_EXCEPTION)));
        }
        else if(which == Schema.RETURN_CANCELED.discriminant())
        {
            question.result.completeExceptionally(new SocialboxException(StandardError.SERVER_UNAVAILABLE,
                    "The call was canceled"));
        }
        else
        {
            question.result.completeExceptionally(this.abort("Unsupported return"));
        }
    }

    private void handleFinish(CapnpStruct.Reader finish)
    {
        Answer answer;
        synchronized(this)
        {
            answer = this.answers.remove((int) finish.getLong(Schema.FINISH_QUESTION_ID));
        }

        if(answer != null && finish.getBool(Schema.FINISH_RELEASE_RESULT_CAPS))
        {
            this.releaseExports(answer.resultExports);
        }
    }

    private void handleRelease(CapnpStruct.Reader release)
    {
        int id = (int) release.getLong(Schema.RELEASE_ID);
        synchronized(this)
        {
            Export<C> export = this.exports.get(id);
            if(export == null)
            {
                return;
            }

            export.references -= (int) release.getLong(Schema.RELEASE_REFERENCE_COUNT);
            if(export.references <= 0)
            {
                this.exports.remove(id);
                this.exportIds.remove(export.target);
            }
        }
    }

    private void handleAbort(CapnpStruct.Reader reason)
    {
        this.fail(toSocialboxException(reason));
        String text = reason == null ? null : reason.getText(Schema.EXCEPTION_REASON);
        throw new AbortException("The peer aborted: " + (text == null ? "" : text));
    }

    private void handleUnimplemented(CapnpStruct.Reader message)
    {
        // Only a call of ours can come back unimplemented in a way that matters
        if(message != null && message.which() == Schema.MESSAGE_CALL.discriminant())
        {
            Question question;
            synchronized(this)
            {
                question = this.questions.remove((int) message.getStruct(Schema.MESSAGE_CALL)
                        .getLong(Schema.CALL_QUESTION_ID));
            }

            if(question != null)
            {
                question.result.completeExceptionally(new SocialboxException(StandardError.RPC_METHOD_NOT_FOUND,
                        "The peer does not implement the call"));
            }
        }
    }

    /**
     * Calls a capability of the peer. The call is queued; the owner sends it with the next {@link #flush}.
     *
     * @param target The capability.
     * @param interfaceId The interface.
     * @param methodId The method's ordinal.
     * @param params Writes the parameters.
     * @return The pending call.
     * @throws SocialboxException If too many calls are waiting already.
     */
    public Pending call(Ref target, long interfaceId, int methodId, Writer<C> params)
    {
        return this.call(target, interfaceId, methodId, params, false);
    }

    /**
     * Calls a capability of the peer, optionally never finishing the question. A held question's answer stays with
     * the peer for as long as the state lives, so the capabilities its results hold can be called by promise
     * ({@link Pending#pipeline}) at any time, with no race against a Finish. Meant for the few long-lived capabilities
     * of a session.
     *
     * @param target The capability.
     * @param interfaceId The interface.
     * @param methodId The method's ordinal.
     * @param params Writes the parameters.
     * @param held Whether the question is never finished.
     * @return The pending call.
     * @throws SocialboxException If too many calls are waiting already.
     */
    public Pending call(Ref target, long interfaceId, int methodId, Writer<C> params, boolean held)
    {
        Question question = new Question(held);
        int questionId;
        synchronized(this)
        {
            if(this.aborted)
            {
                throw new SocialboxException(StandardError.SESSION_NOT_FOUND, "The session's RPC was aborted");
            }

            if(this.questions.size() >= this.limits.maxQuestions() || this.calls.size() >= this.limits.maxOutbox())
            {
                throw new SocialboxException(StandardError.TOO_MANY_REQUESTS, "Too many calls waiting");
            }

            questionId = this.nextQuestion++;
            this.questions.put(questionId, question);
            this.calls.add(new Outgoing(target instanceof Ref.Promise promise ? promise.questionId() : -1, builder ->
            {
                question.envelope = this.envelopes;
                CapnpStruct.Builder call = builder.initStruct(Schema.MESSAGE_CALL);
                call.setLong(Schema.CALL_QUESTION_ID, questionId);
                call.setLong(Schema.CALL_INTERFACE_ID, interfaceId);
                call.setLong(Schema.CALL_METHOD_ID, methodId);
                writeTarget(call.initStruct(Schema.CALL_TARGET), target);
                try
                {
                    question.sentCaps = this.writePayload(call.initStruct(Schema.CALL_PARAMS), params);
                }
                catch(RuntimeException e)
                {
                    // Parameters that cannot be written fail this call alone. Its place in the envelope becomes a
                    // Finish of a question the peer never saw, which it ignores
                    this.questions.remove(questionId);
                    this.failedWrites.add(() -> question.result.completeExceptionally(e));
                    writeFinish(builder, questionId, true);
                }
            }));
        }

        this.wake.run();
        return new Pending(questionId, question.result);
    }

    /**
     * Asks the peer for its bootstrap capability.
     *
     * @return The pending bootstrap, whose results are the capability itself (path {@code []}). It is held, see
     * {@link #call(Ref, long, int, Writer, boolean)}.
     */
    public Pending bootstrap()
    {
        Question question = new Question(true);
        int questionId;
        synchronized(this)
        {
            questionId = this.nextQuestion++;
            this.questions.put(questionId, question);
            this.calls.add(new Outgoing(-1, builder ->
            {
                question.envelope = this.envelopes;
                builder.initStruct(Schema.MESSAGE_BOOTSTRAP).setLong(Schema.BOOTSTRAP_QUESTION_ID, questionId);
            }));
        }

        this.wake.run();
        return new Pending(questionId, question.result);
    }

    /**
     * Gives up a capability of the peer.
     *
     * @param ref The capability.
     */
    public void release(Ref.Import ref)
    {
        synchronized(this)
        {
            Integer references = this.imports.remove(ref.id());
            if(references == null)
            {
                return;
            }

            this.replies.add(new Reply(builder -> writeRelease(builder, ref.id(), references), 0));
        }

        this.wake.run();
    }

    /**
     * Gives up waiting for a call, failing it. A Return that arrives for it later is ignored.
     *
     * @param pending The call.
     * @param error The error.
     */
    public void cancel(Pending pending, Throwable error)
    {
        Question question;
        synchronized(this)
        {
            question = this.questions.remove(pending.questionId());
        }

        if(question != null)
        {
            question.result.completeExceptionally(error);
        }
    }

    /**
     * Returns how many of this side's calls wait for their return.
     *
     * @return The count.
     */
    public synchronized int pendingCalls()
    {
        return this.questions.size();
    }

    /**
     * Returns whether messages wait to be sent.
     *
     * @return True if they do.
     */
    public synchronized boolean hasOutbox()
    {
        return !this.replies.isEmpty() || !this.calls.isEmpty();
    }

    /**
     * Takes up to the envelope limit of waiting messages as the body of one envelope.
     *
     * @return The packed {@code Messages}, or null if none wait.
     */
    public byte[] flush()
    {
        byte[] packed;
        List<Runnable> failed;
        synchronized(this)
        {
            if(this.replies.isEmpty() && this.calls.isEmpty())
            {
                return null;
            }

            this.envelopes++;
            int count = this.withinBytes(Math.min(this.replies.size() + this.sendableCalls(), this.limits.maxMessages()));
            if(count == 0)
            {
                return null;
            }

            MessageBuilder message = new MessageBuilder();
            StructList.Builder<CapnpStruct.Builder> list = message.initRoot(Schema.MESSAGES.factory())
                    .initList(Schema.MESSAGES_LIST, count);
            for(int i = 0; i < count; i++)
            {
                (this.replies.isEmpty() ? this.calls.poll().write() : this.replies.poll().write()).accept(list.get(i));
            }

            packed = Capnp.pack(message);
            failed = this.failedWrites.isEmpty() ? List.of() : new ArrayList<>(this.failedWrites);
            this.failedWrites.clear();
        }

        // Failed calls complete outside the lock, since what waits on them may call back into this state
        failed.forEach(Runnable::run);
        return packed;
    }

    /**
     * Returns what the first waiting call waits for before it may be sent: the answer to the question it pipelines on,
     * when that question went out in an earlier envelope. The peer may handle envelopes in any order, so a call never
     * leaves in a later envelope than its target's question until that question is answered.
     *
     * @return The question's result, or null if the first waiting call may be sent (or none waits).
     */
    public synchronized CompletableFuture<Returned> blocker()
    {
        Outgoing first = this.calls.peek();
        return first == null ? null : this.waitingOn(first);
    }

    /**
     * Counts the waiting calls that may go in the envelope being built, up to the first that must wait. Runs under the
     * lock.
     */
    private int sendableCalls()
    {
        int count = 0;
        for(Outgoing call : this.calls)
        {
            if(this.waitingOn(call) != null)
            {
                break;
            }

            count++;
        }

        return count;
    }

    /**
     * Returns the unanswered question a call pipelines on, if it went out in an envelope before the one being built.
     * Runs under the lock.
     */
    private CompletableFuture<Returned> waitingOn(Outgoing call)
    {
        Question target = call.after() < 0 ? null : this.questions.get(call.after());
        if(target == null || target.envelope == 0 || target.envelope == this.envelopes || target.result.isDone())
        {
            return null;
        }

        return target.result;
    }

    /**
     * A message of this side's own, with the question whose answer it pipelines on (-1 for none).
     */
    private record Outgoing(int after, Consumer<CapnpStruct.Builder> write)
    {
    }

    /**
     * A message waiting to be sent, with about how many bytes it takes.
     */
    private record Reply(Consumer<CapnpStruct.Builder> write, long size)
    {
    }

    /**
     * Sets the most bytes the messages of one envelope may take, so no envelope passes the peer's frame limit.
     *
     * @param maxEnvelopeBytes The budget in bytes.
     */
    public void setMaxEnvelopeBytes(long maxEnvelopeBytes)
    {
        this.maxEnvelopeBytes = maxEnvelopeBytes;
    }

    /**
     * Returns how many of the next messages fit in one envelope's byte budget, at least one. Replies go first and
     * know their size; calls are small, since each method bounds its parameters.
     */
    private int withinBytes(int count)
    {
        long total = 0;
        int index = 0;
        for(Reply reply : this.replies)
        {
            if(index >= count)
            {
                break;
            }

            total += reply.size();
            if(index > 0 && total > this.maxEnvelopeBytes)
            {
                return index;
            }

            index++;
        }

        return count;
    }

    /**
     * Fails every waiting call and drops every capability, as when the session ends.
     *
     * @param reason Why.
     */
    public void fail(SocialboxException reason)
    {
        List<Question> failed;
        synchronized(this)
        {
            this.aborted = true;
            failed = new ArrayList<>(this.questions.values());
            this.questions.clear();
            this.answers.clear();
            this.exports.clear();
            this.exportIds.clear();
            this.imports.clear();
            this.replies.clear();
            this.calls.clear();
        }

        for(Question question : failed)
        {
            question.result.completeExceptionally(reason);
        }
    }

    /**
     * Returns whether the state was aborted and must be replaced.
     *
     * @return True if aborted.
     */
    public synchronized boolean isAborted()
    {
        return this.aborted;
    }

    /**
     * Aborts the current operation with the specified reason.
     *
     * @param reason the reason for aborting the operation
     * @return an exception representing the aborted operation
     */
    private AbortException abort(String reason)
    {
        this.fail(new SocialboxException(StandardError.RPC_BAD_REQUEST, reason));
        return new AbortException(reason);
    }

    /**
     * Enqueues a message builder action with the default priority.
     *
     * @param message the consumer that populates or modifies the message builder before it is enqueued
     */
    private void enqueue(Consumer<CapnpStruct.Builder> message)
    {
        this.enqueue(message, 0);
    }

    /**
     * Enqueues a reply message for later processing if this instance has not been
     * aborted, then signals the waiting processor.
     *
     * @param message the reply message writer to enqueue
     * @param size the expected size of the reply message
     */
    private void enqueue(Consumer<CapnpStruct.Builder> message, long size)
    {
        synchronized(this)
        {
            if(!this.aborted)
            {
                this.replies.add(new Reply(message, size));
            }
        }

        this.wake.run();
    }

    /**
     * Enqueues an outgoing call message if this instance has not been aborted, then
     * signals the dispatcher to wake and process pending work.
     *
     * @param message the message builder consumer used to populate the outgoing call
     */
    private void enqueueCall(Consumer<CapnpStruct.Builder> message)
    {
        synchronized(this)
        {
            if(!this.aborted)
            {
                this.calls.add(new Outgoing(-1, message));
            }
        }

        this.wake.run();
    }

    /**
     * Creates and registers a new answer placeholder for the specified question identifier.
     * If the identifier is already associated with a held answer, aborts processing.
     * If the maximum number of in-flight answers has been reached, queues a too-many-requests
     * reply and returns null.
     *
     * @param questionId the identifier of the question for which to create an answer
     * @return the newly registered answer, or null if the in-flight answer limit has been reached
     */
    private Answer newAnswer(int questionId)
    {
        synchronized(this)
        {
            if(this.answers.containsKey(questionId))
            {
                throw this.abort("Question id reused while its answer is held");
            }

            if(this.answers.size() >= this.limits.maxAnswers())
            {
                SocialboxException busy = new SocialboxException(StandardError.TOO_MANY_REQUESTS, "Too many calls in flight");
                this.replies.add(new Reply(this.exceptionReturn(questionId, busy), 0));
                return null;
            }

            this.broken.remove(questionId);
            Answer answer = new Answer();
            this.answers.put(questionId, answer);
            return answer;
        }
    }

    /**
     * Resolves the capability target described by the given Cap'n Proto target reader.
     *
     * The target may refer to an imported capability or to a promised answer with an
     * optional pipeline transform path. Promised-answer targets wait for the referenced
     * answer results before resolving the requested pipelined capability.
     *
     * @param target the serialized target descriptor to resolve
     * @return the resolved capability target
     * @throws SocialboxException if the target is missing, unsupported, unknown, has an
     *         invalid or too-long pipeline path, refers to a failed promised answer, or
     *         resolution is interrupted
     */
    private Target<C> resolve(CapnpStruct.Reader target)
    {
        if(target == null)
        {
            throw this.abort("Call without a target");
        }

        int which = target.which();
        if(which == Schema.TARGET_IMPORTED_CAP.discriminant())
        {
            synchronized(this)
            {
                Export<C> export = this.exports.get((int) target.getLong(Schema.TARGET_IMPORTED_CAP));
                if(export == null)
                {
                    throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "Unknown capability");
                }

                return export.target;
            }
        }

        if(which != Schema.TARGET_PROMISED_ANSWER.discriminant())
        {
            throw this.abort("Unsupported call target");
        }

        CapnpStruct.Reader promised = target.getStruct(Schema.TARGET_PROMISED_ANSWER);
        List<CapnpStruct.Reader> ops = promised == null ? List.of() : list(promised, Schema.PROMISED_TRANSFORM);
        if(ops.size() > 4)
        {
            throw this.abort("Pipeline path too long");
        }

        short[] path = new short[ops.size()];
        int n = 0;
        for(CapnpStruct.Reader op : ops)
        {
            if(op.has(Schema.OP_GET_POINTER_FIELD))
            {
                path[n++] = (short) op.getLong(Schema.OP_GET_POINTER_FIELD);
            }
        }

        Answer answer;
        Throwable failed;
        synchronized(this)
        {
            int questionId = promised == null ? -1 : (int) promised.getLong(Schema.PROMISED_QUESTION_ID);
            answer = promised == null ? null : this.answers.get(questionId);
            failed = answer == null ? this.broken.get(questionId) : null;
        }

        if(failed != null)
        {
            Throwable cause = failed instanceof java.util.concurrent.CompletionException && failed.getCause() != null ? failed.getCause() : failed;
            throw cause instanceof RuntimeException runtime ? runtime : new SocialboxException(StandardError.RPC_BAD_REQUEST, "The call this one follows failed");
        }

        if(answer == null)
        {
            throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "Unknown answer");
        }

        try
        {
            // A pipelined call may arrive while the call it follows runs on another thread
            Results results = answer.results.get();
            @SuppressWarnings("unchecked")
            Target<C> resolved = (Target<C>) results.pipeline(Arrays.copyOf(path, n));
            if(resolved == null)
            {
                throw new SocialboxException(StandardError.RPC_BAD_REQUEST, "No capability at that path");
            }

            return resolved;
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new SocialboxException(StandardError.SERVER_UNAVAILABLE, "Interrupted");
        }
        catch(ExecutionException e)
        {
            throw e.getCause() instanceof RuntimeException runtime ? runtime : new SocialboxException(StandardError.RPC_BAD_REQUEST, "The call this one follows failed");
        }
    }

    /**
     * Imports all sender-hosted capability descriptors from the payload capability table and
     * records a reference for each imported capability.
     *
     * If the payload is null or does not contain a capability table, an empty list is returned.
     * Each descriptor must contain a sender-hosted capability id. Unsupported descriptor types
     * cause the current operation to abort. Importing a new capability beyond the configured
     * import limit also causes the current operation to abort.
     *
     * @param payload the payload reader containing the capability table to import, or null
     * @return the list of imported sender-hosted capability ids, in descriptor order
     */
    private List<Integer> importAll(CapnpStruct.Reader payload)
    {
        if(payload == null || !payload.has(Schema.PAYLOAD_CAP_TABLE))
        {
            return List.of();
        }

        List<Integer> ids = new ArrayList<>();
        synchronized(this)
        {
            for(CapnpStruct.Reader descriptor : list(payload, Schema.PAYLOAD_CAP_TABLE))
            {
                if(!descriptor.has(Schema.DESCRIPTOR_SENDER_HOSTED))
                {
                    // Socialbox peers export only hosted capabilities; promises and third parties are not used
                    throw this.abort("Unsupported capability descriptor");
                }

                int id = (int) descriptor.getLong(Schema.DESCRIPTOR_SENDER_HOSTED);
                if(!this.imports.containsKey(id) && this.imports.size() >= this.limits.maxImports())
                {
                    throw this.abort("Too many capabilities");
                }

                this.imports.merge(id, 1, Integer::sum);
                ids.add(id);
            }
        }

        return ids;
    }

    /**
     * Releases previously retained import references for the specified identifiers.
     * Each identifier has its associated reference count decremented, and the entry
     * is removed when its count reaches zero.
     *
     * @param ids the import identifiers whose reference counts should be released
     */
    private void releaseImports(List<Integer> ids)
    {
        synchronized(this)
        {
            for(int id : ids)
            {
                this.imports.computeIfPresent(id, (key, count) -> count <= 1 ? null : count - 1);
            }
        }
    }

    /**
     * Releases references for the exports associated with the specified identifiers.
     * For each identifier, decrements the corresponding export reference count and
     * removes the export and its target mapping when the reference count reaches zero.
     *
     * @param ids the identifiers of the exports to release
     */
    private void releaseExports(List<Integer> ids)
    {
        synchronized(this)
        {
            for(int id : ids)
            {
                Export<C> export = this.exports.get(id);
                if(export != null && --export.references <= 0)
                {
                    this.exports.remove(id);
                    this.exportIds.remove(export.target);
                }
            }
        }
    }

    /**
     * Writes the payload content using the supplied writer and records any capabilities exported
     * during the write operation.
     *
     * The method assigns export identifiers to newly encountered targets, increments reference
     * counts for exported capabilities, writes the payload capability table when needed, and returns
     * the list of export identifiers referenced by the payload.
     *
     * @param payload the payload builder to write content and capability table data into
     * @param writer the writer used to serialize payload content and report referenced capabilities
     * @return the list of export identifiers referenced by the written payload
     */
    private List<Integer> writePayload(CapnpStruct.Builder payload, Writer<C> writer)
    {
        List<Integer> exported = new ArrayList<>();
        writer.write(payload.getAnyPointer(Schema.PAYLOAD_CONTENT), target ->
        {
            Integer id = this.exportIds.get(target);
            if(id == null)
            {
                if(this.exports.size() >= this.limits.maxExports())
                {
                    throw new IllegalStateException("Too many exported capabilities");
                }

                id = this.nextExport++;
                this.exports.put(id, new Export<>(target));
                this.exportIds.put(target, id);
            }

            this.exports.get(id).references++;
            exported.add(id);
            return exported.size() - 1;
        });

        if(!exported.isEmpty())
        {
            StructList.Builder<CapnpStruct.Builder> table = payload.initList(Schema.PAYLOAD_CAP_TABLE, exported.size());
            for(int i = 0; i < exported.size(); i++)
            {
                table.get(i).setLong(Schema.DESCRIPTOR_SENDER_HOSTED, exported.get(i));
            }
        }

        return exported;
    }

    /**
     * Creates a return-message writer for the results of a completed question.
     *
     * @param questionId the identifier of the question whose results are being returned
     * @param answer the tracked answer state to update with exported result capabilities when a finish is required
     * @param results the results payload to write into the return message
     * @param releaseParamCaps whether parameter capabilities associated with the question should be released
     * @return a consumer that writes the return message into the provided Cap'n Proto struct builder
     */
    private Consumer<CapnpStruct.Builder> resultsReturn(int questionId, Answer answer, Results results, boolean releaseParamCaps)
    {
        return builder ->
        {
            CapnpStruct.Builder message = builder.initStruct(Schema.MESSAGE_RETURN);
            message.setLong(Schema.RETURN_ANSWER_ID, questionId);
            message.setBool(Schema.RETURN_RELEASE_PARAM_CAPS, releaseParamCaps);
            List<Integer> exported;
            try
            {
                exported = this.writePayload(message.initStruct(Schema.RETURN_RESULTS), results::write);
            }
            catch(RuntimeException e)
            {
                // Results that cannot be written fail their own call, not the envelope with every other answer in it
                LOG.log(System.Logger.Level.WARNING, "Could not write the results of question " + questionId, e);
                this.answers.remove(questionId);
                writeExceptionReturn(builder, questionId, e);
                return;
            }

            message.setBool(Schema.RETURN_NO_FINISH_NEEDED, exported.isEmpty());
            if(exported.isEmpty())
            {
                // No capability to pipeline on or release, so nothing waits for a Finish
                this.answers.remove(questionId);
            }
            else
            {
                answer.resultExports = exported;
            }
        };
    }

    /**
     * Creates a consumer that writes an exception return for the specified question.
     *
     * @param questionId the identifier of the question associated with the exception return
     * @param error the error to include in the exception return
     * @return a consumer that writes the exception return to a Cap'n Proto struct builder
     */
    private Consumer<CapnpStruct.Builder> exceptionReturn(int questionId, Throwable error)
    {
        return builder -> writeExceptionReturn(builder, questionId, error);
    }

    /**
     * Writes an exception return message for the specified question to the provided
     * Cap'n Proto struct builder.
     *
     * The generated return message records the answer identifier, marks parameter
     * capabilities for release, indicates that no finish message is needed, and
     * serializes the supplied error into the return exception field.
     *
     * @param builder the struct builder used to initialize and populate the return message
     * @param questionId the identifier of the question associated with the exception return
     * @param error the throwable to serialize into the return exception field
     */
    private static void writeExceptionReturn(CapnpStruct.Builder builder, int questionId, Throwable error)
    {
        CapnpStruct.Builder message = builder.initStruct(Schema.MESSAGE_RETURN);
        message.setLong(Schema.RETURN_ANSWER_ID, questionId);
        message.setBool(Schema.RETURN_RELEASE_PARAM_CAPS, true);
        message.setBool(Schema.RETURN_NO_FINISH_NEEDED, true);
        writeException(message.initStruct(Schema.RETURN_EXCEPTION), error);
    }

    /**
     * Writes a finish message into the provided builder, including the question identifier
     * and whether result capabilities should be released.
     *
     * @param builder the message builder to initialize with finish message data
     * @param questionId the identifier of the question being finished
     * @param releaseResultCaps true to release result capabilities, false to retain them
     */
    private static void writeFinish(CapnpStruct.Builder builder, int questionId, boolean releaseResultCaps)
    {
        CapnpStruct.Builder finish = builder.initStruct(Schema.MESSAGE_FINISH);
        finish.setLong(Schema.FINISH_QUESTION_ID, questionId);
        finish.setBool(Schema.FINISH_RELEASE_RESULT_CAPS, releaseResultCaps);
    }

    /**
     * Writes a release message to the specified Cap'n Proto structure builder.
     *
     * @param builder the builder used to initialize and populate the release structure
     * @param id the identifier of the released resource
     * @param count the reference count associated with the release
     */
    private static void writeRelease(CapnpStruct.Builder builder, int id, int count)
    {
        CapnpStruct.Builder release = builder.initStruct(Schema.MESSAGE_RELEASE);
        release.setLong(Schema.RELEASE_ID, id);
        release.setLong(Schema.RELEASE_REFERENCE_COUNT, count);
    }

    /**
     * Writes the specified target reference into the provided Cap'n Proto struct builder.
     *
     * The target is encoded according to its reference type. Imported capabilities are
     * written as imported-cap targets, while promised-answer references initialize the
     * promised-answer target structure and write the question id and pointer-field
     * transform path.
     *
     * @param builder the struct builder to receive the encoded target data
     * @param target the reference target to encode
     */
    private static void writeTarget(CapnpStruct.Builder builder, Ref target)
    {
        switch(target)
        {
            case Ref.Import imported -> builder.setLong(Schema.TARGET_IMPORTED_CAP, imported.id());
            case Ref.Promise promise ->
            {
                CapnpStruct.Builder promised = builder.initStruct(Schema.TARGET_PROMISED_ANSWER);
                promised.setLong(Schema.PROMISED_QUESTION_ID, promise.questionId());
                StructList.Builder<CapnpStruct.Builder> ops = promised.initList(Schema.PROMISED_TRANSFORM,
                        promise.path().length);
                for(int i = 0; i < promise.path().length; i++)
                {
                    ops.get(i).setLong(Schema.OP_GET_POINTER_FIELD, promise.path()[i]);
                }
            }
        }
    }

    /**
     * Returns the list of message structure readers contained in the given messages structure.
     *
     * @param messages the structure reader containing the messages list
     * @return the list of message structure readers
     */
    private static List<CapnpStruct.Reader> list(CapnpStruct.Reader messages)
    {
        return list(messages, Schema.MESSAGES_LIST);
    }

    /**
     * Converts the struct list stored in the specified field of the given reader into a standard list of
     * CapnpStruct.Reader instances.
     *
     * @param reader the struct reader from which the list field is read
     * @param field the schema field identifying the list to read
     * @return a list containing the readers from the specified field, or an empty list if the field is null
     */
    private static List<CapnpStruct.Reader> list(CapnpStruct.Reader reader, FieldSchema field)
    {
        StructList.Reader<CapnpStruct.Reader> list = reader.getList(field);
        if(list == null)
        {
            return List.of();
        }

        List<CapnpStruct.Reader> items = new ArrayList<>(list.size());
        for(CapnpStruct.Reader item : list)
        {
            items.add(item);
        }

        return items;
    }

    /**
     * Returns whether an envelope starts the peer's RPC afresh, which a Bootstrap does: a peer bootstraps once per
     * state. The receiving side then replaces its state for the peer before handling the envelope, so what the peer
     * held before (answers, capabilities) is dropped, and messages the envelope carries for the old state are ignored.
     *
     * @param messages The envelope's messages.
     * @return True if the envelope holds a Bootstrap.
     */
    public static boolean startsAfresh(CapnpStruct.Reader messages)
    {
        for(CapnpStruct.Reader message : list(messages))
        {
            if(message.which() == Schema.MESSAGE_BOOTSTRAP.discriminant())
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns the body of an envelope without messages, which an HTTP client sends to wait for pushes.
     *
     * @return The packed, empty {@code Messages}.
     */
    public static byte[] emptyMessages()
    {
        MessageBuilder builder = new MessageBuilder();
        builder.initRoot(Schema.MESSAGES.factory()).initList(Schema.MESSAGES_LIST, 0);
        return Capnp.pack(builder);
    }

    /**
     * Writes an error as the results of a refused call, so the error keeps its code and data. Returns null for a call
     * whose results this side cannot write (an unknown method, a bootstrap), which is then refused with an RPC
     * exception, see {@link #writeException}.
     */
    @FunctionalInterface
    public interface ErrorResults
    {
        /**
         * Returns how to write an error as a call's results.
         *
         * @param interfaceId The interface called.
         * @param methodId The method's ordinal.
         * @param error The error.
         * @return The writer of the results content, or null.
         */
        Consumer<AnyPointer.Builder> of(long interfaceId, int methodId, SocialboxException error);
    }

    /**
     * Answers every call and bootstrap of an envelope with one error, touching no state. Used for an envelope the
     * replay window refused, which is authentic but must not run.
     *
     * @param messages The envelope's messages.
     * @param error The error.
     * @param results Writes the error as a call's results where the method is known, so it keeps its data.
     * @return The packed {@code Messages} of the refusals, or null if the envelope asked nothing.
     */
    public static byte[] refuseAll(CapnpStruct.Reader messages, SocialboxException error, ErrorResults results)
    {
        List<Consumer<CapnpStruct.Builder>> refusals = new ArrayList<>();
        for(CapnpStruct.Reader message : list(messages))
        {
            int which = message.which();
            if(which == Schema.MESSAGE_CALL.discriminant())
            {
                CapnpStruct.Reader call = message.getStruct(Schema.MESSAGE_CALL);
                int questionId = (int) call.getLong(Schema.CALL_QUESTION_ID);
                Consumer<AnyPointer.Builder> writer = results.of(call.getLong(Schema.CALL_INTERFACE_ID),
                        (int) call.getLong(Schema.CALL_METHOD_ID), error);
                refusals.add(writer == null ? builder -> writeExceptionReturn(builder, questionId, error) : builder ->
                {
                    CapnpStruct.Builder answer = builder.initStruct(Schema.MESSAGE_RETURN);
                    answer.setLong(Schema.RETURN_ANSWER_ID, questionId);
                    answer.setBool(Schema.RETURN_RELEASE_PARAM_CAPS, true);
                    answer.setBool(Schema.RETURN_NO_FINISH_NEEDED, true);
                    writer.accept(answer.initStruct(Schema.RETURN_RESULTS).getAnyPointer(Schema.PAYLOAD_CONTENT));
                });
            }
            else if(which == Schema.MESSAGE_BOOTSTRAP.discriminant())
            {
                int questionId = (int) message.getStruct(Schema.MESSAGE_BOOTSTRAP).getLong(Schema.BOOTSTRAP_QUESTION_ID);
                refusals.add(builder -> writeExceptionReturn(builder, questionId, error));
            }
        }

        if(refusals.isEmpty())
        {
            return null;
        }

        MessageBuilder builder = new MessageBuilder();
        StructList.Builder<CapnpStruct.Builder> list = builder.initRoot(Schema.MESSAGES.factory())
                .initList(Schema.MESSAGES_LIST, refusals.size());
        for(int i = 0; i < refusals.size(); i++)
        {
            refusals.get(i).accept(list.get(i));
        }

        return Capnp.pack(builder);
    }

    /**
     * Writes an error as an RPC exception. Exceptions are for failures of the RPC itself (an unknown interface or
     * method, a malformed call, too many calls, a lost session), so only the error's message and its kind travel, as
     * the exception's reason and type. A method's own errors travel in its results instead, with their code and data.
     *
     * @param builder The {@code Exception}.
     * @param error The error; anything but a {@link SocialboxException} is an internal error.
     */
    public static void writeException(CapnpStruct.Builder builder, Throwable error)
    {
        SocialboxException socialbox = error instanceof SocialboxException e ? e :
                new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, "Internal server error");
        builder.setText(Schema.EXCEPTION_REASON, socialbox.getMessage() == null ? "" : socialbox.getMessage());
        builder.setLong(Schema.EXCEPTION_TYPE, switch(socialbox.getError())
        {
            case RATE_LIMITED, TOO_MANY_REQUESTS, SERVER_UNAVAILABLE -> Schema.TYPE_OVERLOADED;
            case RPC_METHOD_NOT_FOUND -> Schema.TYPE_UNIMPLEMENTED;
            case SESSION_NOT_FOUND -> Schema.TYPE_DISCONNECTED;
            default -> Schema.TYPE_FAILED;
        });
    }

    /**
     * Reads an RPC exception back as an error, by its type: overloaded is SERVER_UNAVAILABLE, unimplemented is
     * RPC_METHOD_NOT_FOUND, disconnected is SESSION_NOT_FOUND, and failed is RPC_BAD_REQUEST, because a method's own
     * failures come back in its results.
     *
     * @param exception The {@code Exception}, may be null.
     * @return The error, with the exception's reason as its message.
     */
    public static SocialboxException toSocialboxException(CapnpStruct.Reader exception)
    {
        if(exception == null)
        {
            return new SocialboxException(StandardError.RPC_BAD_REQUEST, "");
        }

        String reason = exception.has(Schema.EXCEPTION_REASON) ? exception.getText(Schema.EXCEPTION_REASON) : "";
        long type = exception.getLong(Schema.EXCEPTION_TYPE);
        StandardError error;
        if(type == Schema.TYPE_OVERLOADED)
        {
            error = StandardError.SERVER_UNAVAILABLE;
        }
        else if(type == Schema.TYPE_UNIMPLEMENTED)
        {
            error = StandardError.RPC_METHOD_NOT_FOUND;
        }
        else if(type == Schema.TYPE_DISCONNECTED)
        {
            error = StandardError.SESSION_NOT_FOUND;
        }
        else
        {
            error = StandardError.RPC_BAD_REQUEST;
        }

        return new SocialboxException(error, reason == null ? "" : reason);
    }

    private static final class Schema
    {
        static final StructSchema MESSAGES = struct("core.capnp:Messages");
        static final FieldSchema MESSAGES_LIST = MESSAGES.field("list");
        static final StructSchema CAP_RESULT = struct("core.capnp:CapResult");
        static final FieldSchema CAP_RESULT_CAP = CAP_RESULT.field("cap");

        static final StructSchema MESSAGE = struct("capnp/rpc.capnp:Message");
        static final FieldSchema MESSAGE_UNIMPLEMENTED = MESSAGE.field("unimplemented");
        static final FieldSchema MESSAGE_ABORT = MESSAGE.field("abort");
        static final FieldSchema MESSAGE_CALL = MESSAGE.field("call");
        static final FieldSchema MESSAGE_RETURN = MESSAGE.field("return");
        static final FieldSchema MESSAGE_FINISH = MESSAGE.field("finish");
        static final FieldSchema MESSAGE_RELEASE = MESSAGE.field("release");
        static final FieldSchema MESSAGE_BOOTSTRAP = MESSAGE.field("bootstrap");

        static final FieldSchema BOOTSTRAP_QUESTION_ID = struct("capnp/rpc.capnp:Bootstrap").field("questionId");

        static final StructSchema CALL = struct("capnp/rpc.capnp:Call");
        static final FieldSchema CALL_QUESTION_ID = CALL.field("questionId");
        static final FieldSchema CALL_TARGET = CALL.field("target");
        static final FieldSchema CALL_INTERFACE_ID = CALL.field("interfaceId");
        static final FieldSchema CALL_METHOD_ID = CALL.field("methodId");
        static final FieldSchema CALL_PARAMS = CALL.field("params");
        static final FieldSchema CALL_SEND_RESULTS_TO = CALL.field("sendResultsTo");
        static final FieldSchema SEND_RESULTS_TO_CALLER = CALL_SEND_RESULTS_TO.struct().field("caller");

        static final StructSchema RETURN = struct("capnp/rpc.capnp:Return");
        static final FieldSchema RETURN_ANSWER_ID = RETURN.field("answerId");
        static final FieldSchema RETURN_RELEASE_PARAM_CAPS = RETURN.field("releaseParamCaps");
        static final FieldSchema RETURN_NO_FINISH_NEEDED = RETURN.field("noFinishNeeded");
        static final FieldSchema RETURN_RESULTS = RETURN.field("results");
        static final FieldSchema RETURN_EXCEPTION = RETURN.field("exception");
        static final FieldSchema RETURN_CANCELED = RETURN.field("canceled");

        static final StructSchema FINISH = struct("capnp/rpc.capnp:Finish");
        static final FieldSchema FINISH_QUESTION_ID = FINISH.field("questionId");
        static final FieldSchema FINISH_RELEASE_RESULT_CAPS = FINISH.field("releaseResultCaps");

        static final StructSchema RELEASE = struct("capnp/rpc.capnp:Release");
        static final FieldSchema RELEASE_ID = RELEASE.field("id");
        static final FieldSchema RELEASE_REFERENCE_COUNT = RELEASE.field("referenceCount");

        static final StructSchema TARGET = struct("capnp/rpc.capnp:MessageTarget");
        static final FieldSchema TARGET_IMPORTED_CAP = TARGET.field("importedCap");
        static final FieldSchema TARGET_PROMISED_ANSWER = TARGET.field("promisedAnswer");

        static final StructSchema PROMISED = struct("capnp/rpc.capnp:PromisedAnswer");
        static final FieldSchema PROMISED_QUESTION_ID = PROMISED.field("questionId");
        static final FieldSchema PROMISED_TRANSFORM = PROMISED.field("transform");
        static final FieldSchema OP_GET_POINTER_FIELD = struct("capnp/rpc.capnp:PromisedAnswer.Op").field("getPointerField");

        static final StructSchema PAYLOAD = struct("capnp/rpc.capnp:Payload");
        static final FieldSchema PAYLOAD_CONTENT = PAYLOAD.field("content");
        static final FieldSchema PAYLOAD_CAP_TABLE = PAYLOAD.field("capTable");
        static final FieldSchema DESCRIPTOR_SENDER_HOSTED = struct("capnp/rpc.capnp:CapDescriptor").field("senderHosted");

        static final StructSchema EXCEPTION = struct("capnp/rpc.capnp:Exception");
        static final FieldSchema EXCEPTION_REASON = EXCEPTION.field("reason");
        static final FieldSchema EXCEPTION_TYPE = EXCEPTION.field("type");
        static final long TYPE_FAILED = EXCEPTION_TYPE.enumSchema().enumerants().indexOf("failed");
        static final long TYPE_OVERLOADED = EXCEPTION_TYPE.enumSchema().enumerants().indexOf("overloaded");
        static final long TYPE_DISCONNECTED = EXCEPTION_TYPE.enumSchema().enumerants().indexOf("disconnected");
        static final long TYPE_UNIMPLEMENTED = EXCEPTION_TYPE.enumSchema().enumerants().indexOf("unimplemented");

        private Schema()
        {
        }

        private static StructSchema struct(String name)
        {
            return CapnpSchema.get().struct(name);
        }
    }
}
