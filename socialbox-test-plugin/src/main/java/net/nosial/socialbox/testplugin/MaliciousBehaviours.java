package net.nosial.socialbox.testplugin;

import java.util.concurrent.ConcurrentHashMap;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.objects.transparency.TransparencyHead;
import net.nosial.socialbox.classes.cryptography.Transparency;
import net.nosial.socialbox.classes.cryptography.SparseMerkleMap;
import net.nosial.socialbox.classes.cryptography.MerkleLog;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.accounts.AccountLogPage;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.inbox.InboxBody;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.objects.methods.InboxMethods;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.objects.updates.UpdateBatch;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.DeviceAcks;
import net.nosial.socialbox.server.classes.PluginRegistry;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.objects.MethodCall;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

final class MaliciousBehaviours
{
    static final String ENVIRONMENT = "SB_TEST_MALICIOUS";
    static final String PREFIX = "malicious:";
    static final String LOG_ROLLBACK = "log-rollback";
    static final String PROOF_LIE = "proof-lie";
    static final String HISTORY_SPLIT = "history-split";
    static final String INBOX_REPLAY = "inbox-replay";
    static final String INBOX_BODY_SWAP = "inbox-body-swap";
    static final String SYNC_SWAP = "sync-swap";
    static final String SYNC_DROP = "sync-drop";
    static final String EVENTS_REVERSE = "events-reverse";
    static final String SPACE_ROLLBACK = "space-rollback";
    static final String FAKE_DELETION = "fake-deletion";
    static final String ACCOUNT_MISSING = "account-missing";
    static final String EVENTS_HIDE = "events-hide";
    static final String KEYS_EXPIRE = "keys-expire";
    static final String DEVICE_FORGOTTEN = "device-forgotten";

    private static final Map<PeerAddress, Split> SPLITS = new ConcurrentHashMap<>();

