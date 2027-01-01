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

package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.objects.Standing;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.classes.ChatMentions;
import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.classes.SpaceRoles;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.ChatCryptography;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractSpaceMethods;
import net.nosial.socialbox.client.classes.ChatCache;
import net.nosial.socialbox.client.classes.ChatTypists;
import net.nosial.socialbox.client.classes.LocalHistory;
import net.nosial.socialbox.client.classes.PrivateChatReplay;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.classes.SpaceVouchers;
import net.nosial.socialbox.client.interfaces.UpdateListenerInterface;
import net.nosial.socialbox.client.enums.InvitationStatus;
import net.nosial.socialbox.client.objects.chats.ChatDraft;
import net.nosial.socialbox.client.objects.chats.DirectChatView;
import net.nosial.socialbox.client.objects.chats.PrivateChatView;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.files.archive.ArchiveRecord;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.chats.ChatType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.contacts.GrantStatus;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.enums.notifications.NotificationCommand;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpacePropertyName;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.interfaces.CodedEnumInterface;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatCursor;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.ChatInfo;
import net.nosial.socialbox.objects.chats.ChatInvite;
import net.nosial.socialbox.objects.chats.ChatLive;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatRecord;
import net.nosial.socialbox.objects.chats.ChatRekeySeal;
import net.nosial.socialbox.objects.chats.ChatRosterBatch;
import net.nosial.socialbox.enums.chats.ChatRosterEventType;
import net.nosial.socialbox.objects.chats.ChatRosterChange;
import net.nosial.socialbox.objects.chats.ChatService;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatSignal;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.chats.ChatSubscription;
import net.nosial.socialbox.objects.chats.ChatTyping;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.chats.DirectChatResult;
import net.nosial.socialbox.objects.chats.DirectEvent;
import net.nosial.socialbox.objects.chats.KeptDirectEvent;
import net.nosial.socialbox.objects.chats.DirectPull;
import net.nosial.socialbox.objects.contacts.Contact;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.spaces.JoinRequest;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import net.nosial.socialbox.objects.spaces.SpaceState;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;