    /**
     * Registers the behaviours, if the environment asks for them.
     *
     * @param registry The plugin's registry.
     */
    static void register(PluginRegistry registry)
    {
        if(!"true".equals(System.getenv(ENVIRONMENT)))
        {
            return;
        }

        lie(registry, StandardMethod.PING, KEYS_EXPIRE, (call, result) ->
        {
            SessionRow session = call.getContext().getSession();
            Thread.ofVirtual().start(() ->
            {
                try
                {
                    Thread.sleep(200);
                }
                catch(InterruptedException e)
                {
                    return;
                }

                DatabaseConnection.update("UPDATE sessions SET keys_created=0, session_keys=NULL WHERE uuid=?", session.getUuid().toString());
                session.dropKeys();
            });
            return result;
        });

        lie(registry, StandardMethod.PING, DEVICE_FORGOTTEN, (call, result) ->
        {
            SessionRow session = call.getContext().getSession();
            return DatabaseConnection.count("SELECT COUNT(*) FROM sessions WHERE uuid=? AND push IS NOT NULL", session.getUuid().toString()) == 1 &&
                    !DeviceAcks.moves(session.getDeviceUuid(), session.getAccountUuid(), UpdateStreams.SYNC, 0);
        });

        lie(registry, StandardMethod.ACCOUNTS_GET_LOG, LOG_ROLLBACK, (call, result) ->
        {
            PeerAddress peer = ((CoreMethods.AccountsGetLog) call.getParameters()).peer();
            AccountLogPage page = (AccountLogPage) result;
            return peer == null || peer.equals(call.getContext().getAddress()) || page.entries().isEmpty() ? page :
                    new AccountLogPage(page.entries().subList(0, page.entries().size() - 1), page.receipts());
        });

        registry.onMethod(StandardMethod.ACCOUNTS_GET_LOG, (call, next) ->
        {
            PeerAddress peer = ((CoreMethods.AccountsGetLog) call.getParameters()).peer();
            if(wants(call, ACCOUNT_MISSING) && peer != null && !peer.equals(call.getContext().getAddress()))
            {
                throw new SocialboxException(StandardError.PEER_NOT_FOUND, "The peer does not exist");
            }

            return next.proceed();
        });

        lie(registry, StandardMethod.TRANSPARENCY_GET_PROOF, PROOF_LIE, (call, result) ->
        {
            TransparencyProof proof = (TransparencyProof) result;
            return new TransparencyProof(proof.head(), proof.seq(), Cryptography.hash(proof.hash()), proof.map(), proof.history(), proof.consistency());
        });

        lie(registry, StandardMethod.TRANSPARENCY_GET_PROOF, HISTORY_SPLIT, (call, result) -> SPLITS.computeIfAbsent(((CoreMethods.TransparencyGetProof)
                call.getParameters()).peer(), peer -> new Split()).prove((CoreMethods.TransparencyGetProof) call.getParameters(), (TransparencyProof) result));

        lie(registry, StandardMethod.INBOX_LIST, INBOX_REPLAY, (call, result) ->
        {
            @SuppressWarnings("unchecked")
            CursorPage<InboxItem> page = (CursorPage<InboxItem>) result;
            InboxItem first = page.items().stream().filter(item -> !item.deleted()).findFirst().orElse(null);
            if(first == null)
            {
                return page;
            }

            List<InboxItem> items = new ArrayList<>(page.items());
            items.add(new InboxItem(UUID.randomUUID(), first.deliveryUuid(), first.generation(), first.key(), first.summary(), first.bodySize(),
                    first.origin(), first.received(), page.cursor(), false, first.category(), first.bot(), false, first.passUuid(), first.body(), first.passScope()));
            return new CursorPage<>(items, page.cursor(), page.more(), page.reset());
        });

        lie(registry, StandardMethod.INBOX_GET, INBOX_BODY_SWAP, (call, result) ->
        {
            UUID account = call.getContext().requireAccount().uuid();
            List<UUID> asked = ((InboxMethods.InboxGet) call.getParameters()).itemUuids();
            UUID other = InboxManager.list(account, 0, 100).items().stream().filter(item -> !item.deleted() && !asked.contains(item.itemUuid()))
                    .map(InboxItem::itemUuid).findFirst().orElse(null);
            if(other == null)
            {
                return result;
            }

            byte[] body = InboxManager.getBodies(account, List.of(other)).getFirst().body();
            @SuppressWarnings("unchecked")
            List<InboxBody> bodies = (List<InboxBody>) result;
            return bodies.stream().map(answer -> new InboxBody(answer.itemUuid(), body)).toList();
        });

        lie(registry, StandardMethod.SYNC_LIST, SYNC_SWAP, (call, result) ->
        {
            @SuppressWarnings("unchecked")
            CursorPage<SyncRecord> page = (CursorPage<SyncRecord>) result;
            if(page.items().size() < 2)
            {
                return page;
            }

            List<SyncRecord> records = new ArrayList<>(page.items());
            SyncRecord a = records.get(0);
            SyncRecord b = records.get(1);
            records.set(0, new SyncRecord(a.recordId(), a.revision(), a.generation(), b.value(), a.modseq()));
            records.set(1, new SyncRecord(b.recordId(), b.revision(), b.generation(), a.value(), b.modseq()));
            return new CursorPage<>(records, page.cursor(), page.more(), page.reset());
        });

        lie(registry, StandardMethod.SYNC_LIST, SYNC_DROP, (call, result) ->
        {
            @SuppressWarnings("unchecked")
            CursorPage<SyncRecord> page = (CursorPage<SyncRecord>) result;
            return page.items().isEmpty() ? page : new CursorPage<>(page.items().subList(0, page.items().size() - 1), page.cursor(), page.more(), page.reset());
        });

        for(StandardMethod method : List.of(StandardMethod.CHATS_GET_LOG, StandardMethod.BOARDS_GET_LOG))
        {
            lie(registry, method, SPACE_ROLLBACK, (call, result) ->
            {
                List<?> entries = (List<?>) result;
                return entries.isEmpty() ? entries : entries.subList(0, entries.size() - 1);
            });
        }

        lie(registry, StandardMethod.CHATS_LIST_HISTORY, FAKE_DELETION, (call, result) ->
        {
            @SuppressWarnings("unchecked")
            List<ChatMessageView> views = (List<ChatMessageView>) result;
            return views.stream().map(view -> view.message() == null ? view : new ChatMessageView(view.message(), null, null, view.seq(), true, false, false,
                    Map.of(), view.modseq(), false, null, null)).toList();
        });

        lie(registry, StandardMethod.UPDATES_POLL, EVENTS_HIDE, (call, result) -> new UpdateBatch(((UpdateBatch) result).streams().stream().map(page ->
                !UpdateStreams.DIRECT.equals(page.stream()) ? page : new UpdatePage(page.stream(), page.after(), List.of(), page.cursor(), page.more(), page.reset(),
                        page.floor(), page.signal())).toList()));

        lie(registry, StandardMethod.UPDATES_POLL, EVENTS_REVERSE, (call, result) ->
        {
            UpdateBatch batch = (UpdateBatch) result;
            return new UpdateBatch(batch.streams().stream().map(page ->
            {
                if(!UpdateStreams.DIRECT.equals(page.stream()) || page.items() == null)
                {
                    return page;
                }

                List<Object> items = new ArrayList<>(page.items());
                Collections.reverse(items);
                return new UpdatePage(page.stream(), page.after(), items, page.cursor(), page.more(), page.reset(), page.floor(), page.signal());
            }).toList());
        });
    }

    /**
     * A history that holds one account only, consistent with itself so the caller alone cannot tell.
     */
    private static final class Split
    {
        private final SparseMerkleMap map = new SparseMerkleMap();
        private final MerkleLog history = new MerkleLog();

        private synchronized TransparencyProof prove(CoreMethods.TransparencyGetProof asked, TransparencyProof honest)
        {
            byte[] key = Transparency.key(asked.peer());
            byte[] value = Transparency.value(honest.seq(), honest.hash());
            if(!Arrays.equals(value, this.map.get(key)))
            {
                this.map.put(key, value);
                this.history.append(Transparency.epochLeaf(this.history.size(), this.map.root()));
            }

            long size = this.history.size();
            long known = asked.knownSize() == null ? 0 : asked.knownSize();
            TransparencyHead head = TransparencyHead.create(ServerIdentity.getDomain(), size, this.history.root(size), this.map.root(), ServerIdentity.getHostKeyPair());
            return new TransparencyProof(head, honest.seq(), honest.hash(), this.map.prove(key), this.history.inclusion(size - 1, size),
                    known > 0 && known < size ? this.history.consistency(known, size) : List.of());
        }
    }

    /**
     * Hooks into a method call within the specified plugin registry and modifies its behavior
     * based on the provided parameters.
     *
     * The method intercepts the call, evaluates the result, and applies a custom rewrite function
     * if the specified behavior is desired, otherwise the original result is returned unmodified.
     *
     * @param registry  The plugin registry where the method call is intercepted and modified.
     * @param method    The standard method to be hooked and observed within the registry.
     * @param behaviour The behavior flag indicating the condition under which the result is rewritten.
     * @param rewrite   A function that defines the logic for rewriting the method's result when the
     *                  corresponding behavior condition is met.
     */
    private static void lie(PluginRegistry registry, StandardMethod method, String behaviour, BiFunction<MethodCall, Object, Object> rewrite)
    {
        registry.onMethod(method, (call, next) ->
        {
            Object result = next.proceed();
            return result != null && wants(call, behaviour) ? rewrite.apply(call, result) : result;
        });
    }

    /**
     * Checks whether a specific behaviour is requested in the client's session.
     *
     * The method retrieves the client name from the session and verifies if it starts with the expected prefix,
     * then determines if the requested behaviour is listed among the behaviours defined for the client.
     *
     * @param call The method call object containing the session context of the request.
     * @param behaviour The behaviour to check for in the client's session.
     * @return True if the client name starts with the expected prefix and includes the specified behaviour; otherwise false.
     */
    static boolean wants(MethodCall call, String behaviour)
    {
        String name = call.getContext().getSession().getClientName();
        return name != null && name.startsWith(PREFIX) && Arrays.asList(name.substring(PREFIX.length()).split(",")).contains(behaviour);
    }
}