import java.nio.ByteBuffer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class ChatsMethods extends AbstractSpaceMethods<ChatAddress, ChatRecord, ChatSubscription, PrivateChatReplay>
{
    public static final String SUBSCRIPTIONS = FunctionSet.CHATS.collection("subscriptions");
    public static final String DIRECT = FunctionSet.CHATS.collection("direct");
    public static final String READ = FunctionSet.CHATS.collection("read");
    public static final String HANDOFF = FunctionSet.CHATS.collection("handoff");
    public static final String DRAFTS = FunctionSet.CHATS.collection("drafts");
    public static final String ARRIVALS = FunctionSet.CHATS.collection("arrivals");
    private static final int MAX_ARRIVALS_PER_DAY = 20_000;
    private static final long ARRIVALS_KEPT = 90L * 86_400_000;
    private static final int MAX_REQUESTED_EVENTS = 10_000;
    private static final int CACHE_CAPACITY = 10_000;
    public static final long DIRECT_START_GRACE = 60_000L;
    private static final int MAX_PRIVATE_NOTIFIED = 50;

    private final Map<String, ChatCache> caches;
    private final Map<UUID, long[]> sealed;
    private final List<KeptDirectEvent> relayed;
    private final Map<SocialboxClient, UpdateListenerInterface> listening;
    private static final String DIRECT_TOPIC = UpdateStreams.DIRECT;
    private final Object liveLock = new Object();
    private final Set<String> liveChats = ConcurrentHashMap.newKeySet();
    private final Map<SocialboxClient, Set<String>> subscribed = Collections.synchronizedMap(new IdentityHashMap<>());
    private final Map<SocialboxClient, Long> generations = Collections.synchronizedMap(new IdentityHashMap<>());
    private final Map<String, Long> pins = new ConcurrentHashMap<>();
    private final Map<String, Long> liveCursors = new ConcurrentHashMap<>();
    private final Map<String, Long> liveEpochs = new ConcurrentHashMap<>();
    private final Set<String> everSubscribed = ConcurrentHashMap.newKeySet();
    private final Set<String> renewedLater = ConcurrentHashMap.newKeySet();
    private final Set<String> catchingUp = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> pendingReads = new ConcurrentHashMap<>();
    private final Map<String, Long> readWritten = new ConcurrentHashMap<>();
    private volatile Thread liveWatcher;
    private volatile boolean closed;
    private static final long LIVE_CHECK_INTERVAL = 2_000;
    private static final long READ_INTERVAL = 3_000;
    private static final int MAX_CATCH_UP_PAGES = 64;
    private boolean liveDirect;
    private volatile Consumer<ChatLive> liveListener;
    private volatile Consumer<ChatSignal> signalListener;
    private final ChatTypists typists = new ChatTypists();
    private final Map<String, PublicLog> logs = new ConcurrentHashMap<>();
    private long directCursor;
    private long directAcked;
    private final TreeMap<Long, Unopened> unopened = new TreeMap<>();
    private static final long UNOPENED_HOLD = 24L * 3_600_000;
    private static final int MAX_UNOPENED = 1_000;

    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public ChatsMethods(SocialboxClient client)
    {
        super(client, SUBSCRIPTIONS, ChatSubscription.class, ChatRecord.class);
        this.caches = new ConcurrentHashMap<>();
        this.sealed = new ConcurrentHashMap<>();
        this.relayed = new ArrayList<>();
        this.listening = Collections.synchronizedMap(new IdentityHashMap<>());
    }

    /**
     * Creates a public group chat on this account's server.
     *
     * @param name The chat's name.
     * @param settings The settings.
     * @return The chat's information.
     */
    public ChatInfo create(String name, ChatSettings settings)
    {
        return this.create(new ChatAddress(name, this.client.getDomain()), settings);
    }

    /**
     * Creates a public group chat on any server that hosts chats for this account.
     *
     * @param chat The chat.
     * @param settings The settings.
     * @return The chat's information.
     */
    public ChatInfo create(ChatAddress chat, ChatSettings settings)
    {
        this.requireNotBot();
        SocialboxClient origin = this.originForCreate(chat, ServerProperty.CHATS_REMOTE_CREATE);
        ChatEntry entry = ChatEntry.create(chat, null, ChatEntryType.CREATE, this.self(), null, null, null, settings, null, this.session());
        ChatInfo info = origin.call(StandardMethod.CHATS_CREATE, parameters("entry", entry), ChatInfo.class);
        this.putSubscription(new ChatSubscription(chat, System.currentTimeMillis(), info.logHead(), null, null, null));
        return info;
    }

    /**
     * Returns what a public chat's origin says about it.
     *
     * @param chat The chat.
     * @return The information.
     */
    public ChatInfo resolve(ChatAddress chat)
    {
        return this.origin(chat).call(StandardMethod.CHATS_RESOLVE, parameters("chat", chat), ChatInfo.class);
    }

    /**
     * Returns a public chat's state. Its whole log has every entry checked against its actor's account log, is replayed
     * with the shared rules, and is checked against the head this account pinned.
     *
     * @param chat The chat.
     * @return The state.
     * @throws SocialboxException With SPACE_LOG_INVALID if an entry is not genuine or the log was rewritten.
     */
    public ChatState getState(ChatAddress chat)
    {
        return this.replayPublic(chat, new PublicLog(chat));
    }

    /**
     * A public chat's log as replayed so far, with the service message each entry makes.
     */
    private static final class PublicLog
    {
        private final Map<Long, Logged> entries = new HashMap<>();
        private ChatState state;
        private long verified = -1;

        private PublicLog(ChatAddress chat)
        {
            this.state = ChatState.empty(chat);
        }

        private record Logged(byte[] hash, ChatServiceMessage service)
        {
        }
    }

    /**
     * Reads what a public chat's service messages say. Each is checked as its source demands. A log entry must be the one
     * the chat's verified log holds at its place, and a roster batch must be signed by the chat's host with every change
     * signed by its member, so neither the origin nor anyone else makes one up. A join or leave the origin signed into a
     * second batch is told once.
     *
     * @param chat The chat.
     * @param views Messages of the chat, oldest first; those that are no service messages are passed over.
     * @return What each says by its {@link ChatMessageView#seq() position}, usually one service message and more for a
     *         batch of both joins and leaves. One that is not genuine is missing.
     */
    public Map<Long, List<ChatServiceMessage>> readServiceMessages(ChatAddress chat, List<ChatMessageView> views)
    {
        Map<Long, List<ChatServiceMessage>> read = new LinkedHashMap<>();
        Set<ByteBuffer> seen = new HashSet<>();
        for(ChatMessageView view : views)
        {
            ChatService service = view.service();
            if(service == null || !service.isWellFormed() || view.author() == AuthorStatus.UNAVAILABLE)
            {
                continue;
            }

            List<ChatServiceMessage> says;
            if(service.entry() != null)
            {
                ChatServiceMessage logged = this.loggedService(chat, service.entry());
                says = logged == null ? List.of() : List.of(logged);
            }
            else
            {
                ChatRosterBatch batch = service.roster();
                says = !this.verifyRoster(chat, batch) ? List.of() : ChatServiceMessage.of(new ChatRosterBatch(chat, batch.modseq(), batch.time(),
                        batch.changes().stream().filter(change -> this.isShown(chat, change) && seen.add(ByteBuffer.wrap(change.signature()))).toList(), batch.signer(), batch.signature()));
            }

            if(!says.isEmpty())
            {
                read.put(view.seq(), says);
            }
        }

        return read;
    }

    /**
     * Returns the service message a log entry makes, read from the chat's verified log, which is brought up to the entry
     * first.
     *
     * @return The service message, null if the log holds another entry there or is not genuine.
     */
    private ChatServiceMessage loggedService(ChatAddress chat, ChatEntry entry)
    {
        PublicLog log = this.logs.computeIfAbsent(chat.toString(), key -> new PublicLog(chat));
        synchronized(log)
        {
            try
            {
                if(log.verified < entry.seq())
                {
                    this.replayPublic(chat, log);
                }
            }
            catch(TransportException e)
            {
                throw e;
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException ignored)
            {
                // What was replayed before the entry that is not genuine still stands
            }

            PublicLog.Logged logged = entry.seq() <= log.verified ? log.entries.get(entry.seq()) : null;
            return logged != null && entry.isWellFormed() && Arrays.equals(logged.hash(), entry.hash()) ? logged.service() : null;
        }
    }

    @Override
    public void startOver(String domain)
    {
        super.startOver(domain);
        this.logs.keySet().removeIf(chat -> chat.endsWith("@" + domain));
    }

    /**
     * Returns whether a public chat's roster change is shown to this account, which means the account is a member at the
     * time of the change and its signature can be checked.
     *
     * @param chat The chat.
     * @param change The change.
     * @return True if shown.
     */
    private boolean isShown(ChatAddress chat, ChatRosterChange change)
    {
        AuthorStatus status = this.authorIn(chat, change.account(), change.signer(), change.time(), List.of());
        return status != null && status.isProven();
    }

    /**
     * Returns whether a public chat's roster batch is genuine, which means it is for that chat, well formed (at most
     * {@link ChatRosterBatch#MAX_CHANGES} changes), and signed by a trusted host key of the chat's domain. A member who cannot
     * be checked, because the account is gone or its server does not answer, does not hide the others.
     *
     * @param chat The chat.
     * @param batch The batch.
     * @return True if genuine.
     */
    public boolean verifyRoster(ChatAddress chat, ChatRosterBatch batch)
    {
        try
        {
            return batch != null && chat.equals(batch.chat()) && batch.verifySignature() && this.client.getResolver().isTrustedKey(chat.domain(), batch.signer()) &&
                    batch.changes().stream().allMatch(change -> chat.equals(change.chat()) && change.time() <= batch.time() + ProtocolConstant.MAX_CLOCK_SKEW.getValue() &&
                            change.time() >= batch.time() - ChatRosterBatch.MAX_WINDOW - ProtocolConstant.MAX_CLOCK_SKEW.getValue() &&
                            change.verifySignature() && this.authorIn(chat, change.account(), change.signer(), change.time(), List.of()) != null);
        }
        catch(TransportException e)
        {
            throw e;
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return false;
        }
    }

    @Override
    protected List<ChatEntry> publicLog(ChatAddress chat, long after)
    {
        return List.of(this.origin(chat).call(StandardMethod.CHATS_GET_LOG, parameters("chat", chat, "after", after), ChatEntry[].class));
    }

    @Override
    protected ChatState publicState(ChatAddress chat)
    {
        return this.getState(chat);
    }

    /**
     * Replays a public chat's log from where a replay stands, checking each entry against its actor's account log and the
     * whole against the head this account saw last.
     *
     * @param chat The chat.
     * @param log The replay to bring up to date.
     * @return The state.
     * @throws VerificationException If an entry is not genuine or the log was rewritten.
     */
    private ChatState replayPublic(ChatAddress chat, PublicLog log)
    {
        ChatSubscription subscription = this.getSubscription(chat);
        AccountLogHead pin = subscription == null ? null : subscription.logHead();
        SpaceVouchers vouchers = this.vouchers(chat, () -> this.publicLogAfter(chat, -1));
        while(true)
        {
            List<ChatEntry> page = this.publicLog(chat, log.state.getSeq());
            for(ChatEntry entry : page)
            {
                // Entries up to the pin are fixed by its hash, so an author whose account is gone since does not stop the log
                boolean pinned = pin != null && entry.seq() <= pin.seq();
                if(!pinned && !this.isGenuineIn(chat, entry.actor(), entry.signer(), entry.time()) && !vouchers.covers(entry))
                {
                    throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "A log entry is not signed by a session of " + entry.actor());
                }

                ChatState state = log.state.apply(entry);
                log.entries.put(entry.seq(), new PublicLog.Logged(state.getHash(), ChatServiceMessage.of(entry, log.state)));
                log.state = state;
                if(pin != null && state.getSeq() == pin.seq() && !Arrays.equals(state.getHash(), pin.hash()))
                {
                    this.logs.remove(chat.toString(), log);
                    throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "The chat's log was rewritten since this account saw it");
                }

                if(pin == null || state.getSeq() >= pin.seq())
                {
                    log.verified = state.getSeq();
                }
            }

            if(page.isEmpty())
            {
                ChatState state = log.state;
                if(pin != null && state.getSeq() < pin.seq())
                {
                    this.logs.remove(chat.toString(), log);
                    throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "The chat's log is shorter than the one this account saw");
                }

                if(subscription != null && state.getHead() != null && (pin == null || state.getSeq() > pin.seq()))
                {
                    this.putSubscription(new ChatSubscription(chat, subscription.added(), state.getHead(), subscription.nonce(), subscription.secrets(), subscription.ownerSecret()));
                }

                return state;
            }
        }
    }

    /**
     * Joins a public chat and follows it on every device.
     *
     * @param chat The chat.
     * @return The chat's information.
     */
    public ChatInfo join(ChatAddress chat)
    {
        ChatState state = this.getState(chat);
        SpaceInvitation invitation = state.getInvitation(this.self());
        ChatInfo info;
        if(invitation != null && invitation.isAdmin() && state.roleOf(this.self()) == SpaceRole.VISITOR && SpaceRoles.checkAcceptance(state, this.self()) == null)
        {
            ChatEntry entry = ChatEntry.create(chat, state, ChatEntryType.JOIN, this.self(), null, null, null, null, null, this.session());
            info = this.origin(chat).call(StandardMethod.CHATS_APPEND, parameters("chat", chat, "entries", List.of(entry)), ChatInfo.class);
        }
        else
        {
            info = this.origin(chat).call(StandardMethod.CHATS_JOIN, parameters("change", ChatRosterChange.create(chat, ChatRosterEventType.JOIN, this.self(), this.session())), ChatInfo.class);
        }

        if(this.getSubscription(chat) == null)
        {
            this.putSubscription(new ChatSubscription(chat, System.currentTimeMillis(), info.logHead(), null, null, null));
        }

        return info;
    }

    /**
     * Leaves a chat (a public chat's roster, or a private chat's log) and stops following it.
     *
     * @param chat The chat.
     */
    public void leave(ChatAddress chat)
    {
        if(chat.isPrivate())
        {
            this.appendPrivate(chat, ChatEntryType.LEAVE, null, null, null, null, null);
            this.forget(chat);
            return;
        }

        this.origin(chat).call(StandardMethod.CHATS_LEAVE, parameters("change", ChatRosterChange.create(chat, ChatRosterEventType.LEAVE, this.self(), this.session())), ChatInfo.class);
        this.forget(chat);
    }

    /**
     * Appends a governance entry to a chat's log, signed by this session. It goes to a public chat's origin, or is
     * sealed into a private chat. An entry acting on a message names the message's author, looked up when not given.
     *
     * @param chat The chat.
     * @param type The type.
     * @param target The account acted on (the message's author for message actions), may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param message The message acted on, may be null.
     * @return The chat's state afterwards.
     */
    public ChatState append(ChatAddress chat, ChatEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, ChatSettings settings, UUID message)
    {
        return this.append(chat, type, target, role, permissions, settings, message, 0);
    }

    /**
     * Appends a governance entry that may end (a ban or mute until a time), as {@link #append(ChatAddress, ChatEntryType,
     * PeerAddress, SpaceRole, List, ChatSettings, UUID)} does.
     *
     * @param chat The chat.
     * @param type The type.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param message The message acted on, may be null.
     * @param until When a ban or mute ends (ms), 0 for never.
     * @return The chat's state afterwards.
     */
    public ChatState append(ChatAddress chat, ChatEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, ChatSettings settings, UUID message, long until)
    {
        return this.append(chat, type, target, role, permissions, settings, message, until, null);
    }

    /**
     * Appends a governance entry that may end (a ban or mute until a time), as {@link #append(ChatAddress, ChatEntryType,
     * PeerAddress, SpaceRole, List, ChatSettings, UUID)} does. A picture is attached to the entry.
     *
     * @param chat The chat.
     * @param type The type.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param message The message acted on, may be null.
     * @param until When a ban or mute ends (ms), 0 for never.
     * @param picture The picture bytes, may be null.
     * @return The chat's state afterwards.
     */
    private ChatState append(ChatAddress chat, ChatEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, ChatSettings settings, UUID message, long until, byte[] picture)
    {
        if(chat.isPrivate())
        {
            return this.appendPrivate(chat, type, target, role, permissions, settings, message, until, null);
        }

        if(ChatRules.actsOnMessage(type) && target == null)
        {
            target = this.getMessages(chat, List.of(message)).stream().findFirst().map(view -> view.message().author()).orElseThrow(() ->
                    new SocialboxException(StandardError.NOT_FOUND, "No such message"));
        }

        ChatState state = this.getState(chat);
        ChatEntry entry = ChatEntry.create(chat, state.getSeq() < 0 ? null : state, type, this.self(), target, role, permissions, settings, message, until, this.session());
        this.origin(chat).call(StandardMethod.CHATS_APPEND, parameters("chat", chat, "entries", List.of(entry), "picture", picture), ChatInfo.class);
        return state.apply(entry);
    }

    /**
     * Invites an account. A public chat invites with a log entry (its origin notifies the account), and a private chat
     * with the chat's secrets in a {@code chats.invite} inbox message.
     *
     * @param chat The chat.
     * @param account The account.
     */
    public void invite(ChatAddress chat, PeerAddress account)
    {
        this.invite(chat, account, null, null);
    }

    /**
     * Invites an account as an administrator with permissions (at most those this account may grant; never PROMOTE
     * unless this account is the owner). Accepting the invitation applies them at once.
     *
     * @param chat The chat.
     * @param account The account.
     * @param role {@link SpaceRole#ADMIN} for an administrator, null or {@link SpaceRole#MEMBER} for a member.
     * @param permissions The administrator permissions, empty for a member.
     */
    public void invite(ChatAddress chat, PeerAddress account, SpaceRole role, List<SpacePermission> permissions)
    {
        SpaceRole offered = role == SpaceRole.ADMIN ? SpaceRole.ADMIN : null;
        List<SpacePermission> granted = offered == null ? null : permissions;
        if(chat.isPrivate())
        {
            this.invitePrivate(chat, account, offered, granted);
            return;
        }

        this.append(chat, ChatEntryType.INVITE, account, offered, granted, null, null);
    }

    /**
     * Deletes a chat this account owns. Nothing more is written to it, and its origin removes its messages and files. A
     * private chat's origin is told with the owner key, after the sealed entry every member replays.
     *
     * @param chat The chat.
     */
    public void deleteChat(ChatAddress chat)
    {
        this.append(chat, ChatEntryType.DELETE, null, null, null, null, null);
        if(chat.isPrivate())
        {
            this.privateSession(chat).delete();
        }
    }

    /**
     * Sends a message to a group chat.
     *
     * @param chat The chat.
     * @param content The content.
     * @param replyTo The message answered, may be null.
     * @return The signed message.
     */
    public ChatMessage send(ChatAddress chat, ChatContent content, UUID replyTo)
    {
        return this.write(chat, ChatMessageType.MESSAGE, null, replyTo, content);
    }

    /**
     * Replaces the content of this account's message.
     *
     * @param chat The chat.
     * @param messageUuid The message.
     * @param content The new content.
     * @return The signed edit.
     */
    public ChatMessage edit(ChatAddress chat, UUID messageUuid, ChatContent content)
    {
        return this.write(chat, ChatMessageType.EDIT, messageUuid, null, content);
    }

    /**
     * Deletes this account's message for everyone.
     *
     * @param chat The chat.
     * @param messageUuid The message.
     * @return The signed deletion.
     */
    public ChatMessage deleteMessage(ChatAddress chat, UUID messageUuid)
    {
        return this.write(chat, ChatMessageType.DELETE, messageUuid, null, null);
    }

    /**
     * Reacts to a message (an empty reaction withdraws this account's).
     *
     * @param chat The chat.
     * @param messageUuid The message.
     * @param reaction The emoji, empty to withdraw.
     * @return The signed reaction.
     */
    public ChatMessage react(ChatAddress chat, UUID messageUuid, String reaction)
    {
        return this.write(chat, ChatMessageType.REACTION, messageUuid, null, ChatContent.reaction(reaction));
    }

    /**
     * Returns a public chat's file and media messages, newest first, as the chat's file list shows them.
     *
     * @param chat The chat.
     * @param before The position before which to read, null for the newest.
     * @param limit The most messages, null for the origin's page size.
     * @return The messages; each is checked against its author's account log by {@link #verify}.
     */
    public List<ChatMessageView> listFiles(ChatAddress chat, Long before, Integer limit)
    {
        return this.genuine(chat, this.origin(chat).call(StandardMethod.CHATS_LIST_FILES, parameters("chat", chat, "before", before, "limit", limit), new TypeReference<List<ChatMessageView>>() {}));
    }

    /**
     * Returns a public chat's messages before a position, newest first.
     *
     * @param chat The chat.
     * @param before The position before which to read, null for the newest.
     * @param limit The most messages.
     * @return The messages; each is checked against its author's account log by {@link #verify}.
     */
    public List<ChatMessageView> listHistory(ChatAddress chat, Long before, int limit)
    {
        return this.genuine(chat, List.of(this.origin(chat).call(StandardMethod.CHATS_LIST_HISTORY, parameters("chat", chat, "before", before == null ?
                Long.MAX_VALUE : before, "limit", limit), ChatMessageView[].class)));
    }

    /**
     * Returns what changed in a public chat after a change position ({@code modseq}, the chat's update stream position
     * and {@link ChatMessageView#modseq()}). The changes are log entries, and messages new or changed (edited, deleted,
     * reacted to), oldest change first. Only participants read a chat's changes.
     *
     * @param chat The chat.
     * @param after The change position after which to read, 0 for everything.
     * @param limit The most changes.
     * @return The changes; {@code cursor} is where to continue, {@code more} whether more wait.
     */
    public ChatChanges listChanges(ChatAddress chat, long after, int limit)
    {
        List<ChatChanges> changes = List.of(this.origin(chat).call(StandardMethod.CHATS_LIST_CHANGES, parameters("cursors",
                List.of(new ChatCursor(chat, after)), "limit", limit), ChatChanges[].class));
        ChatChanges found = changes.stream().filter(change -> chat.equals(change.chat())).findFirst().orElse(null);
        return found == null ? new ChatChanges(chat, List.of(), List.of(), after, false) : new ChatChanges(chat, found.entries(),
                this.genuine(chat, found.messages()), found.cursor(), found.more());
    }

    /**
     * Returns public chat messages by id.
     *
     * @param chat The chat.
     * @param messageUuids The messages.
     * @return The messages found.
     */
    public List<ChatMessageView> getMessages(ChatAddress chat, List<UUID> messageUuids)
    {
        return this.genuine(chat, List.of(this.origin(chat).call(StandardMethod.CHATS_GET_MESSAGES, parameters("chat", chat, "message_uuids", messageUuids), ChatMessageView[].class)));
    }

    /**
     * Returns the messages that are genuine, which means they are signed by a session of their author, whose account may be
     * gone since, and their content (or newest edit's content) is the one signed. A service message is genuine if
     * {@link #readServiceMessages} tells what it says.
     *
     * @param chat The chat.
     * @param views The messages as served.
     * @return The genuine messages.
     */
    public List<ChatMessageView> genuine(ChatAddress chat, List<ChatMessageView> views)
    {
        List<ChatMessageView> labelled = new ArrayList<>();
        boolean logAnswers = true;
        for(ChatMessageView view : views == null ? List.<ChatMessageView>of() : views)
        {
            AuthorStatus status = null;
            if(view != null && view.service() != null)
            {
                try
                {
                    // Every entry is read from the same log, so once its replay cannot go on none is asked for again
                    status = !logAnswers && view.service().entry() != null ? AuthorStatus.UNAVAILABLE :
                            this.readServiceMessages(chat, List.of(view)).isEmpty() ? null : AuthorStatus.VERIFIED;
                }
                catch(TransportException e)
                {
                    logAnswers = false;
                    status = AuthorStatus.UNAVAILABLE;
                }
            }
            else if(view != null && view.message() != null && chat.toString().equals(view.message().chat()))
            {
                status = this.statusOf(view);
            }

            if(status != null)
            {
                labelled.add(view.withAuthor(status));
            }
        }

        return labelled;
    }

    /**
     * Returns whether a public chat's message is genuine, which means it is signed by a session of its author, whose
     * account may be gone since, and its content (or newest edit's content) is the one signed. A service message is genuine
     * if {@link #readServiceMessages} tells what it says.
     *
     * @param view The message as served.
     * @return True if genuine.
     */
    public boolean verify(ChatMessageView view)
    {
        if(view.service() != null)
        {
            ChatService service = view.service();
            ChatAddress chat = service.entry() != null ? service.entry().chat() : service.roster() == null ? null : service.roster().chat();
            return chat != null && !this.readServiceMessages(chat, List.of(view)).isEmpty();
        }

        AuthorStatus status = this.statusOf(view);
        return status != null && status.isProven();
    }

    /**
     * Returns what is known of the author of a public chat's message, going by the message and the edit or deletion shown
     * with it. An edit the author is not shown to have made leaves the whole message unproven, since only its content is served.
     *
     * @param view The message as served.
     * @return The status, null if it is forged, altered or misplaced.
     */
    private AuthorStatus statusOf(ChatMessageView view)
    {
        ChatMessage message = view.message();
        ChatAddress chat = ChatAddress.parse(message.chat());
        ChatMessage edit = view.edit();
        boolean deleted = view.deleted() && !view.withheld();
        if(!message.verifySignature() || (deleted && edit == null))
        {
            return null;
        }

        boolean shown = !deleted && view.content() != null;
        ChatMessage source = edit != null ? edit : message;
        if((shown && (!view.content().files().stream().allMatch(file -> file.isAt(chat)) || !source.matches(ChatMessage.encode(view.content())))) ||
                ((deleted || shown) && edit != null && (edit.type() != (deleted ? ChatMessageType.DELETE : ChatMessageType.EDIT) ||
                        !message.messageUuid().equals(edit.targetUuid()) || !message.chat().equals(edit.chat()) || !message.author().equals(edit.author()) ||
                        !edit.verifySignature())))
        {
            return null;
        }

        AuthorStatus status = this.authorIn(chat, message.author(), message.signer(), message.time(), List.of());
        status = status == null || edit == null || !(deleted || shown) ? status :
                AuthorStatus.weaker(status, this.authorIn(chat, edit.author(), edit.signer(), edit.time(), List.of()));
        return shown ? this.witnessed(chat, status, view.content().logHead()) : status;
    }

    /**
     * Lists the listed public chats of a server.
     *
     * @param domain The server's domain.
     * @param query Text the name or title contains, may be null.
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<ChatInfo> listDirectory(String domain, String query, int page)
    {
        return this.client.forDomain(domain).call(StandardMethod.CHATS_LIST_DIRECTORY, parameters("query", query, "page", page), new TypeReference<>() {});
    }

    /**
     * Lists a public chat's members.
     *
     * @param chat The chat.
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<PeerAddress> listMembers(ChatAddress chat, int page)
    {
        return this.origin(chat).call(StandardMethod.CHATS_LIST_MEMBERS, parameters("chat", chat, "page", page), new TypeReference<>() {});
    }

    /**
     * Sets one property of a group chat, such as its topic, as the owner or an administrator allowed to change the
     * settings.
     *
     * @param chat The chat.
     * @param name The property.
     * @param value The value, null to remove it. The title cannot be removed.
     * @return The chat's state after the change.
     */
    public ChatState setProperty(ChatAddress chat, SpacePropertyName name, String value)
    {
        ChatSettings settings = (chat.isPrivate() ? this.privateState(chat) : this.getState(chat)).getSettings();
        return this.append(chat, ChatEntryType.SETTINGS, null, null, null, settings.withProperty(name, value), null);
    }

    /**
     * Sets a group chat's display picture, as the owner or an administrator allowed to change the settings. The image is
     * checked against the origin's rules and sent with the settings that name it. A public chat's origin checks and
     * decodes it before it accepts the settings. A private chat's is sealed, and its members check it.
     *
     * @param chat The chat.
     * @param image A prepared picture, which is a bare JPEG XL codestream within the origin's limits.
     * @return The picture.
     */
    public Picture setPicture(ChatAddress chat, Path image)
    {
        SocialboxClient origin = chat.isPrivate() ? this.privateSession(chat).getClient() : this.origin(chat);
        byte[] bytes = PicturesMethods.requireValid(image);
        ChatSettings settings = (chat.isPrivate() ? this.privateState(chat) : this.getState(chat)).getSettings();
        Picture picture = chat.isPrivate() ? this.putPrivatePicture(chat, settings.cleanup(), bytes) : Pictures.describe(bytes, null);
        this.append(chat, ChatEntryType.SETTINGS, null, null, null, settings.withPicture(picture), null, 0, chat.isPrivate() ? null : bytes);
        return picture;
    }

    /**
     * Removes a group chat's display picture.
     *
     * @param chat The chat.
     */
    public void deletePicture(ChatAddress chat)
    {
        ChatSettings settings = (chat.isPrivate() ? this.readPrivate(chat).state() : this.getState(chat)).getSettings();
        if(settings.picture() != null)
        {
            this.append(chat, ChatEntryType.SETTINGS, null, null, null, settings.withPicture(null), null);
        }
    }

    /**
     * Uploads a file into a direct chat's container on this account's server; the peer may read it.
     *
     * @param chatUuid The direct chat.
     * @param source The file.
     * @param name Its name.
     * @param contentType Its media type.
     * @return The file's reference (with its key).
     */
    public FileReference uploadDirectFile(UUID chatUuid, Path source, String name, String contentType)
    {
        return this.client.files().uploadToContainer(source, name, contentType, ChatAddress.directContainer(chatUuid), null);
    }

    /**
     * Creates a private group chat on a server, owned by this account. Its name derives from its first keys; the
     * server learns neither who created it nor anything it will hold.
     *
     * @param domain The origin's domain.
     * @param settings The settings (sealed; only members read them).
     * @return The chat.
     */
    public ChatAddress createPrivate(String domain, ChatSettings settings)
    {
        this.requireNotBot();
        requireNoPicture(settings);
        this.requirePrivateSpaces(domain);
        byte[] nonce = Cryptography.randomBytes(SpaceCryptography.NONCE_LENGTH);
        SpaceSecrets secrets = new SpaceSecrets(1, SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret());
        TypedKey access = SpaceCryptography.accessKey(SpaceType.CHAT, nonce, 1, secrets.member()).publicKey();
        TypedKey admin = SpaceCryptography.adminKey(SpaceType.CHAT, nonce, 1, secrets.admin()).publicKey();
        byte[] ownerSecret = SpaceCryptography.generateSecret();
        ChatAddress chat = new ChatAddress(SpaceCryptography.name(SpaceType.CHAT, domain, nonce, access, admin), domain);
        PrivateSpaceSession<ChatRecord> session = new PrivateSpaceSession<>(this.client, chat, nonce, List.of(secrets), ownerSecret, ChatRecord.class, AbstractSpaceMethods::classOf);
        session.create(SpaceCryptography.ownerKey(SpaceType.CHAT, nonce, ownerSecret).publicKey());
        session.setPolicy(settings.cleanup(), null, null);
        this.privateSessions.put(chat.toString(), session);

        ChatEntry create = ChatEntry.create(chat, null, ChatEntryType.CREATE, this.self(), null, null, null, settings, null, 0,
                SpaceCryptography.epochKeys(1, access, admin), this.session());
        Standing standing = this.client.getOwnStanding();
        session.put(List.of(new ChatRecord(create, null, null, standing, this.passBeside(chat, standing), null)));
        this.putSubscription(new ChatSubscription(chat, System.currentTimeMillis(), ChatState.empty(chat).apply(create).getHead(), nonce, List.of(secrets), ownerSecret));
        return chat;
    }

    /**
     * Reads a private chat. It opens its records, checks every signature against its author's account log, replays the
     * log with the shared rules, and folds the messages the rules allow.
     *
     * @param chat The chat.
     * @return The chat as its members see it.
     */
    public PrivateChatView readPrivate(ChatAddress chat)
    {
        return this.replayPrivate(chat, true);
    }

    @Override
    protected PrivateChatReplay replayOf(ChatAddress chat)
    {
        synchronized(this.replays)
        {
            return this.replays.get(chat.toString());
        }
    }

    @Override
    protected ChatState privateState(ChatAddress chat)
    {
        return this.replayPrivate(chat, false).state();
    }

    /**
     * Replays and verifies the private chat history for the specified chat, updates the cached chat state,
     * and returns a view of the reconstructed private chat.
     *
     * @param chat the address of the private chat to replay
     * @param views whether cached chat views should be included in the returned view
     * @return the reconstructed private chat view, including state, optional cached views, and available services
     * @throws VerificationException if the replayed chat log is shorter than a previously observed subscription log head
     */
    private PrivateChatView replayPrivate(ChatAddress chat, boolean views)
    {
        PrivateSpaceSession<ChatRecord> session = this.privateSession(chat);
        synchronized(session)
        {
            ChatSubscription subscription = this.getSubscription(chat);
            AccountLogHead pin = subscription == null ? null : subscription.logHead();
            this.pins.put(chat.toString(), pin == null ? -1L : pin.seq());
            PrivateChatReplay replay;
            synchronized(this.replays)
            {
                replay = this.replays.computeIfAbsent(chat.toString(), key -> new PrivateChatReplay(chat, this.signers(chat), message ->
                        this.typists.stopped(chat.toString(), message.author(), message.time()), CACHE_CAPACITY,
                        () -> this.pins.getOrDefault(key, -1L)));
            }

            replay.update(session);
            ChatState state = replay.getState();
            if(!session.isOffline())
            {
                // This device may have received less than another one that moved the pin
                requirePinned(replay, pin, state.getSeq());
            }

            this.settle(chat, session, state);
            this.movePin(chat, pin, state.getHead());

            ChatCache cache = replay.getCache();
            this.caches.put(chat.toString(), cache);
            return new PrivateChatView(state, views ? replay.views(state) : List.of(), replay.getServices());
        }
    }

    /**
     * Appends a private chat entry with the specified target, role, permissions, settings, and message identifier.
     *
     * @param chat the address of the chat to append the private entry to
     * @param type the type of chat entry to append
     * @param target the peer address of the private entry target
     * @param role the space role associated with the target
     * @param permissions the permissions assigned for the private entry
     * @param settings the chat settings to apply to the private entry
     * @param message the identifier of the message associated with the private entry
     * @return the updated chat state after appending the private entry
     */
    private ChatState appendPrivate(ChatAddress chat, ChatEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, ChatSettings settings, UUID message)
    {
        return this.appendPrivate(chat, type, target, role, permissions, settings, message, 0, null);
    }

    /**
     * Appends a private chat entry, applies it to the current chat state, persists the resulting record,
     * updates private session policy when settings are changed, and advances the current subscription head
     * when a subscription exists.
     *
     * @param chat the private chat address to append the entry to
     * @param type the type of chat entry to append
     * @param target the peer targeted by the entry, or resolved from the message when applicable
     * @param role the space role associated with the entry
     * @param permissions the space permissions associated with the entry
     * @param settings the chat settings associated with the entry
     * @param message the UUID of the message affected by the entry
     * @param until the timestamp or duration limit associated with the entry
     * @param secret a secret for the target, sealed to it beside the entry, null for none
     * @return the chat state resulting from applying the appended entry
     */
    private ChatState appendPrivate(ChatAddress chat, ChatEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, ChatSettings settings, UUID message, long until, byte[] secret)
    {
        PrivateChatView view = this.readPrivate(chat);
        ChatState state = view.state();
        if(ChatRules.actsOnMessage(type) && target == null && message != null)
        {
            target = view.messages().stream().filter(existing -> existing.message() != null && existing.message().messageUuid().equals(message)).findFirst().map(existing ->
                    existing.message().author()).orElseThrow(() -> new SocialboxException(StandardError.NOT_FOUND, "No such message"));
        }

        PrivateSpaceSession<ChatRecord> session = this.privateSession(chat);
        ChatEntry entry = ChatEntry.create(chat, state, type, this.self(), target, role, permissions, settings, message, until, null, this.session());
        ChatState next = state.apply(entry);
        // A pin carries what it pins. Governance is kept for good, so pinned messages outlive the space's Auto Cleanup
        ChatMessageView pinned = type != ChatEntryType.PIN || message == null ? null : view.messages().stream().filter(existing ->
                existing.message() != null && existing.message().messageUuid().equals(message) && existing.edit() == null && existing.content() != null &&
                existing.author().isProven()).findFirst().orElse(null);
        Standing standing = this.client.getOwnStanding();
        SpaceSecrets secrets = session.current();
        UUID recordUuid = Uuids.generate();
        session.put(secrets, recordUuid, new ChatRecord(entry, pinned == null ? null : pinned.message(), pinned == null ? null : pinned.content(), standing,
                this.passBeside(chat, standing), this.sealBeside(chat, state, secrets.epoch(), recordUuid, target, secret)));
        if(type == ChatEntryType.SETTINGS && settings != null)
        {
            this.privateSession(chat).setPolicy(settings.cleanup(), settings.picture(), null);
        }

        ChatSubscription current = this.getSubscription(chat);
        if(current != null)
        {
            this.putSubscription(new ChatSubscription(chat, current.added(), next.getHead(), current.nonce(), current.secrets(), current.ownerSecret()));
        }

        return next;
    }

    /**
     * Accepts a {@code chats.invite}. It starts a direct chat (registers it and tells the peer), joins a private chat
     * (its secrets followed on every device), or joins a public chat.
     *
     * @param message The opened invitation.
     * @return The chat's address, or {@code direct:<hex chat id>} for a direct chat.
     */
    public String acceptInvite(OpenedMessage message)
    {
        ChatInvite invite = this.openInvite(message, InboxMessageType.CHAT_INVITE);
        requireOpen(this.invitationStatus(message));
        return this.client.inbox().answerOnce(message.entry(), "accept", () -> this.join(message, invite));
    }

    /**
     * Accepts the chat invitation carried by the opened message and creates or updates the local chat state for the
     * invited chat.
     * <p>
     * For direct and private chats, the sender is remembered as a contact before the invitation is processed. Direct
     * chat invitations are validated, opened with the remote service, stored locally, and recorded with a join message.
     * Private chat invitations are validated, merged with other matching invitations, subscribed to locally, checked
     * against the chat state, and joined when the account is still a visitor. Public chat invitations are joined by
     * chat address.
     *
     * @param message the opened message that delivered the invitation
     * @param invite the chat invitation to accept
     * @return the identifier of the joined chat
     * @throws SocialboxException if the invitation is invalid, refers to an unsupported chat type, lacks required chat
     *         material, or is not authorized by the chat state
     */
    private String join(OpenedMessage message, ChatInvite invite)
    {
        if(invite.type() != ChatType.PUBLIC)
        {
            this.client.contacts().remember(message.message().from());
        }

        switch(invite.type())
        {
            case DIRECT ->
            {
                PeerAddress peer = message.message().from();
                if(invite.chatUuid() == null || invite.key() == null || invite.key().length != Cryptography.KEY_LENGTH || invite.epoch() < 1)
                {
                    throw new SocialboxException(StandardError.FORBIDDEN, "The invitation carries no chat");
                }

                if(invite.alias() != null && (!invite.alias().isWellFormed() || !Alias.mayUse(peer)))
                {
                    throw new SocialboxException(StandardError.FORBIDDEN, "The invitation speaks for an alias, which only bots do");
                }

                this.call(StandardMethod.CHATS_OPEN_DIRECT, parameters("chat_uuid", invite.chatUuid(), "peer", peer, "alias_key", Alias.key(invite.alias()),
                        "accept", true), Boolean.class);

                DirectChat chat = new DirectChat(invite.chatUuid(), peer, List.of(new DirectChat.DirectKey(invite.epoch(), invite.key())), DirectChat.ACTIVE, false, System.currentTimeMillis(), invite.alias());
                this.putDirect(chat);
                this.writeDirect(chat, ChatMessageType.JOIN, null, null, null);
                return ChatMessage.direct(invite.chatUuid());
            }
            case PRIVATE ->
            {
                ChatAddress chat = invite.chat();
                if(chat == null || !chat.isPrivate() || invite.nonce() == null || invite.secrets().isEmpty())
                {
                    throw new SocialboxException(StandardError.FORBIDDEN, "The invitation carries no chat");
                }

                this.joinPrivate(message, chat, invite.nonce(), invite.secrets(), invite.logHead());
                return chat.toString();
            }
            case PUBLIC ->
            {
                this.join(invite.chat());
                return invite.chat().toString();
            }
            default -> throw new SocialboxException(StandardError.FORBIDDEN, "Unknown type of chat");
        }
    }

    /**
     * Declines the chat invitation contained in the specified opened inbox message.
     * <p>
     * The invitation must still be open. Depending on the invitation type, the decline is sent
     * back to the inviter, appended to the private chat log, or appended to the public chat log.
     * The answer "decline" is claimed on every device first, so only one device declines.
     *
     * @param message the opened inbox message containing the chat invitation to decline
     */
    public void declineInvite(OpenedMessage message)
    {
        ChatInvite invite = this.openInvite(message, InboxMessageType.CHAT_INVITE);
        requireOpen(this.invitationStatus(message));
        this.client.inbox().answerOnce(message.entry(), "decline", () ->
        {
            switch(invite.type())
            {
                case DIRECT -> this.client.inbox().send(new MailDraft(InboxMessageType.CHAT_DECLINE, List.of(message.message().from()), null, null, null,
                        null, Map.of("chat_uuid", invite.chatUuid()), null, null, null, null, null));
                case PRIVATE -> this.declinePrivate(invite.chat(), invite);
                case PUBLIC -> this.append(invite.chat(), ChatEntryType.DECLINE, null, null, null, null, null);
                default ->
                {
                }
            }

            return null;
        });
    }

    /**
     * Returns where an invitation stands. The chat's log (or a direct chat's state) decides; the answer this account
     * recorded settles what the log cannot show (a declined direct chat, a private chat no longer followed).
     *
     * @param message The opened invitation.
     * @return The status.
     */
    public InvitationStatus invitationStatus(OpenedMessage message)
    {
        ChatInvite invite = this.readInvite(message);
        if(invite == null || message.message().type() != InboxMessageType.CHAT_INVITE)
        {
            return InvitationStatus.WITHDRAWN;
        }

        String answer = this.client.inbox().getAnswer(message.entry());
        if("decline".equals(answer))
        {
            return InvitationStatus.DECLINED;
        }

        switch(invite.type())
        {
            case DIRECT ->
            {
                DirectChat chat = invite.chatUuid() == null ? null : this.getDirect(invite.chatUuid());
                if(chat != null || answer != null)
                {
                    return InvitationStatus.ACCEPTED;
                }

                // A bot invites only those who handed it a grant, whatever its own server lets it do
                PeerAddress inviter = message.message().from();
                return inviter.isBot() && this.grantTo(inviter) == null ? InvitationStatus.WITHDRAWN : InvitationStatus.PENDING;
            }
            case PUBLIC ->
            {
                if(invite.chat() == null)
                {
                    return InvitationStatus.WITHDRAWN;
                }

                return status(this.getState(invite.chat()), this.self(), answer);
            }
            case PRIVATE ->
            {
                if(invite.chat() == null)
                {
                    return InvitationStatus.WITHDRAWN;
                }

                return this.privateInvitationStatus(invite.chat(), invite, answer);
            }
            default ->
            {
                return InvitationStatus.WITHDRAWN;
            }
        }
    }

    /**
     * Applies a peer's refusal of a direct chat ({@code chats.decline}) by closing the chat on this account's server.
     *
     * @param message The opened refusal.
     */
    public void applyDecline(OpenedMessage message)
    {
        if(message.message().type() != InboxMessageType.CHAT_DECLINE || !message.entry().verification().isVerified())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Not a genuine chats.decline message");
        }

        Object value = message.message().content().get("chat_uuid");
        UUID chatUuid;
        try
        {
            chatUuid = value == null ? null : Codec.convert(value, UUID.class);
        }
        catch(RuntimeException e)
        {
            chatUuid = null;
        }

        DirectChat chat = chatUuid == null ? null : this.getDirect(chatUuid);
        if(chat == null || !chat.peer().equals(message.message().from()) || !chat.initiator() || !DirectChat.PENDING.equals(chat.state()))
        {
            return;
        }

        this.call(StandardMethod.CHATS_CLOSE_DIRECT, parameters("chat_uuid", chatUuid), Boolean.class);
        this.putDirect(chat.withState(DirectChat.DECLINED));
    }

    /**
     * Starts a direct chat with an account. It registers the chat on this account's server and sends the peer an
     * invitation with the chat's first key, sealed to it by the inbox. The chat becomes active when the peer accepts.
     *
     * @param peer The other account.
     * @return The chat.
     */
    public DirectChat startDirect(PeerAddress peer)
    {
        return this.startDirect(peer, null);
    }

    /**
     * Starts a direct chat in which this account speaks for an identity of another network (a bridged conversation).
     * The peer sees the chat as with that alias, relayed by this account. Each alias is its own conversation, whatever
     * name and picture it shows. A bot starts chats only with peers that handed it a grant, and those with an alias only
     * where the grant has the {@code chats} scope; without that scope the peer answers the invitation.
     *
     * @param peer The other account.
     * @param alias The identity this account speaks for, null for none.
     * @return The chat.
     */
    public DirectChat startDirect(PeerAddress peer, Alias alias)
    {
        if(alias != null && !alias.isWellFormed())
        {
            throw new IllegalArgumentException("The alias is malformed");
        }

        if(peer.equals(this.self()) || peer.isHost())
        {
            throw new IllegalArgumentException("A direct chat is with another account");
        }

        this.client.contacts().remember(peer);

        DirectChat existing = this.listDirectChatsWith(peer).stream().filter(chat -> (DirectChat.ACTIVE.equals(chat.state()) ||
                DirectChat.PENDING.equals(chat.state())) && Alias.isSame(chat.alias(), alias))
                .findFirst().orElse(null);
        if(existing != null)
        {
            DirectChat canonical = alias == null ? this.directWith(peer) : null;
            return canonical == null ? existing : canonical;
        }

        TrustGrant grant = this.self().isBot() ? this.client.contacts().held(peer) : null;
        UUID chatUuid = Uuids.generate();
        byte[] key = ChatCryptography.generateKey();
        boolean trusted = grant != null && grant.has(TrustScope.CHATS);
        for(int attempt = 1; ; attempt++)
        {
            try
            {
                this.call(StandardMethod.CHATS_OPEN_DIRECT, parameters("chat_uuid", chatUuid, "peer", peer, "alias_key", Alias.key(alias), "grant", grant), Boolean.class);
                break;
            }
            catch(SocialboxException e)
            {
                Object registered = e.is(StandardError.CONFLICT) ? e.getData("chat_uuid") : null;
                if(registered == null)
                {
                    throw e;
                }

                UUID other = UUID.fromString(String.valueOf(registered));
                DirectChat known = this.getDirect(other);
                if(known == null && isYoung(other))
                {
                    // Another device of the account may have just started it and not yet written it to sync. Wait for
                    // it a moment and continue that chat rather than close it under the other device
                    known = this.awaitDirect(other);
                    if(known == null)
                    {
                        throw new SocialboxException(StandardError.CONFLICT, "Another device of the account is starting this chat; try again shortly", Map.of("chat_uuid", other.toString()));
                    }
                }

                if(known != null && !DirectChat.DECLINED.equals(known.state()))
                {
                    return known;
                }

                if(attempt >= 4)
                {
                    throw e;
                }

                this.call(StandardMethod.CHATS_CLOSE_DIRECT, parameters("chat_uuid", other), Boolean.class);
            }
        }

        DirectChat chat = new DirectChat(chatUuid, peer, List.of(new DirectChat.DirectKey(1, key)), trusted ? DirectChat.ACTIVE : DirectChat.PENDING, true, System.currentTimeMillis(), alias);
        this.putDirect(chat);
        ChatInvite invite = new ChatInvite(ChatType.DIRECT, null, chatUuid, key, 1, null, null, null, null, SpaceRole.MEMBER, null, this.self(), alias, null);
        this.client.inbox().send(new MailDraft(InboxMessageType.CHAT_INVITE, List.of(peer), null, null, null, null,
                Codec.toMap(invite), null, null, null, null, null));
        return chat;
    }

    /**
     * Returns whether a direct chat is young enough to be considered just started, which means it may not yet have been
     * written to sync by another device of the account. The chat's age is the difference between now and its id's time.
     *
     * @param chatUuid The chat.
     * @return True if young.
     */
    private static boolean isYoung(UUID chatUuid)
    {
        long age = System.currentTimeMillis() - Uuids.time(chatUuid);
        return Uuids.isValid(chatUuid) && age >= -ProtocolConstant.MAX_CLOCK_SKEW.getValue() && age < DIRECT_START_GRACE;
    }

    /**
     * Waits for a direct chat to be written to sync by another device of the account, which may take a moment.
     *
     * @param chatUuid The chat.
     * @return The chat, null if it did not appear in time.
     */
    private DirectChat awaitDirect(UUID chatUuid)
    {
        for(int attempt = 0; attempt < 10; attempt++)
        {
            try
            {
                Thread.sleep(500);
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
                return null;
            }

            this.client.sync().invalidate();
            DirectChat known = this.getDirect(chatUuid);
            if(known != null)
            {
                return known;
            }
        }

        return null;
    }

    /**
     * Returns the account's direct chats, as every device keeps them.
     *
     * @return The chats.
     */
    public List<DirectChat> listDirectChats()
    {
        return this.client.sync().getAll(DIRECT).values().stream().map(value -> Codec.decode(Encoding.MSGPACK, value, DirectChat.class)).toList();
    }

    /**
     * Returns every direct chat with an account. There is usually one, but two can exist when both accounts started a
     * chat at the same moment, or one lost its devices and invited again; they are one conversation.
     *
     * @param peer The other account.
     * @return The chats, oldest first.
     */
    public List<DirectChat> listDirectChatsWith(PeerAddress peer)
    {
        return this.listDirectChats().stream().filter(chat -> chat.peer().equals(peer)).sorted(Comparator.comparingLong(DirectChat::created)).toList();
    }

    /**
     * Returns every direct chat of the conversation a direct chat belongs to, itself included. A chat does not follow a
     * peer that moves, so the chats with the addresses the contact held before are the same conversation. Each alias is
     * its own.
     *
     * @param chatUuid The chat.
     * @return The chats, empty if this account has no such chat.
     */
    public List<DirectChat> listConversation(UUID chatUuid)
    {
        DirectChat chat = this.getDirect(chatUuid);
        if(chat == null)
        {
            return List.of();
        }

        Contact contact = this.client.contacts().get(chat.peer());
        List<PeerAddress> held = contact == null || contact.addresses() == null ? List.of() : contact.addresses();
        return this.listDirectChats().stream().filter(other -> (other.peer().equals(chat.peer()) || held.contains(other.peer())) &&
                Alias.isSame(other.alias(), chat.alias())).toList();
    }

    /**
     * Returns the chat a conversation with an account is written to. Of its active chats without an alias, it is the
     * one with the lowest chat id (compared unsigned), a rule both accounts apply alike, so they converge on one chat
     * without talking about it. Earlier duplicates stay readable.
     *
     * @param peer The other account.
     * @return The chat, null if no chat with the account is active.
     */
    public DirectChat directWith(PeerAddress peer)
    {
        return this.listDirectChatsWith(peer).stream().filter(chat -> chat.alias() == null && DirectChat.ACTIVE.equals(chat.state())).min((first, second) ->
                Arrays.compareUnsigned(Uuids.bytes(first.chatUuid()), Uuids.bytes(second.chatUuid()))).orElse(null);
    }

    /**
     * Returns what this device holds of a direct chat, for the application to store locally, because servers forget the
     * chat's events once the account's devices stored them.
     *
     * @param chatUuid The chat.
     * @return The snapshot.
     */
    public ChatCache.Snapshot exportDirect(UUID chatUuid)
    {
        return this.caches.computeIfAbsent(ChatMessage.direct(chatUuid), key -> new ChatCache(CACHE_CAPACITY)).export();
    }

    /**
     * Gives back what the application stored of a direct chat earlier.
     *
     * @param chatUuid The chat.
     * @param snapshot The snapshot.
     */
    public void restoreDirect(UUID chatUuid, ChatCache.Snapshot snapshot)
    {
        this.caches.computeIfAbsent(ChatMessage.direct(chatUuid), key -> new ChatCache(CACHE_CAPACITY)).restore(snapshot);
    }

    /**
     * Returns a direct chat as this device holds it.
     *
     * @param chatUuid The chat.
     * @return The chat, null if unknown.
     */
    public DirectChatView direct(UUID chatUuid)
    {
        DirectChat chat = this.getDirect(chatUuid);
        if(chat == null)
        {
            return null;
        }

        ChatCache cache = this.caches.computeIfAbsent(ChatMessage.direct(chatUuid), key -> new ChatCache(CACHE_CAPACITY));
        return new DirectChatView(chat, cache.views(null), cache.readMarkers());
    }

    /**
     * Sends a message to a direct chat. The account that started the chat may write before the peer accepts; its
     * server holds those messages and delivers them once the peer did.
     *
     * @param chatUuid The chat.
     * @param content The content.
     * @param replyTo The message answered, may be null.
     * @return The signed message.
     */
    public ChatMessage sendDirect(UUID chatUuid, ChatContent content, UUID replyTo)
    {
        return this.writeDirect(this.requireWritable(chatUuid), ChatMessageType.MESSAGE, null, replyTo, content);
    }

    /**
     * Replaces the content of this account's message in a direct chat.
     *
     * @param chatUuid The chat.
     * @param messageUuid The message.
     * @param content The new content.
     * @return The signed edit.
     */
    public ChatMessage editDirect(UUID chatUuid, UUID messageUuid, ChatContent content)
    {
        return this.writeDirect(this.requireWritable(chatUuid), ChatMessageType.EDIT, messageUuid, null, content);
    }

    /**
     * Deletes this account's message in a direct chat for both accounts.
     *
     * @param chatUuid The chat.
     * @param messageUuid The message.
     * @return The signed deletion.
     */
    public ChatMessage deleteDirect(UUID chatUuid, UUID messageUuid)
    {
        return this.writeDirect(this.requireWritable(chatUuid), ChatMessageType.DELETE, messageUuid, null, null);
    }

    /**
     * Reacts to a message of a direct chat.
     *
     * @param chatUuid The chat.
     * @param messageUuid The message.
     * @param reaction The emoji, empty to withdraw.
     * @return The signed reaction.
     */
    public ChatMessage reactDirect(UUID chatUuid, UUID messageUuid, String reaction)
    {
        return this.writeDirect(this.requireActive(chatUuid), ChatMessageType.REACTION, messageUuid, null, ChatContent.reaction(reaction));
    }

    /**
     * Tells the peer this account read a direct chat up to a message (a read receipt, sealed like every event).
     *
     * @param chatUuid The chat.
     * @param messageUuid The newest message read.
     * @return The signed marker.
     */
    public ChatMessage markReadDirect(UUID chatUuid, UUID messageUuid)
    {
        return this.writeDirect(this.requireActive(chatUuid), ChatMessageType.READ, messageUuid, null, null);
    }

    /**
     * Moves a direct chat to a new key, derived from the current one and a fresh secret sealed to both accounts'
     * current encryption keys, so a stolen chat key alone does not follow the chat past a rekey.
     *
     * @param chatUuid The chat.
     * @return The new key's epoch.
     */
    public long rekeyDirect(UUID chatUuid)
    {
        DirectChat chat = this.requireActive(chatUuid);
        long epoch = chat.current().epoch() + 1;
        byte[] secret = ChatCryptography.generateKey();
        List<ChatRekeySeal> seals = List.of(sealRekey(chatUuid, epoch, this.self(), this.client.resolveOwnState(), secret),
                sealRekey(chatUuid, epoch, chat.peer(), this.client.contacts().resolve(chat.peer(), true), secret));
        byte[] key = ChatCryptography.rekey(chat.current().key(), chatUuid, epoch, secret);
        this.writeDirect(chat, ChatMessageType.REKEY, null, null, new ChatContent(null, null, null, null, null, seals, epoch, null));
        this.putDirect(chat.withKey(epoch, key));
        return epoch;
    }

    /**
     * Seals a rekey's secret to an account's current generation.
     *
     * @param chatUuid The chat.
     * @param epoch The epoch the rekey starts.
     * @param account The account.
     * @param state The account's verified state.
     * @param secret The secret.
     * @return The seal.
     * @throws SocialboxException If the account has no generation yet.
     */
    private static ChatRekeySeal sealRekey(UUID chatUuid, long epoch, PeerAddress account, AccountState state, byte[] secret)
    {
        Generation generation = state.getCurrentGeneration();
        if(generation == null)
        {
            throw new CryptographyException(account + " has no encryption key");
        }

        return ChatCryptography.sealRekey(chatUuid, epoch, account, generation, secret);
    }

    /**
     * Rekeys every active direct chat on a virtual thread, after the account started a new generation. A chat whose
     * rekey fails keeps its key until its next regular rekey.
     */
    public void rekeyDirectChats()
    {
        Thread.ofVirtual().name("socialbox-rekey").start(() ->
        {
            try
            {
                for(DirectChat chat : this.listDirectChats())
                {
                    if(DirectChat.ACTIVE.equals(chat.state()))
                    {
                        this.tryRekey(chat.chatUuid());
                    }
                }
            }
            catch(RuntimeException e)
            {
                // The chats could not be read, so their regular rekeys follow
            }
        });
    }

    /**
     * Rekeys a direct chat, leaving a failure to its next regular rekey.
     *
     * @param chatUuid The chat.
     */
    private void tryRekey(UUID chatUuid)
    {
        try
        {
            DirectChat chat = this.getDirect(chatUuid);
            if(chat != null && !this.isPeerGone(chat))
            {
                this.rekeyDirect(chatUuid);
            }
        }
        catch(RuntimeException e)
        {
            // Tried again with the next event
        }
    }

    /**
     * Brings the direct chats up to date. It pulls the account's relay after this device's position, opens and checks
     * every event (sealed under a key of the chat, signed by a session of one of its two accounts, allowed by the
     * rules), folds it, and acknowledges the position so the server can forget what every device stored. A device whose
     * position is older than the relay's floor missed events and asks the account's other devices for them.
     *
     * @return The events applied, oldest first.
     */
    public synchronized List<ChatMessage> syncDirect()
    {
        int limit = ProtocolConstant.MAX_PAGE.getInt();
        List<ChatMessage> applied = new ArrayList<>(this.retryUnopened());
        while(true)
        {
            UpdatePage page = this.client.updates().poll(List.of(UpdateCursor.of(UpdateStreams.DIRECT, this.directCursor)), null, limit).streams()
                    .getFirst();
            List<ChatEnvelope> envelopes = page.items().stream().map(item -> Codec.convert(item, ChatEnvelope.class)).toList();
            DirectPull pull = new DirectPull(envelopes, page.cursor(), page.more(), page.floor() == null ? 0 : Math.min(page.floor(), page.cursor()));
            if(this.directCursor < pull.floor())
            {
                this.requestHandoff(this.directCursor);
                this.directCursor = pull.floor();
            }

            applied.addAll(this.applyEnvelopes(pull.envelopes().stream().filter(envelope ->
            {
                DirectChat chat = this.getDirect(envelope.chatUuid());
                return chat == null || !this.client.contacts().isBlocked(chat.peer());
            }).map(envelope -> new KeptDirectEvent(envelope, null)).toList(), false));
            applied.addAll(this.retryUnopened());
            this.directCursor = Math.max(this.directCursor, pull.cursor());
            if(!pull.envelopes().isEmpty())
            {
                long ackable = this.ackablePosition(pull.envelopes());
                if(ackable > this.directAcked)
                {
                    this.recordArrivals(pull.envelopes());
                    this.call(StandardMethod.CHATS_ACK, parameters("position", ackable), Boolean.class);
                    this.directAcked = ackable;
                }
            }

            if(!pull.more())
            {
                return applied;
            }
        }
    }

    /**
     * Brings the direct chats back to where the attached history left them, for a client that starts again. The next
     * {@link #syncDirect()} continues from there. Call it before anything else reads the direct chats.
     *
     * @param limit The most events to read, the newest ones.
     * @param since When an event was received to be returned, in milliseconds.
     * @return The events received since then, oldest first.
     */
    public synchronized List<ChatMessage> restoreKept(int limit, long since)
    {
        LocalHistory history = this.client.getHistory();
        List<ChatMessage> received = new ArrayList<>();
        if(history == null || !history.has(UpdateStreams.DIRECT))
        {
            return received;
        }

        for(ArchiveRecord kept : history.archive(UpdateStreams.DIRECT).before(Long.MAX_VALUE, limit).reversed())
        {
            List<ChatMessage> applied = this.applyEnvelopes(List.of(Codec.decode(Encoding.MSGPACK, kept.object(), KeptDirectEvent.class)), false);
            if(kept.time() >= since)
            {
                received.addAll(applied);
            }
        }

        this.directCursor = Math.max(this.directCursor, history.getCursors().getOrDefault(UpdateStreams.DIRECT, 0L));
        return received;
    }

    /**
     * Returns the id of an event in the arrival ledger and in a kept history. Event ids count per chat, so it covers both
     * the chat and the event, and no other sender can take it.
     *
     * @param envelope The event.
     * @return The id.
     */
    public static String arrivalId(ChatEnvelope envelope)
    {
        byte[] ids = ByteBuffer.allocate(32).putLong(envelope.chatUuid().getMostSignificantBits()).putLong(envelope.chatUuid().getLeastSignificantBits())
                .putLong(envelope.eventUuid().getMostSignificantBits()).putLong(envelope.eventUuid().getLeastSignificantBits()).array();
        return Base64Url.encode(Arrays.copyOf(Cryptography.hash(ids), 16));
    }

    /**
     * Adds received events to the arrival ledger, under the day they were received.
     *
     * @param envelopes The events.
     */
    private void recordArrivals(List<ChatEnvelope> envelopes)
    {
        long fits = ProtocolConstant.MAX_CONTENT_SIZE.getValue() / 48;
        this.client.inbox().addArrivals(ARRIVALS, InboxMethods.arrivalDay(System.currentTimeMillis()), envelopes.stream().map(ChatsMethods::arrivalId).toList(),
                (int) Math.min(MAX_ARRIVALS_PER_DAY, fits));
    }

    /**
     * Returns the arrival ledger of direct chats, by UTC day number, as the ids ({@link #arrivalId}) of the events any
     * device of the account received that day. Days no server keeps events of any more are dropped.
     *
     * @return The ledger.
     */
    public Map<Long, List<String>> listArrivals()
    {
        this.client.inbox().expireArrivals(ARRIVALS, System.currentTimeMillis() - ARRIVALS_KEPT);
        Map<Long, List<String>> ledger = new HashMap<>();
        this.client.sync().getAll(ARRIVALS).forEach((day, value) -> ledger.put(Long.parseLong(day), InboxMethods.decodeArrivals(value)));
        return ledger;
    }

    /**
     * Determines the highest direct-message stream position that can be acknowledged while accounting for
     * envelopes that cannot yet be opened and any cursor retained by local history.
     *
     * @param envelopes the direct chat envelopes to inspect for unopened messages that may delay acknowledgement
     * @return the highest sequence position that is safe to acknowledge
     */
    private long ackablePosition(List<ChatEnvelope> envelopes)
    {
        long now = System.currentTimeMillis();
        for(ChatEnvelope envelope : envelopes)
        {
            DirectChat chat = this.getDirect(envelope.chatUuid());
            if((chat == null || chat.key(envelope.epoch()) == null) && this.unopened.size() < MAX_UNOPENED)
            {
                this.unopened.putIfAbsent(envelope.seq(), new Unopened(envelope, now, 0, 0));
            }
        }

        this.unopened.values().removeIf(held -> now - held.since() > UNOPENED_HOLD);
        long ackable = this.unopened.isEmpty() ? this.directCursor : Math.min(this.directCursor, this.unopened.firstKey() - 1);
        LocalHistory history = this.client.getHistory();
        if(history != null)
        {
            history.flush();
            Long kept = history.getCursors().get(UpdateStreams.DIRECT);
            if(kept != null)
            {
                ackable = Math.min(ackable, kept);
            }
        }

        return ackable;
    }

    /**
     * Retries processing of previously unopened chat envelopes whose corresponding
     * direct chat and epoch key are now available.
     * <p>
     * Envelopes that can now be opened are removed from the unopened collection,
     * applied in batch, and returned as decoded chat messages. If no unopened
     * envelopes are ready, an empty list is returned.
     *
     * @return the chat messages produced from newly openable envelopes, or an empty list if none are ready
     */
    private List<ChatMessage> retryUnopened()
    {
        List<KeptDirectEvent> ready = new ArrayList<>();
        this.unopened.values().removeIf(held ->
        {
            DirectChat chat = this.getDirect(held.envelope().chatUuid());
            if(chat != null && (held.generation() > 0 ? this.client.peekKeyRing().getGeneration() >= held.generation() :
                    chat.candidates(held.envelope().epoch()).size() > held.tried()))
            {
                ready.add(new KeptDirectEvent(held.envelope(), null));
                return true;
            }

            return false;
        });
        return ready.isEmpty() ? List.of() : this.applyEnvelopes(ready, true);
    }

    /**
     * Represents a chat envelope that has not yet been opened.
     * <p>
     * Stores the envelope together with the time from which it has remained in the
     * unopened state.
     * {@code tried} is how many keys of its epoch failed to open it, so it is tried again only once more arrive.
     * {@code generation} is the account's generation a rekey waits for, 0 if a key of the chat is what is missing.
     */
    private record Unopened(ChatEnvelope envelope, long since, int tried, int generation)
    {
    }

    /**
     * Returns whether this device holds a generation, asking the server for one it has not seen.
     *
     * @param generation The generation.
     * @return True if it does.
     */
    private boolean holdsGeneration(int generation)
    {
        if(this.client.peekKeyRing().getGeneration() < generation)
        {
            try
            {
                this.client.invalidateOwnState();
                this.client.requireKeyRing();
            }
            catch(SocialboxException | CryptographyException | VerificationException e)
            {
                return false;
            }
        }

        return this.client.peekKeyRing().getGeneration() >= generation;
    }

    /**
     * Returns this device's position in the account's direct chat relay.
     *
     * @return The position.
     */
    public synchronized long getDirectCursor()
    {
        return this.directCursor;
    }

    /**
     * Applies the supplied chat envelopes to the local direct chat state and returns the valid messages that were accepted.
     *
     * @param received the events to cache, open unless another device did, validate, and apply
     * @param retried whether they were held before, so they were already noted as relayed
     * @return the list of chat messages successfully opened, verified, accepted by chat rules, and applied
     */
    private List<ChatMessage> applyEnvelopes(List<KeptDirectEvent> received, boolean retried)
    {
        List<ChatMessage> applied = new ArrayList<>();
        for(KeptDirectEvent item : received)
        {
            ChatEnvelope envelope = item.envelope();
            DirectChat chat = this.getDirect(envelope.chatUuid());
            List<byte[]> keys = chat == null || envelope.sealed() == null ? List.of() : chat.candidates(envelope.epoch());
            DirectEvent event = chat == null ? null : item.event();
            byte[] openedBy = null;
            for(byte[] key : keys)
            {
                try
                {
                    event = ChatCryptography.open(key, envelope);
                    openedBy = key;
                    break;
                }
                catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
                {
                    // Sealed under another key of the epoch, or not by a participant
                }
            }

            this.noteRelayed(event == null ? item : KeptDirectEvent.opened(envelope, event), retried);
            if(event == null && envelope.sealed() == null)
            {
                continue;
            }

            if(event == null)
            {
                // Held until a rekey this device has not seen yet brings a key that opens it, never acknowledged as kept
                if(envelope.seq() > this.directAcked && this.unopened.size() < MAX_UNOPENED)
                {
                    this.unopened.putIfAbsent(envelope.seq(), new Unopened(envelope, System.currentTimeMillis(), keys.size(), 0));
                }

                continue;
            }

            ChatMessage message = event.message();
            if(message == null || !ChatMessage.direct(chat.chatUuid()).equals(message.chat()) || !message.verifySignature() ||
                    !message.matches(ChatMessage.encode(event.content())))
            {
                continue;
            }

            AuthorStatus author = this.directAuthor(chat, message);
            if(author == AuthorStatus.UNAVAILABLE)
            {
                // Checked again with the next sync and never acknowledged meanwhile, because the server would forget it
                if(this.unopened.size() >= MAX_UNOPENED)
                {
                    throw new TransportException("The server of " + message.author() + " does not answer, and no more events can be held");
                }

                this.unopened.putIfAbsent(envelope.seq(), new Unopened(envelope, System.currentTimeMillis(), 0, 0));
                continue;
            }

            if(author == null)
            {
                continue;
            }

            ChatCache cache = this.caches.computeIfAbsent(message.chat(), name -> new ChatCache(CACHE_CAPACITY));
            if(ChatRules.checkDirect(Set.of(this.self(), chat.peer()), message, event.content(), cache.target(message.targetUuid())) != null)
            {
                continue;
            }

            switch(message.type())
            {
                case JOIN ->
                {
                    if(DirectChat.PENDING.equals(chat.state()) && message.author().equals(chat.peer()))
                    {
                        this.putDirect(chat.withState(DirectChat.ACTIVE));
                    }
                }
                case REKEY ->
                {
                    if(event.content().epoch() != envelope.epoch() + 1)
                    {
                        continue;
                    }

                    if(openedBy == null)
                    {
                        break;
                    }

                    ChatRekeySeal seal = event.content().seals().stream().filter(sealed -> this.self().equals(sealed.seal().recipient())).findFirst().orElseThrow();
                    if(!this.holdsGeneration(seal.generation()))
                    {
                        if(envelope.seq() > this.directAcked && this.unopened.size() < MAX_UNOPENED)
                        {
                            this.unopened.putIfAbsent(envelope.seq(), new Unopened(envelope, System.currentTimeMillis(), 0, seal.generation()));
                        }

                        continue;
                    }

                    byte[] secret;
                    try
                    {
                        secret = ChatCryptography.openRekey(chat.chatUuid(), event.content().epoch(), seal, this.client.encryptionKeyPair(seal.generation()));
                    }
                    catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
                    {
                        continue;
                    }

                    this.putDirect(chat.withKey(event.content().epoch(), ChatCryptography.rekey(openedBy, chat.chatUuid(), event.content().epoch(), secret)));
                }
                default -> cache.apply(message, event.content(), envelope.seq(), author);
            }

            if(message.type() == ChatMessageType.MESSAGE)
            {
                this.typists.stopped(message.chat(), message.author(), message.time());
            }

            applied.add(message);
        }

        return applied;
    }

    /**
     * Notes that an event was relayed to this device, so it is not held as unopened and is not acknowledged again.
     *
     * @param event The event.
     * @param retried True if it was held as unopened before.
     */
    private void noteRelayed(KeptDirectEvent event, boolean retried)
    {
        synchronized(this.relayed)
        {
            if(retried)
            {
                String id = arrivalId(event.envelope());
                this.relayed.removeIf(noted -> arrivalId(noted.envelope()).equals(id));
            }

            this.relayed.add(event);
            while(this.relayed.size() > CACHE_CAPACITY)
            {
                this.relayed.removeFirst();
            }
        }
    }

    /**
     * Opens an event for the history this device keeps.
     *
     * @param envelope The event as the server relayed it.
     * @return The event, still sealed if this device lacks its key.
     */
    public KeptDirectEvent openDirect(ChatEnvelope envelope)
    {
        try
        {
            DirectChat chat = envelope.sealed() == null ? null : this.getDirect(envelope.chatUuid());
            for(byte[] key : chat == null ? List.<byte[]>of() : chat.candidates(envelope.epoch()))
            {
                try
                {
                    return KeptDirectEvent.opened(envelope, ChatCryptography.open(key, envelope));
                }
                catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
                {
                    // Sealed under another key of the epoch
                }
            }
        }
        catch(SocialboxException | CryptographyException | VerificationException e)
        {
            // The keys cannot be read now, so the event is opened before they are deleted
        }

        return new KeptDirectEvent(envelope, null);
    }

    /**
     * Deletes the keys of direct chats that a rekey replaced more than 30 days ago, after the history opened what it still
     * keeps sealed. {@link SocialboxClient#maintainSessions()} calls it.
     */
    public void expireDirectKeys()
    {
        long now = System.currentTimeMillis();
        List<DirectChat> due = this.listDirectChats().stream().filter(chat -> chat.withoutOldKeys(now) != chat).toList();
        LocalHistory history = this.client.getHistory();
        if(!due.isEmpty() && history != null)
        {
            history.openSealedDirect();
        }

        due.forEach(chat -> this.putDirect(chat.withoutOldKeys(now)));
    }

    /**
     * Returns what is known of the author of a direct chat's event. Only the two accounts hold the chat's key, so an event
     * sealed under it and signed in the peer's name is the peer's even once the account is gone and its log with it.
     *
     * @param chat The chat.
     * @param message The event's message, whose signature was checked.
     * @return The status, null if neither account signed it.
     */
    private AuthorStatus directAuthor(DirectChat chat, ChatMessage message)
    {
        if(!message.author().equals(chat.peer()) && !message.author().equals(this.self()))
        {
            return null;
        }

        return this.unlessUnreachable(message.author(), () -> this.isGenuine(message.author(), message.signer(), message.time()) ? AuthorStatus.VERIFIED :
                message.author().equals(chat.peer()) && this.client.contacts().isGone(message.author(), message.signer(), message.time()) ? AuthorStatus.DELETED : null);
    }

    /**
     * Checks whether the peer of a direct chat is still reachable, so the server can deliver messages to it. If it is not,
     * the peer's account is gone and the chat stays readable but nothing can be sent to it.
     *
     * @param chat The chat.
     */
    private void checkPeer(DirectChat chat)
    {
        try
        {
            this.client.contacts().resolve(chat.peer(), true);
        }
        catch(SocialboxException | CryptographyException | VerificationException e)
        {
            // Only the mark matters here, and the refused send is reported by the caller
        }
    }

    /**
     * Returns whether the account a direct chat is with no longer exists. The chat stays readable, and nothing can be sent
     * to it.
     *
     * @param chat The chat.
     * @return True if it is gone.
     */
    public boolean isPeerGone(DirectChat chat)
    {
        Contact peer = this.client.contacts().get(chat.peer());
        return peer != null && peer.isGone();
    }

    /**
     * Creates, validates, encrypts, and sends a direct chat message to the specified direct chat.
     * If the target message is not present in the local cache, a direct sync is attempted before validation.
     * The encrypted envelope is sent idempotently so repeated sends of the same event are de-duplicated by the server.
     *
     * @param chat the direct chat to which the message is sent
     * @param type the type of chat message to send
     * @param target the optional UUID of the target message or event associated with this message
     * @param replyTo the optional UUID of the message being replied to
     * @param content the content of the chat message
     * @return the created chat message that was sealed and submitted for delivery
     * @throws SocialboxException With PEER_NOT_FOUND if the peer's account is gone.
     */
    private ChatMessage writeDirect(DirectChat chat, ChatMessageType type, UUID target, UUID replyTo, ChatContent content)
    {
        if(this.isPeerGone(chat))
        {
            // An account that was only disabled answers again once it is enabled
            this.checkPeer(chat);
        }

        if(this.isPeerGone(chat))
        {
            throw new SocialboxException(StandardError.PEER_NOT_FOUND, "The account " + chat.peer() + " no longer exists");
        }

        ChatMessage message = ChatMessage.create(ChatMessage.direct(chat.chatUuid()), this.self(), type, target, replyTo, content, this.session());
        ChatCache cache = this.caches.computeIfAbsent(message.chat(), name -> new ChatCache(CACHE_CAPACITY));
        if(target != null && cache.target(target) == null)
        {
            this.syncDirect();
        }

        String refusal = ChatRules.checkDirect(Set.of(this.self(), chat.peer()), message, content, cache.target(target));
        if(refusal != null && type != ChatMessageType.JOIN)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, refusal);
        }

        DirectChat.DirectKey key = chat.current();
        ChatEnvelope envelope = ChatCryptography.seal(key.key(), chat.chatUuid(), key.epoch(), new DirectEvent(message, content));
        List<DirectChatResult> results = List.of(this.client.outbox().call(this.client, StandardMethod.CHATS_SEND_DIRECT,
                parameters("envelopes", List.of(envelope)), DirectChatResult[].class));
        if(!results.isEmpty() && results.getFirst().error() != 0)
        {
            StandardError error = CodedEnumInterface.fromCode(StandardError.class, results.getFirst().error());
            if(error == StandardError.RECIPIENT_NOT_FOUND)
            {
                this.checkPeer(chat);
            }

            if(this.isPeerGone(chat))
            {
                error = StandardError.PEER_NOT_FOUND;
            }

            throw new SocialboxException(error == null ? StandardError.RECIPIENT_REJECTED : error, results.getFirst().message());
        }

        if(type != ChatMessageType.REKEY && type != ChatMessageType.JOIN)
        {
            this.rekeyWhenDue(chat, key.epoch());
        }

        this.dropSentDraft(message);
        return message;
    }

    /**
     * Counts an event sealed under the chat's current key and, once the key reached its age or event limit, rekeys
     * the chat on a virtual thread, so a stolen key opens a bounded stretch of the chat. A failed rekey is tried again
     * with the next event.
     *
     * @param chat The chat.
     * @param epoch The epoch the event was sealed under.
     */
    private void rekeyWhenDue(DirectChat chat, long epoch)
    {
        boolean[] due = new boolean[1];
        this.sealed.compute(chat.chatUuid(), (uuid, count) ->
        {
            long[] next = count == null || count[0] != epoch ? new long[]{epoch, 0} : count;
            next[1]++;
            due[0] = next[1] >= DirectChat.REKEY_AFTER_EVENTS || chat.keyExpired(System.currentTimeMillis());
            if(due[0])
            {
                next[1] = 0;
            }

            return next;
        });

        if(due[0])
        {
            Thread.ofVirtual().name("socialbox-rekey").start(() -> this.tryRekey(chat.chatUuid()));
        }
    }

    /**
     * Returns an active direct chat with its keys, for the function sets that seal under them too (p2p calls).
     *
     * @param chatUuid The chat.
     * @return The chat.
     * @throws SocialboxException With NOT_FOUND if this account has no such active chat.
     */
    public DirectChat activeDirect(UUID chatUuid)
    {
        return this.requireActive(chatUuid);
    }

    /**
     * Returns a direct chat that can be written to, for the function sets that seal under its key (p2p calls).
     *
     * @param chatUuid The chat.
     * @return The chat.
     * @throws SocialboxException With NOT_FOUND if this account has no such writable chat.
     */
    private DirectChat requireWritable(UUID chatUuid)
    {
        DirectChat chat = this.getDirect(chatUuid);
        return chat != null && chat.initiator() && DirectChat.PENDING.equals(chat.state()) ? chat : this.requireActive(chatUuid);
    }

    /**
     * Returns an active direct chat, for the function sets that seal under its key (p2p calls).
     *
     * @param chatUuid The chat.
     * @return The chat.
     * @throws SocialboxException With NOT_FOUND if this account has no such active chat.
     */
    private DirectChat requireActive(UUID chatUuid)
    {
        DirectChat chat = this.getDirect(chatUuid);
        if(chat == null || !DirectChat.ACTIVE.equals(chat.state()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "No such active direct chat");
        }

        return chat;
    }

    /**
     * Asks the account's other devices for the direct chat events this device missed after a position.
     *
     * @param after The position.
     */
    private void requestHandoff(long after)
    {
        String id = Uuids.generate().toString();
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("session", this.sessionId());
        request.put("after", after);
        request.put("created", System.currentTimeMillis());
        this.client.sync().put(HANDOFF, id, Codec.encode(Encoding.MSGPACK, request));
    }

    /**
     * Asks the account's other devices for direct chat events the server did not give this device.
     *
     * @param ids The ids ({@link #arrivalId}).
     */
    public void requestEvents(List<String> ids)
    {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("session", this.sessionId());
        request.put("events", ids.stream().limit(MAX_REQUESTED_EVENTS).toList());
        request.put("created", System.currentTimeMillis());
        this.client.sync().put(HANDOFF, Uuids.generate().toString(), Codec.encode(Encoding.MSGPACK, request));
    }

    /**
     * Answers the account's other devices that asked for direct chat events this device holds. It packs them into a
     * temporary file of the account's own (sealed under the file's key, which travels in the sealed sync record) and
     * points the request at it.
     *
     * @return The requests answered.
     */
    public int answerHandoffs()
    {
        int answered = 0;
        for(Map.Entry<String, byte[]> record : this.client.sync().getAll(HANDOFF).entrySet())
        {
            Map<String, Object> request = Codec.decode(Encoding.MSGPACK, record.getValue(), new TypeReference<>() {});
            if(request.get("file") != null || this.sessionId().equals(request.get("session")))
            {
                continue;
            }

            Set<String> named = request.get("events") instanceof List<?> events ? events.stream().map(String::valueOf).collect(Collectors.toSet()) : null;
            long after = named == null ? ((Number) request.get("after")).longValue() : -1;
            Predicate<KeptDirectEvent> wanted = event -> named == null ? event.envelope().seq() > after : named.contains(arrivalId(event.envelope()));
            List<KeptDirectEvent> envelopes;
            synchronized(this.relayed)
            {
                envelopes = this.relayed.stream().filter(wanted).toList();
            }

            var history = this.client.getHistory();
            if(history != null && (named != null ? envelopes.size() < named.size() : envelopes.isEmpty() || envelopes.getFirst().envelope().seq() > after + 1))
            {
                List<KeptDirectEvent> kept = new ArrayList<>();
                for(var item : history.archive(UpdateStreams.DIRECT).latest())
                {
                    try
                    {
                        KeptDirectEvent event = Codec.decode(Encoding.MSGPACK, item.object(), KeptDirectEvent.class);
                        if(event != null && event.envelope() != null && wanted.test(event))
                        {
                            kept.add(event);
                        }
                    }
                    catch(RuntimeException ignored)
                    {
                        // Not an event
                    }
                }

                if(kept.size() > envelopes.size())
                {
                    kept.sort(Comparator.comparingLong(event -> event.envelope().seq()));
                    envelopes = kept;
                }
            }

            if(envelopes.isEmpty())
            {
                continue;
            }

            try
            {
                FileEntry file;
                Path temporary = Files.createTempFile("socialbox-handoff", ".bin");
                try
                {
                    Files.write(temporary, Codec.encode(Encoding.MSGPACK, envelopes));
                    file = this.client.files().upload(temporary, "chat-handoff", "application/octet-stream", null);
                }
                finally
                {
                    Files.deleteIfExists(temporary);
                }

                Map<String, Object> answer = new LinkedHashMap<>(request);
                answer.put("file", Codec.toMap(file.reference()));
                byte[] encoded = Codec.encode(Encoding.MSGPACK, answer);
                byte[] written = this.client.sync().update(HANDOFF, record.getKey(), current ->
                {
                    Map<?, ?> standing = current == null ? null : Codec.decode(Encoding.MSGPACK, current, Map.class);
                    return standing == null || standing.get("file") != null ? current : encoded;
                });
                if(!Arrays.equals(written, encoded))
                {
                    this.client.files().delete(List.of(file.reference().fileUuid()));
                    this.client.files().deleteEntry(file);
                    continue;
                }

                answered++;
            }
            catch(IOException e)
            {
                throw new UncheckedIOException(e);
            }
        }

        return answered;
    }

    /**
     * Completes this device's answered handoff requests. It downloads the events another device packed, applies them,
     * and deletes the temporary file and the request.
     *
     * @return The events applied.
     */
    public synchronized List<ChatMessage> completeHandoffs()
    {
        List<ChatMessage> applied = new ArrayList<>();
        for(Map.Entry<String, byte[]> record : this.client.sync().getAll(HANDOFF).entrySet())
        {
            Map<String, Object> request = Codec.decode(Encoding.MSGPACK, record.getValue(), new TypeReference<>() {});
            if(!this.sessionId().equals(request.get("session")) || request.get("file") == null)
            {
                continue;
            }

            FileReference reference = Codec.convert(request.get("file"), FileReference.class);
            byte[] packed;
            try
            {
                packed = this.client.files().downloadBytes(reference);
            }
            catch(SocialboxException e)
            {
                if(!e.is(StandardError.NOT_FOUND))
                {
                    throw e;
                }

                // The file is gone for good, and what is still missing is asked for again
                this.client.sync().delete(HANDOFF, record.getKey());
                continue;
            }

            List<KeptDirectEvent> envelopes = List.of(Codec.decode(Encoding.MSGPACK, packed, KeptDirectEvent[].class));
            applied.addAll(this.applyEnvelopes(envelopes, false));
            LocalHistory history = this.client.getHistory();
            if(history != null)
            {
                history.keepDirect(envelopes);
            }

            FileEntry entry = this.client.files().getEntry(reference.host(), reference.fileUuid());
            this.client.files().delete(List.of(reference.fileUuid()));
            if(entry != null)
            {
                this.client.files().deleteEntry(entry);
            }
            this.client.sync().delete(HANDOFF, record.getKey());
        }

        return applied;
    }

    /**
     * Follows chats live. Their new messages (and the account's direct chat events) are pushed as {@code chat.live}
     * events to the listener, typing as {@code chat.signal}. Streaming transports only; HTTP clients poll.
     *
     * @param chats The group chats.
     * @param direct Whether to follow the account's direct chats.
     * @param listener What hears the pushed events. A public chat's messages are handed over as served, so they are
     *                 checked with {@link #verify} or {@link #readServiceMessages} before they are shown.
     */
    public void subscribeLive(List<ChatAddress> chats, boolean direct, Consumer<ChatLive> listener)
    {
        this.subscribeLive(chats, direct, listener, null);
    }

    /**
     * Follows chats live, with typing signals too. Subscriptions are kept up by themselves from then on. Whenever a
     * connection serving one was opened again, the chats it served are subscribed again from where they stood, so the
     * server replays what was missed (see {@link #keepLive()}).
     *
     * @param chats The group chats.
     * @param direct Whether to follow the account's direct chats.
     * @param listener What hears the pushed messages; it replaces an earlier one.
     * @param signals What hears typing signals, may be null; it replaces an earlier one.
     * @throws SocialboxException If a subscription failed; it is tried again by itself.
     */
    public void subscribeLive(List<ChatAddress> chats, boolean direct, Consumer<ChatLive> listener, Consumer<ChatSignal> signals)
    {
        this.liveListener = listener;
        this.signalListener = signals;
        synchronized(this.liveLock)
        {
            Set<String> names = new HashSet<>();
            chats.forEach(chat -> names.add(chat.toString()));
            this.liveChats.retainAll(names);
            this.liveChats.addAll(names);
            this.liveDirect = direct;
        }

        this.startLiveWatcher();
        this.keepLive();
    }

    /**
     * Makes sure every chat followed live is subscribed on the connection that now serves it. A live subscription
     * lives on a connection. When one drops, or the client opened it again (a reconnect, which may happen silently
     * inside any call), the new connection (to the home server, another origin, or a private chat's anonymous session)
     * must subscribe again. Each chat is subscribed again from the position it reached, so the server replays what was
     * pushed in between. This runs by itself every few seconds while chats are followed; calling it costs nothing while
     * the connections hold.
     *
     * @return The chats subscribed again without a known position ({@code direct} for the direct chats). The caller
     *         catches up on them, since pushes in the gap were missed.
     * @throws SocialboxException If a subscription failed (the connection is gone, or the server refused it); the
     *                            rest were still made, and the failed ones are tried again on the next call.
     */
    public List<String> keepLive()
    {
        synchronized(this.liveLock)
        {
            // What a connection that was closed or opened again held is gone on the server with it
            synchronized(this.subscribed)
            {
                this.subscribed.keySet().removeIf(target -> !target.isConnected() || !Objects.equals(this.generations.get(target), target.getConnectionGeneration()));
            }

            RuntimeException failure = null;
            Map<SocialboxClient, List<UpdateCursor>> byClient = new IdentityHashMap<>();
            for(String name : List.copyOf(this.liveChats))
            {
                try
                {
                    ChatAddress chat = ChatAddress.parse(name);
                    SocialboxClient target = chat.isPrivate() ? this.privateSession(chat).getClient() : this.origin(chat);
                    long epoch = chat.isPrivate() ? this.privateSession(chat).current().epoch() : 0;
                    if(this.subscribed.getOrDefault(target, Set.of()).contains(name) && this.liveEpochs.getOrDefault(name, 0L) == epoch)
                    {
                        continue;
                    }

                    byClient.computeIfAbsent(target, key -> new ArrayList<>()).add(this.liveCursor(chat, this.liveCursors.get(name), StandardMethod.UPDATES_SUBSCRIBE));
                }
                catch(RuntimeException e)
                {
                    failure = addFailure(failure, e);
                }
            }

            if(this.liveDirect && !this.subscribed.getOrDefault(this.client, Set.of()).contains(DIRECT_TOPIC))
            {
                // The direct chats are pulled (pullDirect), so pushes only need to say that something came
                byClient.computeIfAbsent(this.client, key -> new ArrayList<>()).add(UpdateCursor.of(DIRECT_TOPIC, null));
            }

            List<String> renewed = new ArrayList<>(this.renewedLater);
            this.renewedLater.removeAll(renewed);
            for(Map.Entry<SocialboxClient, List<UpdateCursor>> entry : byClient.entrySet())
            {
                SocialboxClient target = entry.getKey();
                this.listening.computeIfAbsent(target, key ->
                {
                    UpdateListenerInterface heard = page -> this.onLivePage(key, page);
                    key.addUpdateListener(heard);
                    return heard;
                });

                // Read before subscribing, so a reconnect during the call makes the next check subscribe again
                long generation = target.getConnectionGeneration();
                int chunk = ProtocolConstant.UPDATES_MAX_STREAMS.getInt();
                List<UpdateCursor> cursors = entry.getValue();
                for(int from = 0; from < cursors.size(); from += chunk)
                {
                    List<UpdateCursor> part = cursors.subList(from, Math.min(cursors.size(), from + chunk));
                    try
                    {
                        for(UpdatePage position : target.updates().subscribe(part, null).streams())
                        {
                            if(!DIRECT_TOPIC.equals(position.stream()))
                            {
                                this.liveCursors.putIfAbsent(position.stream(), position.cursor());
                            }
                        }
                    }
                    catch(RuntimeException e)
                    {
                        failure = addFailure(failure, e);
                        if(e instanceof SocialboxException refused && refused.getError() == StandardError.ACCESS_INVALID)
                        {
                            // Rekeyed while this device was away. The next round subscribes with the new keys
                            part.stream().filter(cursor -> cursor.proof() != null).forEach(cursor -> this.readAgain(cursor.stream()));
                        }

                        continue;
                    }

                    Set<String> names = this.subscribed.computeIfAbsent(target, key -> ConcurrentHashMap.newKeySet());
                    for(UpdateCursor cursor : part)
                    {
                        names.add(cursor.stream());
                        if(cursor.proof() != null)
                        {
                            this.liveEpochs.put(cursor.stream(), cursor.proof().epoch());
                        }

                        if(!this.everSubscribed.add(cursor.stream()) && cursor.after() == null)
                        {
                            renewed.add(cursor.stream());
                        }
                    }
                }

                this.generations.put(target, generation);
            }

            // Clients that are gone (a private chat's anonymous session that was replaced) are no longer listened to
            synchronized(this.listening)
            {
                this.listening.entrySet().removeIf(entry ->
                {
                    if(entry.getKey().isConnected() || this.subscribed.containsKey(entry.getKey()))
                    {
                        return false;
                    }

                    entry.getKey().removeUpdateListener(entry.getValue());
                    this.generations.remove(entry.getKey());
                    return true;
                });
            }

            if(failure != null)
            {
                this.renewedLater.addAll(renewed);
                throw failure;
            }

            return renewed;
        }
    }

    /**
     * Keeps the live subscriptions up in the background, so a reconnect anywhere is followed by subscribing again
     * within a few seconds, without waiting for the caller's next {@link #keepLive()}.
     */
    private void startLiveWatcher()
    {
        synchronized(this.liveLock)
        {
            if(this.liveWatcher != null || this.closed)
            {
                return;
            }

            this.liveWatcher = Thread.ofVirtual().name("socialbox-chats-live").start(() ->
            {
                while(!this.closed)
                {
                    try
                    {
                        Thread.sleep(LIVE_CHECK_INTERVAL);
                    }
                    catch(InterruptedException e)
                    {
                        return;
                    }

                    try
                    {
                        this.renewedLater.addAll(this.keepLive());
                    }
                    catch(RuntimeException ignored)
                    {
                        // Tried again on the next round; callers of keepLive hear the failure
                    }
                }
            });
        }
    }

    /**
     * Creates an update cursor for the specified chat starting after the given update position.
     * For private chats, the cursor includes a session proof generated for the supplied method.
     * For non-private chats, a standard cursor is created without a proof.
     *
     * @param chat the chat address for which the live cursor is created
     * @param after the update position after which the cursor should start, or null if no lower bound is required
     * @param method the standard method used to generate the private chat proof when required
     * @return an update cursor for the specified chat and update position
     */
    private UpdateCursor liveCursor(ChatAddress chat, Long after, StandardMethod method)
    {
        if(chat.isPrivate())
        {
            return new UpdateCursor(chat.toString(), after, this.privateSession(chat).proof(method.getName(), SpaceCryptography.digestContainer(
                    chat.toString()), false), null);
        }

        return UpdateCursor.of(chat.toString(), after);
    }

    /**
     * Reads a private chat after a rekey, which fetches the keys this account has a slot for. The live watcher then subscribes
     * again from the position reached.
     *
     * @param chat The chat.
     */
    private void readAgain(String chat)
    {
        try
        {
            this.privateState(ChatAddress.parse(chat));
        }
        catch(SocialboxException | CryptographyException | VerificationException e)
        {
            // This account was removed or has no slot, or the origin is out of reach
        }
    }

    /**
     * Adds the specified exception to an existing failure as a suppressed exception,
     * or returns the specified exception when no existing failure is present.
     *
     * @param failure the existing failure to augment, or {@code null} if none exists
     * @param e the exception to add or return
     * @return the existing failure with the specified exception suppressed, or the specified exception if no existing failure was provided
     */
    private static RuntimeException addFailure(RuntimeException failure, RuntimeException e)
    {
        if(failure == null)
        {
            return e;
        }

        failure.addSuppressed(e);
        return failure;
    }

    /**
     * Handles an incoming live page update for either the direct topic or a subscribed live chat stream.
     * <p>
     * Ignores pages for non-direct streams that are not currently tracked as live chats. Processes signal
     * pages immediately through the signal handler. For non-direct live chat pages, validates cursor
     * progression, updates the stored cursor when the page is current, skips already seen pages, and
     * triggers catch-up processing when a cursor gap is detected. Delivers the page after any required
     * cursor handling has completed.
     *
     * @param target the client used to request catch-up data when a gap is detected
     * @param page the incoming live page update to process
     */
    private void onLivePage(SocialboxClient target, UpdatePage page)
    {
        String stream = page.stream();
        boolean direct = DIRECT_TOPIC.equals(stream);
        if(!direct && !this.liveChats.contains(stream))
        {
            return;
        }

        if(page.signal() != null)
        {
            if(ChatSignal.ENDED.equals(page.signal().type()) && !direct)
            {
                Set<String> names = this.subscribed.get(target);
                if(names != null)
                {
                    names.remove(stream);
                }

                Thread.ofVirtual().name("socialbox-chats-rekeyed").start(() -> this.readAgain(stream));
                return;
            }

            this.acceptSignal(page);
            return;
        }

        if(!direct)
        {
            boolean gap = false;
            synchronized(this.liveCursors)
            {
                Long known = this.liveCursors.get(stream);
                if(page.reset() || known == null || page.after() == known)
                {
                    if(known == null || page.reset() || page.cursor() > known)
                    {
                        this.liveCursors.put(stream, page.cursor());
                    }
                }
                else if(page.cursor() <= known)
                {
                    // Seen already
                    return;
                }
                else
                {
                    gap = true;
                }
            }

            if(gap)
            {
                this.catchUpLive(target, stream);
            }
        }

        this.deliverLive(page);
    }

    /**
     * Takes a typing signal that came on a stream, pushed or long polled ({@code updatesPoll} with
     * {@code signals_after}, which {@link net.nosial.socialbox.client.classes.UpdateStream} calls this with). It opens
     * and checks it ({@link #openSignal}), records the typist ({@link #getTypists}) and tells the signal listener of
     * {@link #subscribeLive}, if any.
     *
     * @param page The page that carries the signal.
     * @return The opened signal, null if it was dropped.
     */
    public ChatSignal acceptSignal(UpdatePage page)
    {
        if(page == null || page.signal() == null)
        {
            return null;
        }

        ChatSignal opened = this.openSignal(page.stream(), page.signal());
        if(opened == null || !ChatSignal.TYPING.equals(opened.type()))
        {
            return null;
        }

        this.typists.typing(opened.chat(), opened.from(), ProtocolConstant.CHATS_TYPING_TTL.getValue());
        Consumer<ChatSignal> signal = this.signalListener;
        if(signal != null)
        {
            signal.accept(opened);
        }

        return opened;
    }

    /**
     * Starts an asynchronous catch-up pass for a live chat stream when a cursor gap is detected.
     * Ensures that only one catch-up task is active per stream, polls update pages from the
     * last known live cursor, advances the cursor when received pages are contiguous, and
     * delivers any retrieved live updates. The catch-up stops when the stream is closed, no
     * known cursor is available, a non-contiguous page requires a later retry, there are no
     * more pages, the maximum number of catch-up pages is reached, or polling fails.
     *
     * @param target the client used to poll update pages for the live stream
     * @param stream the stream identifier representing the chat to catch up
     */
    private void catchUpLive(SocialboxClient target, String stream)
    {
        if(!this.catchingUp.add(stream))
        {
            return;
        }

        Thread.ofVirtual().name("socialbox-chats-catch-up").start(() ->
        {
            try
            {
                ChatAddress chat = ChatAddress.parse(stream);
                for(int round = 0; round < MAX_CATCH_UP_PAGES && !this.closed; round++)
                {
                    Long known = this.liveCursors.get(stream);
                    if(known == null)
                    {
                        return;
                    }

                    UpdatePage page = target.updates().poll(List.of(this.liveCursor(chat, known, StandardMethod.UPDATES_POLL)), null, null).streams().getFirst();
                    boolean contiguous;
                    synchronized(this.liveCursors)
                    {
                        Long now = this.liveCursors.get(stream);
                        contiguous = page.reset() || Objects.equals(now, page.after());
                        if(contiguous && (page.reset() || now == null || page.cursor() > now))
                        {
                            this.liveCursors.put(stream, page.cursor());
                        }
                    }

                    if(!page.items().isEmpty())
                    {
                        this.deliverLive(page);
                    }

                    if(contiguous && !page.more())
                    {
                        return;
                    }
                }
            }
            catch(RuntimeException ignored)
            {
                // The next gap, or the next subscription from the known position, catches up instead
            }
            finally
            {
                this.catchingUp.remove(stream);
            }
        });
    }

    /**
     * Delivers live chat updates from the supplied update page to the registered live listener.
     *
     * @param page update page containing the stream identifier, cursor, and items to deliver
     */
    private void deliverLive(UpdatePage page)
    {
        String stream = page.stream();
        boolean direct = DIRECT_TOPIC.equals(stream);
        Consumer<ChatLive> live = this.liveListener;
        if(live == null || page.items().isEmpty())
        {
            return;
        }

        if(direct)
        {
            live.accept(new ChatLive(stream, page.cursor(), List.of(), List.of(), page.items().stream().map(item -> Codec.convert(item,
                    ChatEnvelope.class)).toList()));
        }
        else if(ChatAddress.parse(stream).isPrivate())
        {
            live.accept(new ChatLive(stream, page.cursor(), List.of(), page.items().stream().map(item -> Codec.convert(item, SealedRecord.class))
                    .toList(), List.of()));
        }
        else
        {
            ChatChanges changes = Codec.convert(page.items().getFirst(), ChatChanges.class);
            for(ChatMessageView view : changes.messages())
            {
                if(view.message() != null && view.message().type() == ChatMessageType.MESSAGE)
                {
                    this.typists.stopped(stream, view.message().author(), view.message().time());
                }
            }

            live.accept(new ChatLive(stream, page.cursor(), changes.messages(), List.of(), List.of()));
        }
    }

    /**
     * Tells the people following a group chat live that this account is typing. In a public chat
     * the signal names this account; in a private chat it is sealed under the chat's current content key, so the
     * origin relays it without learning who types. Nothing is stored, so call it again
     * within {@link ProtocolConstant#CHATS_TYPING_TTL} while the user types; receivers forget a typist after that.
     *
     * @param chat The chat.
     */
    public void typing(ChatAddress chat)
    {
        if(chat.isPrivate())
        {
            PrivateSpaceSession<ChatRecord> session = this.privateSession(chat);
            SpaceSecrets current = session.current();
            byte[] key = SpaceCryptography.signalKey(SpaceType.CHAT, session.getNonce(), current);
            byte[] sealed = ChatCryptography.sealSignal(key, chat.toString(), current.epoch(), ChatTyping.create(
                    chat.toString(), this.self(), ChatSignal.TYPING, this.typingKey()));
            session.getClient().call(StandardMethod.CHATS_SIGNAL, parameters("chat", chat.toString(), "sealed", sealed, "proof", session.proof(
                    StandardMethod.CHATS_SIGNAL.getName(), SpaceCryptography.digestContainer(chat.toString()), false)), Boolean.class);
            return;
        }

        this.origin(chat).call(StandardMethod.CHATS_SIGNAL, parameters("chat", chat.toString()), Boolean.class);
    }

    /**
     * Tells the account's other devices and the peer that this account is typing in a direct chat, sealed under the
     * chat's current key; the peer's server (another domain's too) pushes it without storing it.
     *
     * @param chatUuid The chat.
     */
    public void typingDirect(UUID chatUuid)
    {
        DirectChat chat = this.requireActive(chatUuid);
        DirectChat.DirectKey key = chat.current();
        byte[] sealed = ChatCryptography.sealSignal(key.key(), ChatMessage.direct(chatUuid), key.epoch(), ChatTyping.create(
                ChatMessage.direct(chatUuid), this.self(), ChatSignal.TYPING, this.typingKey()));
        this.call(StandardMethod.CHATS_SIGNAL, parameters("chat_uuid", chatUuid, "sealed", sealed), Boolean.class);
    }

    /**
     * Returns the session key typing signals are signed with.
     */
    private SigningKeyPair typingKey()
    {
        SigningKeyPair keyPair = this.client.getIdentityKeyPair();
        if(keyPair == null)
        {
            throw new SocialboxException(StandardError.UNAUTHORIZED, "Only a session of the account signs its typing signals");
        }

        return keyPair;
    }

    /**
     * Returns who types in a chat now, as the live typing signals told, in the order they started; a typist is
     * forgotten once its signal's time to live passed or a message of its own arrived.
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @return The typists, never this account.
     */
    public List<PeerAddress> getTypists(String chat)
    {
        return this.typists.typists(chat);
    }

    /**
     * Opens a pushed signal. A public chat's names its member, and a private or direct chat's is opened with the chat's
     * key. Signals that do not open, are older than their time to live, name this account, or (direct chats) name
     * anyone but the peer, or a peer this account blocked, are dropped.
     *
     * @param stream The stream it was pushed on.
     * @param signal The signal.
     * @return The signal with its sender, null if dropped.
     */
    private ChatSignal openSignal(String stream, ChatSignal signal)
    {
        try
        {
            String chat = signal.chat();
            PeerAddress from;
            long time;
            if(DIRECT_TOPIC.equals(stream))
            {
                UUID directUuid = ChatMessage.parseDirect(chat);
                if(directUuid == null || signal.sealed() == null)
                {
                    return null;
                }

                DirectChat direct = this.getDirect(directUuid);
                byte[] key = direct == null ? null : direct.key(ChatCryptography.signalEpoch(signal.sealed()));
                if(key == null)
                {
                    return null;
                }

                ChatTyping typing = ChatCryptography.openSignal(key, chat, signal.sealed());
                if(!typing.from().equals(direct.peer()) || this.client.contacts().isBlocked(typing.from()) || !this.isSignedTyping(chat, typing))
                {
                    return null;
                }

                from = typing.from();
                time = typing.time();
            }
            else if(ChatAddress.parse(stream).isPrivate())
            {
                if(!stream.equals(chat) || signal.sealed() == null)
                {
                    return null;
                }

                PrivateSpaceSession<ChatRecord> session = this.privateSession(ChatAddress.parse(stream));
                long epoch = ChatCryptography.signalEpoch(signal.sealed());
                SpaceSecrets secrets = session.getSecrets().stream().filter(held -> held.epoch() == epoch).findFirst().orElse(null);
                if(secrets == null)
                {
                    return null;
                }

                ChatTyping typing = ChatCryptography.openSignal(SpaceCryptography.signalKey(SpaceType.CHAT, session.getNonce(), secrets), chat, signal.sealed());
                if(!this.isSignedTyping(chat, typing))
                {
                    // Another member holds the same key, so only the signature says who types
                    return null;
                }

                from = typing.from();
                time = typing.time();
            }
            else
            {
                if(!stream.equals(chat) || signal.from() == null)
                {
                    return null;
                }

                from = signal.from();
                time = System.currentTimeMillis();
            }

            long now = System.currentTimeMillis();
            long skew = ProtocolConstant.MAX_CLOCK_SKEW.getValue();
            if(from.equals(this.self()) || time > now + skew || time < now - ProtocolConstant.CHATS_TYPING_TTL.getValue() - skew)
            {
                return null;
            }

            return new ChatSignal(chat, from, signal.type(), signal.sealed());
        }
        catch(RuntimeException e)
        {
            // A signal that does not open is dropped; it is a courtesy
            return null;
        }
    }

    /**
     * Records how far the account read a chat, on every device (never seen by a server). Positions are coalesced, so a
     * chat's position is written at most once every few seconds, the newest one winning, since every write moves the
     * read collection's head that all devices of the account write too.
     *
     * @param chat The chat's address, or {@code direct:<hex chat id>}.
     * @param position The position ({@link ChatMessageView#seq()}) of the newest message read.
     */
    public void markRead(String chat, long position)
    {
        if(position <= this.getRead(chat))
        {
            return;
        }

        this.client.notifications().dismissRead(chat, position);
        long now = System.currentTimeMillis();
        long last = this.readWritten.getOrDefault(chat, 0L);
        if(now - last >= READ_INTERVAL && this.pendingReads.get(chat) == null)
        {
            this.readWritten.put(chat, now);
            this.writeRead(chat, position);
            return;
        }

        if(this.pendingReads.put(chat, Math.max(position, this.pendingReads.getOrDefault(chat, 0L))) == null)
        {
            // The first position held back schedules the write of whatever is newest by then
            long wait = Math.max(0, last + READ_INTERVAL - now);
            Thread.ofVirtual().name("socialbox-chats-read").start(() ->
            {
                long pause = wait;
                do
                {
                    try
                    {
                        Thread.sleep(pause);
                    }
                    catch(InterruptedException e)
                    {
                        Thread.currentThread().interrupt();
                        return;
                    }

                    this.flushRead(chat);
                    pause = READ_INTERVAL;
                }
                while(!this.closed && this.pendingReads.containsKey(chat));
            });
        }
    }

    /**
     * Flushes the pending read position for the specified chat, if one is queued.
     * <p>
     * Removes the pending read position, records the time of the write attempt, and
     * writes the read marker for the chat. If writing fails with a runtime exception,
     * the read position is kept for a future flush attempt.
     *
     * @param chat the chat identifier whose pending read position should be flushed
     */
    private void flushRead(String chat)
    {
        Long position = this.pendingReads.remove(chat);
        if(position == null)
        {
            return;
        }

        this.readWritten.put(chat, System.currentTimeMillis());
        try
        {
            this.writeRead(chat, position);
        }
        catch(RuntimeException e)
        {
            // Kept for the next round
            this.pendingReads.merge(chat, position, Math::max);
        }
    }

    /**
     * Records the read position for the specified chat if the supplied position is
     * greater than the currently stored value.
     * <p>
     * If an existing stored position is equal to or greater than the supplied
     * position, no update is performed. When concurrent updates occur, the greatest
     * read position is preserved.
     *
     * @param chat the chat identifier whose read position is being updated
     * @param position the read position to store
     */
    private void writeRead(String chat, long position)
    {
        byte[] stored = this.client.sync().get(READ, chat);
        if(stored != null && Codec.decode(Encoding.MSGPACK, stored, Long.class) >= position)
        {
            return;
        }

        // Another device may move it at the same time, and the furthest position wins
        this.client.sync().update(READ, chat, current -> current != null && Codec.decode(Encoding.MSGPACK, current, Long.class) >= position ? current : Codec.encode(Encoding.MSGPACK, position));
    }

    /**
     * Saves the unsent text of a chat for every device of the account. Without a text and an answered message the draft is
     * deleted. Sending a message to the chat deletes it too.
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @param text The text, may be null.
     * @param replyTo The message it answers, may be null.
     */
    public void saveDraft(String chat, String text, UUID replyTo)
    {
        if(!ChatMessage.isDirect(chat))
        {
            ChatAddress.parse(chat);
        }

        if((text == null || text.isEmpty()) && replyTo == null)
        {
            this.deleteDraft(chat);
            return;
        }

        this.client.sync().put(DRAFTS, chat, Codec.encode(Encoding.MSGPACK, new ChatDraft(text, replyTo, System.currentTimeMillis())));
    }

    /**
     * Returns the unsent text of a chat.
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @return The draft, null if there is none.
     */
    public ChatDraft getDraft(String chat)
    {
        byte[] value = this.client.sync().get(DRAFTS, chat);
        return value == null ? null : Codec.decode(Encoding.MSGPACK, value, ChatDraft.class);
    }

    /**
     * Returns the account's chat drafts.
     *
     * @return The drafts by chat.
     */
    public Map<String, ChatDraft> listDrafts()
    {
        Map<String, ChatDraft> drafts = new HashMap<>();
        this.client.sync().getAll(DRAFTS).forEach((chat, value) -> drafts.put(chat, Codec.decode(Encoding.MSGPACK, value, ChatDraft.class)));
        return drafts;
    }

    /**
     * Deletes a chat's draft on every device.
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @return True if there was one.
     */
    public boolean deleteDraft(String chat)
    {
        return this.client.sync().delete(DRAFTS, chat);
    }

    private void dropSentDraft(ChatMessage message)
    {
        try
        {
            if(message.type() == ChatMessageType.MESSAGE && this.client.sync().get(DRAFTS, message.chat()) != null)
            {
                this.deleteDraft(message.chat());
            }
        }
        catch(RuntimeException e)
        {
            // The message is sent, so a draft left behind is no reason to report a failure
        }
    }

    /**
     * Returns how far the account read a chat.
     *
     * @param chat The chat's address, or {@code direct:<hex chat id>}.
     * @return The position, 0 if never read.
     */
    public long getRead(String chat)
    {
        byte[] value = this.client.sync().get(READ, chat);
        long stored = value == null ? 0 : Codec.decode(Encoding.MSGPACK, value, Long.class);
        return Math.max(stored, this.pendingReads.getOrDefault(chat, 0L));
    }


    /**
     * Returns whether a sender may alert this account about a message of a chat it follows. A host speaks for the
     * public chats of its domain, whose messages it can read. In a private chat only a current member does.
     *
     * @param chat The chat.
     * @param sender The alert's verified sender.
     * @return True if it may.
     */
    boolean mayAlert(ChatAddress chat, PeerAddress sender)
    {
        if(this.getSubscription(chat) == null)
        {
            return false;
        }

        return chat.isPrivate() ? !sender.isHost() && isMember(this.privateState(chat).roleOf(sender)) : sender.isHost() && sender.domain().equals(chat.domain());
    }

    /**
     * Returns a message's position in a chat.
     *
     * @param chat The chat.
     * @param messageUuid The message.
     * @return The position, 0 if the message is not there (any more).
     */
    long positionOf(ChatAddress chat, UUID messageUuid)
    {
        List<ChatMessageView> views = chat.isPrivate() ? this.readPrivate(chat).messages() : this.getMessages(chat, List.of(messageUuid));
        return views.stream().filter(view -> view.message() != null && messageUuid.equals(view.message().messageUuid()) && !view.deleted())
                .mapToLong(ChatMessageView::seq).findFirst().orElse(0);
    }

    /**
     * Returns whether the specified role is considered a member of a private chat.
     *
     * @param role The role to check.
     * @return True if the role is OWNER, ADMIN, or MEMBER; false otherwise.
     */
    private static boolean isMember(SpaceRole role)
    {
        return role == SpaceRole.OWNER || role == SpaceRole.ADMIN || role == SpaceRole.MEMBER;
    }
    /**
     * Registers what chats do with the actions of their notifications, which is joining or declining the public chat an
     * invitation names.
     *
     * @param notifications The notifications.
     */
    public void registerCommands(NotificationsMethods notifications)
    {
        notifications.registerCommand(NotificationCommand.CHAT_JOIN.getName(), entry -> this.join(this.linked(entry, ChatAddress.class)));
        notifications.registerCommand(NotificationCommand.CHAT_DECLINE.getName(), entry -> this.append(this.linked(entry, ChatAddress.class), ChatEntryType.DECLINE, null, null, null, null, null));
    }

    /**
     * Writes a chat message to the specified chat, applying mention processing for message text,
     * validating private chat rules when needed, storing private messages locally, and sending
     * non-private messages to the chat origin.
     *
     * @param chat the chat address to write the message to
     * @param type the type of chat message to write
     * @param target the identifier of the message target, such as the message being edited or otherwise referenced
     * @param replyTo the identifier of the message being replied to, or {@code null} if the message is not a reply
     * @param typed the message content provided by the caller, or {@code null} if the message has no content
     * @return the created chat message
     */
    private ChatMessage write(ChatAddress chat, ChatMessageType type, UUID target, UUID replyTo, ChatContent typed)
    {
        // Addresses in the text are mentions, so the people named hear of it
        ChatContent mentioning = type == ChatMessageType.MESSAGE || type == ChatMessageType.EDIT ? ChatMentions.withMentions(typed) :
                typed;
        if(!chat.isPrivate())
        {
            return this.sendWithHead(chat, head ->
            {
                ChatContent content = mentioning == null ? null : mentioning.withLogHead(head);
                ChatMessage message = ChatMessage.create(chat.toString(), this.self(), type, target, replyTo, content, this.session());
                // The same signed message (the same id) goes every time, so the chat keeps it once
                this.client.outbox().call(this.origin(chat), StandardMethod.CHATS_SEND, parameters("chat", chat, "message",
                        message, "content", content == null ? null : ChatMessage.encode(content)), ChatMessageView.class);
                this.dropSentDraft(message);
                return message;
            });
        }

        PrivateChatView view = this.replayPrivate(chat, false);
        ChatContent content = mentioning == null ? null : mentioning.withLogHead(this.privateSession(chat).getLogHead());
        ChatMessage message = ChatMessage.create(chat.toString(), this.self(), type, target, replyTo, content, this.session());
        ChatCache cache = this.caches.get(chat.toString());
        String refusal = ChatRules.checkMessage(view.state().at(message.time()), message, content, cache == null ? null : cache.target(target), true);
        if(refusal != null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, refusal);
        }

        Standing standing = this.dueStanding(chat);
        this.putContent(chat, new ChatRecord(null, message, content, standing, this.passBeside(chat, standing), null));
        if(type == ChatMessageType.MESSAGE)
        {
            ChatRules.Target answered = cache == null || replyTo == null ? null : cache.target(replyTo);
            this.notifyPrivate(chat, view.state(), message, content, answered == null ? null : answered.author());
        }

        this.dropSentDraft(message);
        return message;
    }

    /**
     * Alerts the devices of the members a private chat message mentions, and of the author of the message it answers, with a
     * sealed {@code inbox.alert} from this account to each. The origin never reads a private chat, so the sender's
     * client tells them itself. Only current members are told, never this account or a bot; a member who blocked this account
     * never receives it (its server drops it). Sent in the background; an alert that cannot be sent is a courtesy
     * lost.
     */
    private void notifyPrivate(ChatAddress chat, ChatState state, ChatMessage message, ChatContent content, PeerAddress answered)
    {
        Map<PeerAddress, String> notified = new LinkedHashMap<>();
        if(answered != null)
        {
            notified.put(answered, NotificationCategory.CHAT_REPLY.getName());
        }

        for(PeerAddress mentioned : content == null ? List.<PeerAddress>of() : content.mentions())
        {
            notified.putIfAbsent(mentioned, NotificationCategory.CHAT_MENTION.getName());
        }

        notified.keySet().removeIf(account -> account.equals(this.self()) || account.isHost() || account.isBot() || !isMember(state.roleOf(account)));
        if(notified.isEmpty())
        {
            return;
        }

        String title = state.getSettings() == null ? null : state.getSettings().title();
        String text = content == null ? null : Markup.escape(NotificationContent.excerpt(content.text()));
        Hotlink link = Hotlink.item(chat, message.messageUuid());
        Map<PeerAddress, NotificationContent> alerts = new LinkedHashMap<>();
        notified.entrySet().stream().limit(MAX_PRIVATE_NOTIFIED).forEach(target -> alerts.put(target.getKey(), new NotificationContent(target.getValue(), title, text,
                1, link, false, List.of(NotificationAction.open()))));
        Thread.ofVirtual().name("socialbox-chats-notify").start(() ->
        {
            try
            {
                this.client.inbox().sendAlerts(alerts, chat.alertThread(), account -> this.passTo(chat, account));
            }
            catch(RuntimeException ignored)
            {
                // Only a courtesy is lost, because the members still see the message in the chat
            }
        });
    }

    /**
     * Returns the chat a genuine invitation carries, for showing it before answering.
     *
     * @param message The opened message.
     * @return The invitation, or null if the message is not a genuine chat invitation.
     */
    public ChatInvite readInvite(OpenedMessage message)
    {
        if(message.message().type() != InboxMessageType.CHAT_INVITE)
        {
            return null;
        }

        try
        {
            return this.openInvite(message, InboxMessageType.CHAT_INVITE);
        }
        catch(RuntimeException e)
        {
            return null;
        }
    }

    /**
     * Returns whether an invitation was answered already, on this device or another ({@link #invitationStatus}).
     *
     * @param message The opened invitation.
     * @return True if nothing is left to answer.
     */
    public boolean isAnswered(OpenedMessage message)
    {
        return message.message().type() == InboxMessageType.CHAT_INVITE && !this.invitationStatus(message).isOpen();
    }

    /**
     * Returns whether a chat message of the inbox is applied without asking the user. Declines always are,
     * and so is a direct invitation from someone this account already chats with (their device lost the chat and starts
     * it again, so it continues the same conversation).
     *
     * @param message The opened message.
     * @return True to apply it right away with {@link #answer}.
     */
    public boolean answersItself(OpenedMessage message)
    {
        if(!message.entry().verification().isVerified())
        {
            return false;
        }

        return switch(message.message().type())
        {
            case CHAT_DECLINE -> true;
            case CHAT_INVITE ->
            {
                ChatInvite invite = this.readInvite(message);
                if(invite == null || invite.type() != ChatType.DIRECT || !this.invitationStatus(message).isOpen())
                {
                    yield false;
                }

                yield (invite.alias() == null && this.listDirectChatsWith(message.message().from()).stream().anyMatch(chat -> chat.alias() == null &&
                        DirectChat.ACTIVE.equals(chat.state()))) || this.isTrustedInvite(message);
            }
            default -> false;
        };
    }

    /**
     * Returns whether an invitation is a trusted bot's, meaning a direct chat from a bot this account handed a trust
     * grant with the {@code chats} scope, which still holds by this account's own records ({@code core.issued}, checked
     * against this account's log). Its server registered the chat already; the devices take it without asking and show
     * it as a notification, never as a question.
     *
     * @param message The opened invitation.
     * @return True if trusted.
     */
    public boolean isTrustedInvite(OpenedMessage message)
    {
        PeerAddress inviter = message.message().from();
        if(message.message().type() != InboxMessageType.CHAT_INVITE || !message.entry().verification().isVerified() || !inviter.isBot())
        {
            return false;
        }

        ChatInvite invite = this.readInvite(message);
        if(invite == null || invite.type() != ChatType.DIRECT || (invite.alias() != null && !invite.alias().isWellFormed()))
        {
            return false;
        }

        TrustGrant issued = this.grantTo(inviter);
        return issued != null && issued.has(TrustScope.CHATS);
    }

    /**
     * Returns the grant this account handed a bot, by its own records and checked against its own log.
     *
     * @param bot The bot.
     * @return The grant, null if the bot holds none that is valid.
     */
    private TrustGrant grantTo(PeerAddress bot)
    {
        TrustGrant issued = this.client.contacts().issued(bot);
        if(issued == null || !bot.equals(issued.grantee()) || !this.self().equals(issued.grantor()))
        {
            return null;
        }

        try
        {
            return issued.check(this.client.contacts().resolve(this.self()), System.currentTimeMillis(), ProtocolConstant.MAX_CLOCK_SKEW.getValue()) ==
                    GrantStatus.VALID ? issued : null;
        }
        catch(SocialboxException | VerificationException | CryptographyException e)
        {
            return null;
        }
    }

    /**
     * Answers a chat message of the inbox. It accepts or declines an invitation, or applies new keys or a declined
     * chat.
     *
     * @param message The opened message.
     * @param accept False to decline an invitation.
     * @return The chat joined, as a chat address, {@code direct:<uuid>} for a direct chat, or null if none results.
     */
    public String answer(OpenedMessage message, boolean accept)
    {
        return switch(message.message().type())
        {
            case CHAT_INVITE ->
            {
                if(accept)
                {
                    yield this.acceptInvite(message);
                }

                this.declineInvite(message);
                yield null;
            }
            case CHAT_DECLINE ->
            {
                this.applyDecline(message);
                yield null;
            }
            default -> throw new SocialboxException(StandardError.BAD_REQUEST, "Not a chat message");
        };
    }

    /**
     * Opens and validates a chat invite contained in the supplied opened message.
     *
     * The message must match the expected inbox message type, have a verified entry,
     * contain a decodable chat invite, include a non-null invite type, and, when an
     * inviter is specified, the inviter must match the message sender.
     *
     * @param message the opened message containing the invite content and verification details
     * @param type the expected inbox message type for the invite
     * @return the validated chat invite extracted from the message
     * @throws SocialboxException if the message type is incorrect, the entry is not verified,
     *         the invite content is missing or invalid, or the inviter does not match the sender
     */
    @Override
    protected ChatInvite openInvite(OpenedMessage message, InboxMessageType type)
    {
        if(message.message().type() != type || !message.entry().verification().isVerified())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Not a genuine " + type.getName() + " message");
        }

        ChatInvite invite = Codec.convert(message.message().content(), ChatInvite.class);
        if(invite == null || invite.type() == null || (invite.inviter() != null && !invite.inviter().equals(message.message().from())))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The message carries no chat");
        }

        return invite;
    }

    /**
     * Determines whether the specified typing event is a signed and genuine typing
     * signal for the given chat.
     *
     * @param chat the chat identifier expected to match the typing event
     * @param typing the typing event to validate
     * @return true if the typing event belongs to the specified chat, is a typing
     * signal, has a valid signature, and is genuine; false otherwise
     */
    private boolean isSignedTyping(String chat, ChatTyping typing)
    {
        return chat.equals(typing.chat()) && ChatSignal.TYPING.equals(typing.type()) && typing.verifySignature() &&
                this.isGenuine(typing.from(), typing.signer(), typing.time(), false);
    }

    /**
     * Retrieves the direct chat associated with the specified chat UUID.
     *
     * @param chatUuid the UUID of the direct chat to retrieve
     * @return the decoded direct chat, or null if no direct chat is found
     */
    private DirectChat getDirect(UUID chatUuid)
    {
        byte[] value = this.client.sync().get(DIRECT, chatUuid.toString());
        return value == null ? null : Codec.decode(Encoding.MSGPACK, value, DirectChat.class);
    }

    /**
     * Stores a direct chat, merged into the copy another device may have written meanwhile, so no device loses a key
     * or a state change of another (refetch, merge and retry).
     *
     * @param chat the direct chat to store
     */
    private void putDirect(DirectChat chat)
    {
        this.client.sync().update(DIRECT, String.valueOf(chat.chatUuid()), current -> Codec.encode(Encoding.MSGPACK,
                current == null ? chat : chat.merge(Codec.decode(Encoding.MSGPACK, current, DirectChat.class))));
    }

    /**
     * Returns the current client session identifier as a string.
     *
     * @return the string representation of the current session UUID
     */
    private String sessionId()
    {
        UUID uuid = this.client.getSessionInfo().sessionUuid();
        return uuid.toString();
    }

    /**
     * Closes the private chats' sessions.
     */
    public void close()
    {
        this.closed = true;
        Thread watcher = this.liveWatcher;
        if(watcher != null)
        {
            watcher.interrupt();
        }

        for(String chat : List.copyOf(this.pendingReads.keySet()))
        {
            try
            {
                this.flushRead(chat);
            }
            catch(RuntimeException ignored)
            {
                // The connection is gone, so the position is lost, like any unsent change
            }
        }

        this.closeSessions();
    }

    /**
     * Asks to join a chat that takes members by invitation. A public one is asked at its origin, whose managers answer
     * with an invitation; a private one is asked of a member (typically whoever shared it) with a {@code chats.request}
     * message, since its origin knows no members.
     *
     * @param chat The chat.
     * @param note A note, may be null.
     * @param member For a private chat, the member to ask; ignored for a public one.
     */
    public void requestJoin(ChatAddress chat, String note, PeerAddress member)
    {
        if(!chat.isPrivate())
        {
            this.origin(chat).call(StandardMethod.CHATS_REQUEST_JOIN, parameters("chat", chat, "note", note), Boolean.class);
            return;
        }

        this.requestPrivateJoin(chat, note, member, InboxMessageType.CHAT_REQUEST, "chat");
    }

    /**
     * Lists the requests to join a public chat, for those who manage its members.
     *
     * @param chat The chat.
     * @param page The page, from 1.
     * @return The page.
     */
    public Page<JoinRequest> listRequests(ChatAddress chat, int page)
    {
        return this.origin(chat).call(StandardMethod.CHATS_LIST_REQUESTS, parameters("chat", chat, "page", page), new TypeReference<>() {});
    }

    /**
     * Dismisses a request to join a public chat without inviting.
     *
     * @param chat The chat.
     * @param account The account that asked.
     * @return True if there was such a request.
     */
    public boolean deleteRequest(ChatAddress chat, PeerAddress account)
    {
        return this.origin(chat).call(StandardMethod.CHATS_DELETE_REQUEST, parameters("chat", chat, "address", account), Boolean.class);
    }

    @Override
    protected ChatState appendGovernance(ChatAddress chat, String type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long until, byte[] secret)
    {
        return this.appendPrivate(chat, ChatEntryType.valueOf(type), target, role, permissions, null, null, until, secret);
    }

    @Override
    protected ChatRecord rekeyRecord(ChatAddress chat, SpaceState<?, ?, ?> state, byte[] epochKeys)
    {
        ChatEntry entry = ChatEntry.create(chat, (ChatState) state, ChatEntryType.REKEY, this.self(), null, null, null, null, null, 0, epochKeys, this.session());
        ((ChatState) state).apply(entry);
        Standing standing = this.client.getOwnStanding();
        return new ChatRecord(entry, null, null, standing, this.passBeside(chat, standing), null);
    }

    @Override
    protected void appendPublic(ChatAddress chat, String type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long until)
    {
        this.append(chat, ChatEntryType.valueOf(type), target, role, permissions, null, null, until);
    }

    @Override
    protected boolean keepsHistory(SpaceState<?, ?, ?> state)
    {
        return state.getSettings() == null || ((ChatSettings) state.getSettings()).history();
    }

    @Override
    protected InboxMessageType inviteType()
    {
        return InboxMessageType.CHAT_INVITE;
    }

    @Override
    protected Object invite(ChatAddress chat, byte[] nonce, List<SpaceSecrets> secrets, List<HostKey> hostKeys, AccountLogHead head, SpaceRole offered, byte[] ownerSecret, List<SpacePermission> permissions)
    {
        return new ChatInvite(ChatType.PRIVATE, chat, null, null, 0, nonce, secrets, hostKeys, head, offered, ownerSecret, this.self(), null, permissions);
    }

    @Override
    protected ChatSubscription joinedSubscription(ChatAddress chat, AccountLogHead head, byte[] nonce, List<SpaceSecrets> secrets)
    {
        return new ChatSubscription(chat, System.currentTimeMillis(), head, nonce, secrets, null);
    }

    @Override
    protected List<SpaceSecrets> invitedSecrets(OpenedMessage opened, ChatAddress chat, byte[] nonce)
    {
        ChatInvite invite = this.openInvite(opened, InboxMessageType.CHAT_INVITE);
        return invite.type() == ChatType.PRIVATE && chat.equals(invite.chat()) && invite.secrets() != null && Arrays.equals(nonce, invite.nonce()) ? invite.secrets() : null;
    }
}
