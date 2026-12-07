package net.nosial.socialbox.client.methods;

import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.ChatMentions;
import net.nosial.socialbox.classes.ChatRules;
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
import net.nosial.socialbox.client.classes.Retries;
import net.nosial.socialbox.client.interfaces.UpdateListenerInterface;
import net.nosial.socialbox.client.enums.InvitationStatus;
import net.nosial.socialbox.client.objects.chats.DirectChatView;
import net.nosial.socialbox.client.objects.chats.PrivateChatView;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.client.objects.inbox.SendResult;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.Encoding;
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
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.enums.notifications.NotificationCommand;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.interfaces.CodedEnumInterface;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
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
import net.nosial.socialbox.objects.chats.ChatRosterBatch;
import net.nosial.socialbox.objects.chats.ChatServiceMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatSignal;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.chats.ChatSubscription;
import net.nosial.socialbox.objects.chats.ChatTyping;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.chats.DirectChatInfo;
import net.nosial.socialbox.objects.chats.DirectChatResult;
import net.nosial.socialbox.objects.chats.DirectEvent;
import net.nosial.socialbox.objects.chats.DirectPull;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.inbox.NotificationLink;
import net.nosial.socialbox.objects.spaces.JoinRequest;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class ChatsMethods extends AbstractSpaceMethods
{
    public static final String SUBSCRIPTIONS = FunctionSet.CHATS.collection("subscriptions");
    public static final String DIRECT = FunctionSet.CHATS.collection("direct");
    public static final String READ = FunctionSet.CHATS.collection("read");
    public static final String HANDOFF = FunctionSet.CHATS.collection("handoff");
    private static final int CACHE_CAPACITY = 10_000;
    public static final long DIRECT_START_GRACE = 60_000L;
    private static final int MAX_PRIVATE_NOTIFIED = 50;

    private final Map<String, PrivateSpaceSession<ChatRecord>> privateSessions;
    private final Map<String, ChatCache> caches;
    private final Map<String, PrivateChatReplay> replays = new LinkedHashMap<>(16, 0.75f, true)
    {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, PrivateChatReplay> eldest)
        {
            return this.size() > MAX_REPLAYS;
        }
    };    private final List<ChatEnvelope> relayed;
    private final Map<SocialboxClient, UpdateListenerInterface> listening;
    private static final String DIRECT_TOPIC = UpdateStreams.DIRECT;
    private final Object liveLock = new Object();
    private final Set<String> liveChats = ConcurrentHashMap.newKeySet();
    private final Map<SocialboxClient, Set<String>> subscribed = Collections.synchronizedMap(new IdentityHashMap<>());
    private final Map<SocialboxClient, Long> generations = Collections.synchronizedMap(new IdentityHashMap<>());
    private final Map<String, Long> liveCursors = new ConcurrentHashMap<>();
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
    private final Map<String, ChatState> serviceStates = new ConcurrentHashMap<>();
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
        super(client);
        this.privateSessions = new ConcurrentHashMap<>();
        this.caches = new ConcurrentHashMap<>();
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
    public ChatInfo createGroup(String name, ChatSettings settings)
    {
        return this.createGroup(new ChatAddress(name, this.client.getDomain()), settings);
    }

    /**
     * Creates a public group chat on any server that hosts chats for this account.
     *
     * @param chat The chat.
     * @param settings The settings.
     * @return The chat's information.
     */
    public ChatInfo createGroup(ChatAddress chat, ChatSettings settings)
    {
        this.requireNotBot();
        ChatEntry entry = ChatEntry.create(chat, null, ChatEntryType.CREATE, this.self(), null, null, null, settings, null, this.session());
        ChatInfo info = this.origin(chat).call(StandardMethod.CHATS_CREATE, parameters("entry", entry), ChatInfo.class);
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
        return this.replayPublic(chat, null);
    }

    /**
     * Returns a group chat's service messages (chats section 3.1), oldest first. They tell what its signed log entries
     * record (settings, joins and leaves of a private chat's members, invitations, role changes and kicks, bans and
     * mutes with their end, pins, transfers, deletion), each checked against its actor's account log. A public chat's
     * roster joins and leaves are not in the log. They come with its changes
     * ({@link #listServiceMessages(ChatChanges)}) and live pushes ({@link ChatLive#services()}).
     *
     * @param chat The chat.
     * @return The service messages.
     * @throws SocialboxException With SPACE_LOG_INVALID if a public chat's log is not genuine.
     */
    public List<ChatServiceMessage> listServiceMessages(ChatAddress chat)
    {
        if(chat.isPrivate())
        {
            return this.replayPrivate(chat, false).services();
        }

        List<ChatServiceMessage> services = new ArrayList<>();
        this.replayPublic(chat, services);
        return services;
    }

    /**
     * Returns the service messages of a public chat's changes, from its log entries (checked against their actors'
     * account logs and replayed on the state this client knows) and its roster events (checked against the origin's
     * host keys). Entries and events that are not genuine are left out, so neither the origin nor anyone else makes up
     * a line.
     *
     * @param changes The changes.
     * @return The service messages, in change order.
     */
    public List<ChatServiceMessage> listServiceMessages(ChatChanges changes)
    {
        List<ChatServiceMessage> services = new ArrayList<>();
        if(changes == null || changes.chat() == null || changes.chat().isPrivate())
        {
            return services;
        }

        ChatAddress chat = changes.chat();
        String key = chat.toString();
        for(ChatEntry entry : changes.entries())
        {
            try
            {
                if(!chat.equals(entry.chat()) || !entry.verifySignature() || !this.isGenuine(entry.actor(), entry.signer(), entry.time()))
                {
                    continue;
                }

                ChatState known = this.serviceStates.get(key);
                ChatState before = known != null && known.getSeq() == entry.seq() - 1 ? known : null;
                services.addAll(ChatServiceMessage.of(entry, before));
                if(before != null)
                {
                    this.serviceStates.put(key, before.apply(entry));
                }
            }
            catch(TransportException e)
            {
                throw e;
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException ignored)
            {
                // Not genuine, so no line
            }
        }

        for(ChatRosterBatch batch : changes.roster())
        {
            if(this.verifyRoster(chat, batch))
            {
                services.addAll(ChatServiceMessage.of(batch));
            }
        }

        services.sort(Comparator.comparingLong(ChatServiceMessage::time));
        return services;
    }

    /**
     * Returns whether a public chat's roster batch is genuine, which means it is for that chat, well formed (at most
     * {@link ChatRosterBatch#MAX_CHANGES} changes), and signed by a trusted host key of the chat's domain.
     *
     * @param chat The chat.
     * @param batch The batch.
     * @return True if genuine.
     */
    public boolean verifyRoster(ChatAddress chat, ChatRosterBatch batch)
    {
        try
        {
            return batch != null && chat.equals(batch.chat()) && batch.verifySignature() && this.client.getResolver().isTrustedKey(chat.domain(), batch.signer());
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

    /**
     * Replays the public log for the specified chat from the beginning, verifies each
     * entry, applies it to a reconstructed chat state, and optionally collects service
     * messages produced while replaying the log.
     *
     * @param chat the address of the chat whose public log is replayed
     * @param services the optional list to receive service messages derived from replayed entries,
     *        or null if service messages should not be collected
     * @return the reconstructed and verified chat state after replaying the public log
     * @throws VerificationException if a log entry has an invalid signature or if the
     *         chat log differs from the previously pinned subscription head
     */
    private ChatState replayPublic(ChatAddress chat, List<ChatServiceMessage> services)
    {
        ChatState state = ChatState.empty(chat);
        ChatSubscription subscription = this.getSubscription(chat);
        AccountLogHead pin = subscription == null ? null : subscription.logHead();
        long after = -1;
        while(true)
        {
            List<ChatEntry> page = List.of(this.origin(chat).call(StandardMethod.CHATS_GET_LOG, parameters("chat", chat, "after", after), ChatEntry[].class));
            for(ChatEntry entry : page)
            {
                if(!this.isGenuine(entry.actor(), entry.signer(), entry.time()))
                {
                    throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "A log entry is not signed by a session of " + entry.actor());
                }

                if(services != null)
                {
                    services.addAll(ChatServiceMessage.of(entry, state));
                }

                state = state.apply(entry);
                if(pin != null && state.getSeq() == pin.seq() && !Arrays.equals(state.getHash(), pin.hash()))
                {
                    throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "The chat's log was rewritten since this account saw it");
                }

                after = entry.seq();
            }

            if(page.isEmpty())
            {
                if(subscription != null && state.getHead() != null && (pin == null || state.getSeq() > pin.seq()))
                {
                    this.putSubscription(new ChatSubscription(chat, subscription.added(), state.getHead(), subscription.nonce(), subscription.secrets(),
                            subscription.ownerSecret()));
                }

                this.serviceStates.put(chat.toString(), state);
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
            info = this.origin(chat).call(StandardMethod.CHATS_JOIN, parameters("chat", chat), ChatInfo.class);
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
            this.unfollow(chat);
            return;
        }

        this.origin(chat).call(StandardMethod.CHATS_LEAVE, parameters("chat", chat), ChatInfo.class);
        this.unfollow(chat);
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
        if(chat.isPrivate())
        {
            return this.appendPrivate(chat, type, target, role, permissions, settings, message, until);
        }

        if(ChatRules.actsOnMessage(type) && target == null)
        {
            target = this.getMessages(chat, List.of(message)).stream().findFirst().map(view -> view.message().author()).orElseThrow(() ->
                    new SocialboxException(StandardError.NOT_FOUND, "No such message"));
        }

        ChatState state = this.getState(chat);
        ChatEntry entry = ChatEntry.create(chat, state.getSeq() < 0 ? null : state, type, this.self(), target, role, permissions, settings, message, until, this.session());
        this.origin(chat).call(StandardMethod.CHATS_APPEND, parameters("chat", chat, "entries", List.of(entry)), ChatInfo.class);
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
     * Bans an account, taking it off the chat (a private chat moves to new keys it never gets), for good or until a time.
     *
     * @param chat The chat.
     * @param account The account.
     * @param until When the ban ends (ms), 0 for never.
     */
    public void ban(ChatAddress chat, PeerAddress account, long until)
    {
        if(!chat.isPrivate())
        {
            this.append(chat, ChatEntryType.BAN, account, null, null, null, null, until);
            return;
        }

        ChatState before = this.privateState(chat);
        boolean member = before.roleOf(account) != SpaceRole.VISITOR;
        this.appendPrivate(chat, ChatEntryType.BAN, account, null, null, null, null, until);
        if(member)
        {
            this.rekeyPrivate(chat, account);
        }
    }

    /**
     * Lifts a ban (the owner lifts any, administrators those they placed).
     *
     * @param chat The chat.
     * @param account The account.
     */
    public void unban(ChatAddress chat, PeerAddress account)
    {
        this.append(chat, ChatEntryType.UNBAN, account, null, null, null, null);
    }

    /**
     * Mutes an account. It stays in the chat and reads it, but writes nothing, for good or until a time.
     *
     * @param chat The chat.
     * @param account The account.
     * @param until When the mute ends (ms), 0 for never.
     */
    public void mute(ChatAddress chat, PeerAddress account, long until)
    {
        this.append(chat, ChatEntryType.MUTE, account, null, null, null, null, until);
    }

    /**
     * Lifts a mute (the owner lifts any, administrators those they placed).
     *
     * @param chat The chat.
     * @param account The account.
     */
    public void unmute(ChatAddress chat, PeerAddress account)
    {
        this.append(chat, ChatEntryType.UNMUTE, account, null, null, null, null);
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
     * Changes a member's role. On a private chat, whoever gains the right to manage members gets the administrator
     * secret and whoever loses it is moved off it with new keys.
     *
     * @param chat The chat.
     * @param account The member.
     * @param role ADMIN, MEMBER, or VISITOR to remove it.
     * @param permissions The permissions of an administrator, empty otherwise.
     */
    public void setRole(ChatAddress chat, PeerAddress account, SpaceRole role, List<SpacePermission> permissions)
    {
        if(!chat.isPrivate())
        {
            this.append(chat, ChatEntryType.ROLE, account, role, permissions, null, null);
            return;
        }

        if(role == SpaceRole.VISITOR)
        {
            this.removeMember(chat, account, false);
            return;
        }

        ChatState before = this.privateState(chat);
        boolean held = SpaceRoles.has(before, account, SpacePermission.MEMBERS);
        ChatState state = this.appendPrivate(chat, ChatEntryType.ROLE, account, role, permissions, null, null);
        boolean holds = SpaceRoles.has(state, account, SpacePermission.MEMBERS);
        if(held && !holds)
        {
            this.rekeyPrivate(chat, null);
        }
        else if(holds && !held)
        {
            this.sendSecrets(chat, account, role, state, InboxMessageType.CHAT_REKEY, null);
        }
    }

    /**
     * Hands a chat this account owns to one of its members or administrators; on a private chat the new owner gets the
     * owner secret and replaces it at once.
     *
     * @param chat The chat.
     * @param account The new owner.
     */
    public void transfer(ChatAddress chat, PeerAddress account)
    {
        if(!chat.isPrivate())
        {
            this.append(chat, ChatEntryType.TRANSFER, account, null, null, null, null);
            return;
        }

        PrivateSpaceSession<ChatRecord> session = this.privateSession(chat);
        byte[] ownerSecret = session.getOwnerSecret();
        if(ownerSecret == null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Only the owner hands a chat on");
        }

        ChatState state = this.appendPrivate(chat, ChatEntryType.TRANSFER, account, null, null, null, null);
        this.sendSecrets(chat, account, SpaceRole.OWNER, state, InboxMessageType.CHAT_REKEY, ownerSecret);
        session.dropOwnerSecret();
        ChatSubscription current = this.getSubscription(chat);
        this.putSubscription(new ChatSubscription(chat, current.added(), state.getHead(), current.nonce(), session.getSecrets(), null));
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
        return this.origin(chat).call(StandardMethod.CHATS_LIST_FILES, parameters("chat", chat, "before", before, "limit", limit), new TypeReference<>() {});
    }

    /**
     * Returns the direct chats this account registered on its own server, as the server knows them (its devices keep
     * the chats themselves).
     *
     * @return The registered direct chats.
     */
    public List<DirectChatInfo> listRegisteredDirect()
    {
        return this.call(StandardMethod.CHATS_LIST_DIRECT, parameters(), new TypeReference<>() {});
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
        return List.of(this.origin(chat).call(StandardMethod.CHATS_LIST_HISTORY, parameters("chat", chat, "before", before == null ? Long.MAX_VALUE : before, "limit", limit), ChatMessageView[].class));
    }

    /**
     * Returns the joins and leaves of a public chat before a change position, as service messages, oldest first. The
     * first load of a chat shows these besides its newest messages ({@link #listHistory}), since the chat's changes
     * from its current position never hold them. Batches not signed by a trusted host key of the chat's domain are left
     * out.
     *
     * @param chat The chat.
     * @param before The change position ({@code modseq}) before which to read, null for the newest.
     * @param limit The most batches (each holds the joins and leaves of one short window).
     * @return The service messages, oldest first.
     */
    public List<ChatServiceMessage> listRosterHistory(ChatAddress chat, Long before, int limit)
    {
        List<ChatRosterBatch> batches = List.of(this.origin(chat).call(StandardMethod.CHATS_LIST_ROSTER_HISTORY, parameters("chat", chat, "before", before, "limit", limit), ChatRosterBatch[].class));
        List<ChatServiceMessage> services = new ArrayList<>();
        for(ChatRosterBatch batch : batches)
        {
            if(this.verifyRoster(chat, batch))
            {
                services.addAll(ChatServiceMessage.of(batch));
            }
        }

        services.sort(Comparator.comparingLong(ChatServiceMessage::time));
        return services;
    }

    /**
     * Returns a public chat's messages after a message position ({@code seq}), oldest first. Only new messages have
     * positions after it. To catch up on edits, deletions and reactions as well, read {@link #listChanges} by
     * {@code modseq} instead.
     *
     * @param chat The chat.
     * @param after The message position ({@code seq}) after which to read.
     * @param limit The most messages.
     * @return The messages.
     */
    public List<ChatMessageView> listHistoryAfter(ChatAddress chat, long after, int limit)
    {
        return List.of(this.origin(chat).call(StandardMethod.CHATS_LIST_HISTORY, parameters("chat", chat, "after", after, "limit", limit), ChatMessageView[].class));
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
        return changes.stream().filter(change -> chat.equals(change.chat())).findFirst().orElse(new ChatChanges(chat, List.of(), List.of(), after, false, List.of()));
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
        return List.of(this.origin(chat).call(StandardMethod.CHATS_GET_MESSAGES, parameters("chat", chat, "message_uuids", messageUuids), ChatMessageView[].class));
    }

    /**
     * Returns whether a public chat's message is genuine, which means it is signed by a session of its author and its
     * content (or newest edit's content) is the one signed.
     *
     * @param view The message as served.
     * @return True if genuine.
     */
    public boolean verify(ChatMessageView view)
    {
        ChatMessage message = view.message();
        if(!message.verifySignature() || !this.isGenuine(message.author(), message.signer(), message.time()))
        {
            return false;
        }

        if(view.content() == null)
        {
            return true;
        }

        ChatMessage source = view.edit() != null && view.edit().type() == ChatMessageType.EDIT ? view.edit() : message;
        return (source == message || (source.verifySignature() && source.author().equals(message.author()) &&
                this.isGenuine(source.author(), source.signer(), source.time()))) && source.matches(ChatMessage.encode(view.content()));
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
     * Uploads a file into a group chat's container, for a message's {@code files}.
     *
     * @param chat The chat.
     * @param source The file.
     * @param name Its name.
     * @param contentType Its media type.
     * @return The file's reference (with its key).
     */
    public FileReference uploadFile(ChatAddress chat, Path source, String name, String contentType)
    {
        if(chat.isPrivate())
        {
            PrivateSpaceSession<ChatRecord> session = this.privateSession(chat);
            return session.getClient().files().uploadToContainer(source, name, contentType, chat.container(), () ->
                    session.containerProof(StandardMethod.FILES_CREATE.getName()));
        }

        return this.origin(chat).files().uploadToContainer(source, name, contentType, chat.container(), null);
    }

    /**
     * Sets a group chat's display picture (core section 12.1), as the owner or an administrator allowed to change the
     * settings. The image is checked against the origin's rules, uploaded into the chat's container and named in its
     * settings. A public chat's origin checks and decodes it before it accepts the settings, then publishes it, so
     * anyone may see it; a private chat's picture is checked by its members, and its origin keeps the file through Auto
     * Cleanup.
     *
     * @param chat The chat.
     * @param image A prepared picture, which is a bare JPEG XL codestream within the origin's limits.
     * @return The picture's reference.
     */
    public FileReference setPicture(ChatAddress chat, Path image)
    {
        SocialboxClient origin = chat.isPrivate() ? this.privateSession(chat).getClient() : this.origin(chat);
        PicturesMethods.requireValid(image, origin.getServer().information());
        ChatSettings settings = (chat.isPrivate() ? this.readPrivate(chat).state() : this.getState(chat)).getSettings();
        FileReference picture = this.uploadFile(chat, image, "Picture.jxl", Protocol.PICTURE_CONTENT_TYPE);
        this.append(chat, ChatEntryType.SETTINGS, null, null, null, settings.withPicture(picture), null);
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
     * Saves a copy of a chat's file among this account's own files.
     *
     * @param chat The group chat the file belongs to, null for a direct chat.
     * @param reference The file.
     * @param folderUuid The folder, null for the top.
     * @return The account's copy.
     */
    public FileEntry saveFile(ChatAddress chat, FileReference reference, UUID folderUuid)
    {
        if(chat == null || !chat.isPrivate())
        {
            return this.client.files().saveCopy(reference, folderUuid);
        }

        PrivateSpaceSession<ChatRecord> session = this.privateSession(chat);
        return this.client.files().saveCopy(reference, folderUuid, target -> session.getClient().files().downloadHere(reference, target,
                () -> session.containerProof(StandardMethod.FILES_OPEN.getName())));
    }

    /**
     * Downloads a chat's file.
     *
     * @param chat The group chat the file belongs to, null for a direct chat.
     * @param reference The file.
     * @return Its bytes.
     */
    public byte[] downloadFile(ChatAddress chat, FileReference reference)
    {
        if(chat == null || !chat.isPrivate())
        {
            return this.client.files().downloadBytes(reference);
        }

        PrivateSpaceSession<ChatRecord> session = this.privateSession(chat);
        return session.getClient().files().downloadBytesHere(reference, () -> session.containerProof(StandardMethod.FILES_OPEN.getName()));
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
        byte[] nonce = Cryptography.randomBytes(SpaceCryptography.NONCE_LENGTH);
        SpaceSecrets secrets = new SpaceSecrets(1, SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret());
        TypedKey access = SpaceCryptography.accessKey(SpaceType.CHAT, nonce, 1, secrets.member()).publicKey();
        TypedKey admin = SpaceCryptography.adminKey(SpaceType.CHAT, nonce, 1, secrets.admin()).publicKey();
        byte[] ownerSecret = SpaceCryptography.generateSecret();
        ChatAddress chat = new ChatAddress(SpaceCryptography.name(SpaceType.CHAT, domain, nonce, access, admin), domain);
        PrivateSpaceSession<ChatRecord> session = new PrivateSpaceSession<>(this.client, chat, nonce, List.of(secrets), ownerSecret, ChatRecord.class, ChatsMethods::classOf);
        session.create(SpaceCryptography.ownerKey(SpaceType.CHAT, nonce, ownerSecret).publicKey());
        session.setPolicy(settings.cleanup(), settings.picture() == null ? null : settings.picture().fileUuid());
        this.privateSessions.put(chat.toString(), session);

        ChatEntry create = ChatEntry.create(chat, null, ChatEntryType.CREATE, this.self(), null, null, null, settings, null, this.session());
        session.put(List.of(new ChatRecord(create, null, null)));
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

    /**
     * Returns a private chat's replayed state, without building its messages' views.
     */
    private ChatState privateState(ChatAddress chat)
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
            PrivateChatReplay replay;
            synchronized(this.replays)
            {
                replay = this.replays.computeIfAbsent(chat.toString(), key -> new PrivateChatReplay(chat, this::isGenuine, message ->
                        this.typists.stopped(chat.toString(), message.author(), message.time()), CACHE_CAPACITY));
            }

            replay.update(session);
            ChatState state = replay.getState();
            ChatSubscription subscription = this.getSubscription(chat);
            if(subscription != null && subscription.logHead() != null && state.getSeq() < subscription.logHead().seq())
            {
                throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "The chat's log is shorter than the one this account saw");
            }

            ChatCache cache = replay.getCache();
            this.caches.put(chat.toString(), cache);
            return new PrivateChatView(state, views ? cache.views(state) : List.of(), replay.getServices());
        }
    }

    /**
     * Invites an account to a private chat. It records the invitation in the chat's log and sends the account a
     * {@code chats.invite} message with the chat's secrets (every epoch's when the chat shows history to new members).
     *
     * @param chat The chat.
     * @param account The account.
     * @throws SocialboxException With LIMIT_EXCEEDED past the origin's {@code chat_max_private_members}.
     */
    public void invitePrivate(ChatAddress chat, PeerAddress account)
    {
        this.invitePrivate(chat, account, null, null);
    }

    /**
     * Invites an account to a private chat, as a member or as an administrator with permissions; an invitee whose
     * permissions let it manage members gets the administrator secret with the invitation.
     *
     * @param chat The chat.
     * @param account The account.
     * @param role {@link SpaceRole#ADMIN} for an administrator, null for a member.
     * @param permissions The administrator permissions.
     */
    public void invitePrivate(ChatAddress chat, PeerAddress account, SpaceRole role, List<SpacePermission> permissions)
    {
        ChatState before = this.privateState(chat);
        SpaceInvitation pending = before.getInvitation(account);
        boolean same = pending != null && (pending.isAdmin() == (role == SpaceRole.ADMIN)) && (!pending.isAdmin() ||
                pending.permissions().equals(permissions == null ? Set.of() : Set.copyOf(permissions)));
        if(same && before.roleOf(account) == SpaceRole.VISITOR)
        {
            requireDelivered(this.sendSecrets(chat, account, SpaceRole.MEMBER, before, InboxMessageType.CHAT_INVITE, null), account);
            return;
        }

        long max = this.privateSession(chat).getClient().getServer().information().getProperty(ServerProperty.MAX_PRIVATE_MEMBERS);
        if(pending == null && before.size() + before.getInvited().size() >= max)
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, String.format("The chat has %d members and %d pending invitations of the %d " +
                    "its server allows; withdraw an invitation to make room", before.size(), before.getInvited().size(), max));
        }

        ChatState state = this.appendPrivate(chat, ChatEntryType.INVITE, account, role, permissions, null, null);
        SendResult sent;
        try
        {
            sent = this.sendSecrets(chat, account, SpaceRole.MEMBER, state, InboxMessageType.CHAT_INVITE, null);
        }
        catch(RuntimeException e)
        {
            this.appendPrivate(chat, ChatEntryType.WITHDRAW, account, null, null, null, null);
            throw e;
        }

        DeliveryResult failed = failure(sent, account);
        if(failed != null)
        {
            this.appendPrivate(chat, ChatEntryType.WITHDRAW, account, null, null, null, null);
            requireDelivered(sent, account);
        }
    }

    /**
     * Withdraws a pending invitation to a chat, public or private, freeing its place.
     *
     * @param chat The chat.
     * @param account The invited account.
     */
    public void withdrawInvite(ChatAddress chat, PeerAddress account)
    {
        if(chat.isPrivate())
        {
            this.appendPrivate(chat, ChatEntryType.WITHDRAW, account, null, null, null, null);
            return;
        }

        this.append(chat, ChatEntryType.WITHDRAW, account, null, null, null, null);
    }

    /**
     * Finds the failed delivery result for the specified recipient account.
     *
     * @param sent the send result containing delivery results to inspect
     * @param account the recipient account to match
     * @return the matching failed delivery result, or null if the send result is null, contains no results, or no failed result exists for the account
     */
    private static DeliveryResult failure(SendResult sent, PeerAddress account)
    {
        if(sent == null || sent.results() == null)
        {
            return null;
        }

        return sent.results().stream().filter(result -> account.equals(result.recipient()) && result.status() ==
                DeliveryStatus.FAILED).findFirst().orElse(null);
    }

    /**
     * Verifies that an invitation send result was delivered successfully to the specified account.
     * If delivery failed, maps the reported delivery error to a standard error and throws a
     * {@link SocialboxException} with a message describing the failure.
     *
     * @param sent the send result to inspect for delivery failure
     * @param account the peer address that was expected to receive the invitation
     * @throws SocialboxException if the invitation could not be delivered
     */
    private static void requireDelivered(SendResult sent, PeerAddress account)
    {
        DeliveryResult failed = failure(sent, account);
        if(failed == null)
        {
            return;
        }

        StandardError error = Arrays.stream(StandardError.values()).filter(value -> value.getCode() == failed.error()).findFirst()
                .orElse(StandardError.INTERNAL_SERVER_ERROR);
        String reason = switch(error)
        {
            case RECIPIENT_REJECTED -> account + " does not accept invitations";
            case RATE_LIMITED -> "Too many invitations to " + account + " today";
            case PEER_NOT_FOUND -> "No account " + account;
            default -> "The invitation could not be delivered to " + account + (failed.message() == null ? "" : ": " + failed.message());
        };
        throw new SocialboxException(error, reason);
    }

    /**
     * Removes (or bans) a member of a private chat. It records this, moves the chat to new keys the member never gets,
     * and sends them to every remaining member.
     *
     * @param chat The chat.
     * @param account The member.
     * @param ban Whether to ban rather than only remove.
     */
    public void removeMember(ChatAddress chat, PeerAddress account, boolean ban)
    {
        if(!chat.isPrivate())
        {
            this.append(chat, ban ? ChatEntryType.BAN : ChatEntryType.ROLE, account, ban ? null : SpaceRole.VISITOR, null, null, null);
            return;
        }

        this.appendPrivate(chat, ban ? ChatEntryType.BAN : ChatEntryType.ROLE, account, ban ? null : SpaceRole.VISITOR, null, null, null);
        this.rekeyPrivate(chat, account);
    }

    /**
     * Moves a private chat to new keys and sends them to everyone who remains. The administrator secret goes only to
     * the owner and administrators who manage members.
     *
     * @param chat The chat.
     * @param removed An account that gets nothing, null if none.
     */
    public void rekeyPrivate(ChatAddress chat, PeerAddress removed)
    {
        PrivateSpaceSession<ChatRecord> session = this.privateSession(chat);
        ChatState before = this.privateState(chat);
        boolean history = before.getSettings() == null || before.getSettings().history();
        session.rekey(new SpaceSecrets(session.current().epoch() + 1, SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret()), history);
        ChatState state = this.appendPrivate(chat, ChatEntryType.REKEY, null, null, null, null, null);
        ChatSubscription current = this.getSubscription(chat);
        this.putSubscription(new ChatSubscription(chat, current.added(), state.getHead(), current.nonce(), session.getSecrets(), session.getOwnerSecret()));

        List<PeerAddress> remaining = new ArrayList<>();
        remaining.add(state.getOwner());
        remaining.addAll(state.getAdmins().keySet());
        remaining.addAll(state.getMembers());
        for(PeerAddress member : remaining)
        {
            if(member != null && !member.equals(this.self()) && !member.equals(removed))
            {
                this.sendSecrets(chat, member, state.roleOf(member), state, InboxMessageType.CHAT_REKEY, null);
            }
        }

        // Accounts still invited get the invitation again with the new keys, so they can write once they join
        for(PeerAddress invited : state.getInvited())
        {
            if(!invited.equals(removed) && state.roleOf(invited) == SpaceRole.VISITOR)
            {
                this.sendSecrets(chat, invited, SpaceRole.MEMBER, state, InboxMessageType.CHAT_INVITE, null);
            }
        }
    }

    /**
     * Applies new secrets (or the owner secret, when a private chat is handed to this account) from a
     * {@code chats.rekey} message.
     *
     * @param message The opened message.
     * @return The chat.
     */
    public ChatAddress acceptRekey(OpenedMessage message)
    {
        ChatInvite invite = this.openInvite(message, InboxMessageType.CHAT_REKEY);
        ChatAddress chat = invite.chat();
        ChatSubscription current = this.getSubscription(chat);
        if(chat == null || current == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "This account does not follow the chat");
        }

        PrivateSpaceSession<ChatRecord> session = this.privateSession(chat);
        invite.secrets().forEach(session::addSecrets);
        if(invite.ownerSecret() != null)
        {
            if(!this.self().equals(this.privateState(chat).getOwner()))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "The chat's log does not hand the chat to this account");
            }

            session.setOwnerKey(invite.ownerSecret(), SpaceCryptography.generateSecret());
        }

        this.putSubscription(new ChatSubscription(chat, current.added(), current.logHead(), current.nonce(), session.getSecrets(), session.getOwnerSecret()));
        return chat;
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
        return this.appendPrivate(chat, type, target, role, permissions, settings, message, 0);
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
     * @return the chat state resulting from applying the appended entry
     */
    private ChatState appendPrivate(ChatAddress chat, ChatEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, ChatSettings settings, UUID message, long until)
    {
        PrivateChatView view = this.readPrivate(chat);
        ChatState state = view.state();
        if(ChatRules.actsOnMessage(type) && target == null && message != null)
        {
            target = view.messages().stream().filter(existing -> existing.message().messageUuid().equals(message)).findFirst().map(existing ->
                    existing.message().author()).orElseThrow(() -> new SocialboxException(StandardError.NOT_FOUND, "No such message"));
        }

        ChatEntry entry = ChatEntry.create(chat, state, type, this.self(), target, role, permissions, settings, message, until, this.session());
        ChatState next = state.apply(entry);
        // A pin carries what it pins. Governance is kept for good, so pinned messages outlive the space's Auto Cleanup
        ChatMessageView pinned = type != ChatEntryType.PIN || message == null ? null : view.messages().stream().filter(existing ->
                existing.message().messageUuid().equals(message) && existing.edit() == null && existing.content() != null).findFirst().orElse(null);
        this.privateSession(chat).put(List.of(new ChatRecord(entry, pinned == null ? null : pinned.message(), pinned == null ? null : pinned.content())));
        if(type == ChatEntryType.SETTINGS && settings != null)
        {
            this.privateSession(chat).setPolicy(settings.cleanup(), settings.picture() == null ? null : settings.picture().fileUuid());
        }

        ChatSubscription current = this.getSubscription(chat);
        if(current != null)
        {
            this.putSubscription(new ChatSubscription(chat, current.added(), next.getHead(), current.nonce(), current.secrets(), current.ownerSecret()));
        }

        return next;
    }

    /**
     * Sends the current private chat secrets to the specified account through the inbox.
     * <p>
     * The sent invite contains the current session nonce, server keys, chat head, offered role, owner secret,
     * and the secret material appropriate for the recipient. Administrative secrets are included only when
     * the recipient is allowed to manage members, is the owner, or has an administrative invitation with member
     * permissions. Otherwise, administrative secret material is omitted.
     *
     * @param chat the private chat address whose secrets are being sent
     * @param account the peer address of the recipient account
     * @param role the role to offer to the recipient
     * @param state the current chat state used to determine permissions, invitations, settings, and chat head
     * @param type the inbox message type to send, such as a chat invitation or key update
     * @param ownerSecret the owner secret to include in the invitation payload
     * @return the result of sending the inbox message
     */
    private SendResult sendSecrets(ChatAddress chat, PeerAddress account, SpaceRole role, ChatState state, InboxMessageType type, byte[] ownerSecret)
    {
        PrivateSpaceSession<ChatRecord> session = this.privateSession(chat);
        SpaceInvitation invitation = state.getInvitation(account);
        boolean invitedAdmin = invitation != null && invitation.isAdmin() && state.roleOf(account) == SpaceRole.VISITOR;
        boolean admin = role == SpaceRole.OWNER || SpaceRoles.has(state, account, SpacePermission.MEMBERS) ||
                (invitedAdmin && invitation.permissions().contains(SpacePermission.MEMBERS));
        SpaceRole offered = invitedAdmin && type == InboxMessageType.CHAT_INVITE ? SpaceRole.ADMIN : role;
        List<SpaceSecrets> held = List.of(session.current());

        List<SpaceSecrets> secrets = held.stream().map(secret -> admin && secret.admin() != null ? secret : new SpaceSecrets(secret.epoch(),
                secret.member(), null)).toList();
        ChatInvite invite = new ChatInvite(ChatType.PRIVATE, chat, null, null, 0, session.getNonce(), secrets,
                session.getClient().getServer().information().keys(), state.getHead(), offered, ownerSecret, this.self(), null,
                invitedAdmin ? List.copyOf(invitation.permissions()) : null);
        String title = state.getSettings() == null ? "a private chat" : state.getSettings().title();
        return this.client.inbox().send(new MailDraft(type, List.of(account), null, null, (type == InboxMessageType.CHAT_INVITE ? "Invitation to " :
                "New keys of ") + title, null, null, Codec.toMap(invite), null, null, null, null, null));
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
        String joined = this.join(message, invite);
        this.client.inbox().setAnswer(message.entry(), "accept");
        return joined;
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

                this.call(StandardMethod.CHATS_OPEN_DIRECT, parameters("chat_uuid", invite.chatUuid(), "peer", peer, "alias", invite.alias() == null ? null :
                        invite.alias().canonical(), "accept", true), Boolean.class);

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

                Map<Long, SpaceSecrets> secrets = new TreeMap<>();
                invite.secrets().forEach(secret -> secrets.put(secret.epoch(), secret));
                Set<PeerAddress> contributors = this.otherInvitations(chat, invite.nonce(), secrets);
                this.putSubscription(new ChatSubscription(chat, System.currentTimeMillis(), invite.logHead(), invite.nonce(), List.copyOf(secrets.values()), null));
                ChatState state = this.privateState(chat);
                for(PeerAddress contributor : contributors)
                {
                    if(!SpaceRoles.has(state, contributor, SpacePermission.MEMBERS))
                    {
                        this.unfollow(chat);
                        throw new SocialboxException(StandardError.FORBIDDEN, contributor + " sent keys for the chat without the right to invite");
                    }
                }
                if(!state.getInvited().contains(this.self()) && state.roleOf(this.self()) == SpaceRole.VISITOR)
                {
                    this.unfollow(chat);
                    throw new SocialboxException(StandardError.FORBIDDEN, "The chat's log holds no invitation for this account");
                }

                if(state.roleOf(this.self()) == SpaceRole.VISITOR)
                {
                    this.appendPrivate(chat, ChatEntryType.JOIN, null, null, null, null, null);
                }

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
     * Searches the inbox for other verified private chat invitations that match the specified chat and nonce, and imports
     * any previously unknown space secret epochs into the supplied secrets map.
     *
     * @param chat the chat address that matching invitations must reference
     * @param nonce the nonce that matching invitations must contain
     * @param secrets the map of known space secrets, keyed by epoch, to be updated with newly discovered epochs
     * @return the set of peer addresses that contributed at least one newly discovered secret epoch
     */
    private Set<PeerAddress> otherInvitations(ChatAddress chat, byte[] nonce, Map<Long, SpaceSecrets> secrets)
    {
        Set<PeerAddress> contributors = new HashSet<>();
        for(var entry : this.client.inbox().listEntries())
        {
            if(entry.summary() == null || entry.summary().type() != InboxMessageType.CHAT_INVITE || !entry.verification().isVerified())
            {
                continue;
            }

            try
            {
                OpenedMessage opened = this.client.inbox().open(entry);
                ChatInvite other = this.openInvite(opened, InboxMessageType.CHAT_INVITE);
                if(other.type() != ChatType.PRIVATE || !chat.equals(other.chat()) || other.secrets() == null ||
                        !Arrays.equals(nonce, other.nonce()))
                {
                    continue;
                }

                for(SpaceSecrets secret : other.secrets())
                {
                    if(secrets.putIfAbsent(secret.epoch(), new SpaceSecrets(secret.epoch(), secret.member(), null)) == null)
                    {
                        contributors.add(opened.message().from());
                    }
                }
            }
            catch(RuntimeException ignored)
            {
                // Not an invitation this account can use
            }
        }

        return contributors;
    }

    /**
     * Declines the chat invitation contained in the specified opened inbox message.
     * <p>
     * The invitation must still be open. Depending on the invitation type, the decline is sent
     * back to the inviter, appended to the private chat log, or appended to the public chat log.
     * After the decline is recorded, the inbox message is marked with the answer "decline".
     *
     * @param message the opened inbox message containing the chat invitation to decline
     */
    public void declineInvite(OpenedMessage message)
    {
        ChatInvite invite = this.openInvite(message, InboxMessageType.CHAT_INVITE);
        requireOpen(this.invitationStatus(message));
        switch(invite.type())
        {
            case DIRECT -> this.client.inbox().send(new MailDraft(InboxMessageType.CHAT_DECLINE, List.of(message.message().from()), null, null, null,
                    null, null, Map.of("chat_uuid", invite.chatUuid()), null, null, null, null, null));
            case PRIVATE ->
            {
                // The log only takes a decline while the invitation is pending; the chat is followed just long enough to write it
                ChatAddress chat = invite.chat();
                boolean followed = this.getSubscription(chat) != null;
                if(!followed)
                {
                    this.putSubscription(new ChatSubscription(chat, System.currentTimeMillis(), invite.logHead(), invite.nonce(), invite.secrets(), null));
                }

                try
                {
                    this.appendPrivate(chat, ChatEntryType.DECLINE, null, null, null, null, null);
                }
                finally
                {
                    if(!followed)
                    {
                        this.unfollow(chat);
                    }
                }
            }
            case PUBLIC -> this.append(invite.chat(), ChatEntryType.DECLINE, null, null, null, null, null);
            default ->
            {
            }
        }

        this.client.inbox().setAnswer(message.entry(), "decline");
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
                return chat != null ? InvitationStatus.ACCEPTED : answer != null ? InvitationStatus.ACCEPTED : InvitationStatus.PENDING;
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

                return this.getSubscription(invite.chat()) != null ? status(this.privateState(invite.chat()), this.self(), answer) :
                        answer != null ? InvitationStatus.ACCEPTED : InvitationStatus.PENDING;
            }
            default ->
            {
                return InvitationStatus.WITHDRAWN;
            }
        }
    }

    /**
     * Determines the invitation status for the specified peer within the given space state.
     *
     * @param state the space state used to determine the peer role, invitation presence, and privacy setting
     * @param self the peer address whose invitation status is being evaluated
     * @param answer the recorded invitation answer, expected to indicate acceptance or decline when present
     * @return the resolved invitation status for the peer
     */
    static InvitationStatus status(SpaceStateInterface state, PeerAddress self, String answer)
    {
        SpaceRole role = state.roleOf(self);
        if(role != SpaceRole.VISITOR && role != SpaceRole.BANNED)
        {
            return InvitationStatus.ACCEPTED;
        }

        // A public space's invitation is accepted by joining its roster, which its log never records, so the answer
        // this account's devices share says so
        if(state.getInvited().contains(self) && !("accept".equals(answer) && !state.isPrivate()))
        {
            return InvitationStatus.PENDING;
        }

        return "accept".equals(answer) ? InvitationStatus.ACCEPTED : "decline".equals(answer) ? InvitationStatus.DECLINED : InvitationStatus.WITHDRAWN;
    }

    /**
     * Ensures that the specified invitation status is open.
     *
     * @param status the invitation status to validate
     * @throws SocialboxException if the invitation status is not open
     */
    static void requireOpen(InvitationStatus status)
    {
        if(!status.isOpen())
        {
            throw new SocialboxException(StandardError.CONFLICT, "The invitation was already " + status.name().toLowerCase(Locale.ROOT));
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
        this.putDirect(new DirectChat(chat.chatUuid(), chat.peer(), chat.keys(), DirectChat.DECLINED, chat.initiator(), chat.created(), chat.alias()));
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
     * The peer sees the chat as with that alias, relayed by this account. Each alias is its own conversation.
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

        String aliasAddress = alias == null ? null : alias.canonical();
        DirectChat existing = this.listDirectChatsWith(peer).stream().filter(chat -> (DirectChat.ACTIVE.equals(chat.state()) ||
                DirectChat.PENDING.equals(chat.state())) && Objects.equals(chat.alias() == null ? null : chat.alias().canonical(), aliasAddress))
                .findFirst().orElse(null);
        if(existing != null)
        {
            DirectChat canonical = alias == null ? this.directWith(peer) : null;
            return canonical == null ? existing : canonical;
        }

        TrustGrant grant = this.self().isBot() ? this.client.contacts().held(peer) : null;
        if(grant != null && !grant.has(TrustScope.CHATS))
        {
            grant = null;
        }

        UUID chatUuid = Uuids.generate();
        byte[] key = ChatCryptography.generateKey();
        boolean trusted = grant != null;
        for(int attempt = 1; ; attempt++)
        {
            try
            {
                this.call(StandardMethod.CHATS_OPEN_DIRECT, parameters("chat_uuid", chatUuid, "peer", peer, "alias", aliasAddress, "grant", grant), Boolean.class);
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
        this.client.inbox().send(new MailDraft(InboxMessageType.CHAT_INVITE, List.of(peer), null, null, "Chat with " + this.self(), null, null,
                Codec.toMap(invite), null, null, null, null, null));
        return chat;
    }

    /**
     * Returns whether a chat was started less than {@link #DIRECT_START_GRACE} ago, by its UUID v7 time; a time in the
     * future never counts, so no peer can keep a declined chat from being closed with it.
     */
    private static boolean isYoung(UUID chatUuid)
    {
        long age = System.currentTimeMillis() - Uuids.time(chatUuid);
        return Uuids.isValid(chatUuid) && age >= -ProtocolConstant.MAX_CLOCK_SKEW.getValue() && age < DIRECT_START_GRACE;
    }

    /**
     * Waits a few seconds for another device's new direct chat to reach sync.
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
     * Returns the chat a conversation with an account is written to. Of its active chats without an alias, it is the
     * one with the lowest chat id (compared unsigned), a rule both accounts apply alike, so they converge on one chat
     * without talking about it. Earlier duplicates stay readable.
     *
     * @param peer The other account.
     * @return The chat, null if no chat with the account is active.
     */
    public DirectChat directWith(PeerAddress peer)
    {
        // A bot's alias chats are conversations of their own, never the one with the bot itself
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
     * Sends a message to a direct chat.
     *
     * @param chatUuid The chat.
     * @param content The content.
     * @param replyTo The message answered, may be null.
     * @return The signed message.
     */
    public ChatMessage sendDirect(UUID chatUuid, ChatContent content, UUID replyTo)
    {
        return this.writeDirect(this.requireActive(chatUuid), ChatMessageType.MESSAGE, null, replyTo, content);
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
        return this.writeDirect(this.requireActive(chatUuid), ChatMessageType.EDIT, messageUuid, null, content);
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
        return this.writeDirect(this.requireActive(chatUuid), ChatMessageType.DELETE, messageUuid, null, null);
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
     * Moves a direct chat to a new key, carried inside the chat under the current one.
     *
     * @param chatUuid The chat.
     * @return The new key's epoch.
     */
    public long rekeyDirect(UUID chatUuid)
    {
        DirectChat chat = this.requireActive(chatUuid);
        long epoch = chat.current().epoch() + 1;
        byte[] key = ChatCryptography.generateKey();
        this.writeDirect(chat, ChatMessageType.REKEY, null, null, new ChatContent(null, null, null, null, null, null, null, key, epoch, null));
        List<DirectChat.DirectKey> keys = new ArrayList<>(chat.keys());
        keys.add(new DirectChat.DirectKey(epoch, key));
        this.putDirect(new DirectChat(chat.chatUuid(), chat.peer(), keys, chat.state(), chat.initiator(), chat.created(), chat.alias()));
        return epoch;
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
        int limit = (int) this.client.getServer().information().getProperty(ServerProperty.MAX_PAGE);
        List<ChatMessage> applied = new ArrayList<>(this.retryUnopened());
        while(true)
        {
            UpdatePage page = this.client.updates().poll(List.of(UpdateCursor.of(UpdateStreams.DIRECT, this.directCursor)), null, limit, 0).streams()
                    .getFirst();
            List<ChatEnvelope> envelopes = page.items().stream().map(item -> Codec.convert(item, ChatEnvelope.class)).toList();
            DirectPull pull = new DirectPull(envelopes, page.cursor(), page.more(), page.floor() == null ? 0 : page.floor());
            if(this.directCursor < pull.floor())
            {
                // Events this device never stored were forgotten, so ask another device of the account
                this.requestHandoff(this.directCursor);
                this.directCursor = pull.floor();
            }

            // Events of a chat with a blocked peer are dropped here too, in case the server ignores the block list
            applied.addAll(this.applyEnvelopes(pull.envelopes().stream().filter(envelope ->
            {
                DirectChat chat = this.getDirect(envelope.chatUuid());
                return chat == null || !this.client.contacts().isBlocked(chat.peer());
            }).toList()));
            this.directCursor = Math.max(this.directCursor, pull.cursor());
            if(!pull.envelopes().isEmpty())
            {
                long ackable = this.ackablePosition(pull.envelopes());
                if(ackable > this.directAcked)
                {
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
                this.unopened.putIfAbsent(envelope.seq(), new Unopened(envelope, now));
            }
        }

        // Held events past the hold are given up, because nobody could open them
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
        List<ChatEnvelope> ready = new ArrayList<>();
        this.unopened.values().removeIf(held ->
        {
            DirectChat chat = this.getDirect(held.envelope().chatUuid());
            if(chat != null && chat.key(held.envelope().epoch()) != null)
            {
                ready.add(held.envelope());
                return true;
            }

            return false;
        });
        return ready.isEmpty() ? List.of() : this.applyEnvelopes(ready);
    }

    /**
     * Represents a chat envelope that has not yet been opened.
     * <p>
     * Stores the envelope together with the time from which it has remained in the
     * unopened state.
     */
    private record Unopened(ChatEnvelope envelope, long since)
    {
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
     * @param envelopes the chat envelopes to cache, decrypt, validate, and apply
     * @return the list of chat messages successfully opened, verified, accepted by chat rules, and applied
     */
    private List<ChatMessage> applyEnvelopes(List<ChatEnvelope> envelopes)
    {
        List<ChatMessage> applied = new ArrayList<>();
        for(ChatEnvelope envelope : envelopes)
        {
            synchronized(this.relayed)
            {
                this.relayed.add(envelope);
                while(this.relayed.size() > CACHE_CAPACITY)
                {
                    this.relayed.removeFirst();
                }
            }

            DirectChat chat = this.getDirect(envelope.chatUuid());
            byte[] key = chat == null ? null : chat.key(envelope.epoch());
            if(key == null)
            {
                continue;
            }

            DirectEvent event;
            try
            {
                event = ChatCryptography.open(key, envelope);
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                continue;
            }

            ChatMessage message = event.message();
            if(message == null || !ChatMessage.direct(chat.chatUuid()).equals(message.chat()) || !message.verifySignature() ||
                    !message.matches(ChatMessage.encode(event.content())) || !this.isGenuine(message.author(), message.signer(), message.time()))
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
                        this.putDirect(new DirectChat(chat.chatUuid(), chat.peer(), chat.keys(), DirectChat.ACTIVE, chat.initiator(), chat.created(), chat.alias()));
                    }
                }
                case REKEY ->
                {
                    if(chat.key(event.content().epoch()) == null)
                    {
                        List<DirectChat.DirectKey> keys = new ArrayList<>(chat.keys());
                        keys.add(new DirectChat.DirectKey(event.content().epoch(), event.content().key()));
                        this.putDirect(new DirectChat(chat.chatUuid(), chat.peer(), keys, chat.state(), chat.initiator(), chat.created(), chat.alias()));
                    }
                }
                default -> cache.apply(message, event.content(), envelope.seq());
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
     */
    private ChatMessage writeDirect(DirectChat chat, ChatMessageType type, UUID target, UUID replyTo, ChatContent content)
    {
        ChatMessage message = ChatMessage.create(ChatMessage.direct(chat.chatUuid()), this.self(), type, target, replyTo, content, this.session());
        ChatCache cache = this.caches.computeIfAbsent(message.chat(), name -> new ChatCache(CACHE_CAPACITY));
        if(target != null && cache.target(target) == null)
        {
            // The target may be one of this account's own messages this device did not fold yet
            this.syncDirect();
        }

        String refusal = ChatRules.checkDirect(Set.of(this.self(), chat.peer()), message, content, cache.target(target));
        if(refusal != null && type != ChatMessageType.JOIN)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, refusal);
        }

        DirectChat.DirectKey key = chat.current();
        ChatEnvelope envelope = ChatCryptography.seal(key.key(), chat.chatUuid(), key.epoch(), new DirectEvent(message, content));
        // The same envelope (the same event id) goes every time, so the servers keep each event once
        List<DirectChatResult> results = List.of(Retries.idempotent(() -> this.call(
                StandardMethod.CHATS_SEND_DIRECT, parameters("envelopes", List.of(envelope)), DirectChatResult[].class)));
        if(!results.isEmpty() && results.getFirst().error() != 0)
        {
            StandardError error = CodedEnumInterface.fromCode(StandardError.class, results.getFirst().error());
            throw new SocialboxException(error == null ? StandardError.RECIPIENT_REJECTED : error, results.getFirst().message());
        }

        return message;
    }

    /**
     * Retrieves the direct chat identified by the given UUID and ensures that it is active.
     *
     * @param chatUuid the UUID of the direct chat to retrieve
     * @return the active direct chat associated with the given UUID
     * @throws SocialboxException if no direct chat exists for the given UUID or the chat is not active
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

            long after = ((Number) request.get("after")).longValue();
            List<ChatEnvelope> envelopes;
            synchronized(this.relayed)
            {
                envelopes = this.relayed.stream().filter(envelope -> envelope.seq() > after).toList();
            }

            // What this run of the device did not see itself comes from the history it kept on disk
            var history = this.client.getHistory();
            if(history != null && (envelopes.isEmpty() || envelopes.getFirst().seq() > after + 1))
            {
                List<ChatEnvelope> kept = new ArrayList<>();
                for(var item : history.archive(UpdateStreams.DIRECT).latest())
                {
                    try
                    {
                        ChatEnvelope envelope = Codec.decode(Encoding.MSGPACK, item.object(), ChatEnvelope.class);
                        if(envelope != null && envelope.seq() > after)
                        {
                            kept.add(envelope);
                        }
                    }
                    catch(RuntimeException ignored)
                    {
                        // Not an envelope
                    }
                }

                if(kept.size() > envelopes.size())
                {
                    kept.sort(Comparator.comparingLong(ChatEnvelope::seq));
                    envelopes = kept;
                }
            }

            if(envelopes.isEmpty())
            {
                continue;
            }

            try
            {
                Path temporary = Files.createTempFile("socialbox-handoff", ".bin");
                Files.write(temporary, Codec.encode(Encoding.MSGPACK, envelopes));
                FileEntry file = this.client.files().upload(temporary, "chat-handoff", "application/octet-stream", null);
                Files.deleteIfExists(temporary);
                Map<String, Object> answer = new LinkedHashMap<>(request);
                answer.put("file", Codec.toMap(file.reference()));
                this.client.sync().put(HANDOFF, record.getKey(), Codec.encode(Encoding.MSGPACK, answer));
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
            List<ChatEnvelope> envelopes = List.of(Codec.decode(Encoding.MSGPACK, this.client.files().downloadBytes(reference), ChatEnvelope[].class));
            applied.addAll(this.applyEnvelopes(envelopes));
            this.client.files().delete(List.of(reference.fileUuid()));
            this.client.files().deleteEntry(this.client.files().getEntry(reference.host(), reference.fileUuid()));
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
     * @param listener What hears the pushed events.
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
                    if(this.subscribed.getOrDefault(target, Set.of()).contains(name))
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
                int chunk = (int) Math.max(1, target.getServer().information().getProperty(ServerProperty.UPDATES_MAX_STREAMS));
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
                        continue;
                    }

                    Set<String> names = this.subscribed.computeIfAbsent(target, key -> ConcurrentHashMap.newKeySet());
                    for(UpdateCursor cursor : part)
                    {
                        names.add(cursor.stream());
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
                    chat.toString()), false));
        }

        return UpdateCursor.of(chat.toString(), after);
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

        this.typists.typing(opened.chat(), opened.from(), this.typingTtl(opened.chat()));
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

                    UpdatePage page = target.updates().poll(List.of(this.liveCursor(chat, known, StandardMethod.UPDATES_POLL)), null, null, 0).streams()
                            .getFirst();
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
                    ChatEnvelope.class)).toList(), List.of()));
        }
        else if(ChatAddress.parse(stream).isPrivate())
        {
            live.accept(new ChatLive(stream, page.cursor(), List.of(), page.items().stream().map(item -> Codec.convert(item, SealedRecord.class))
                    .toList(), List.of(), List.of()));
        }
        else
        {
            ChatChanges changes = Codec.convert(page.items().getFirst(), ChatChanges.class);
            for(ChatMessageView view : changes.messages())
            {
                if(view.message().type() == ChatMessageType.MESSAGE)
                {
                    this.typists.stopped(stream, view.message().author(), view.message().time());
                }
            }

            live.accept(new ChatLive(stream, page.cursor(), changes.messages(), List.of(), List.of(), this.listServiceMessages(changes)));
        }
    }

    /**
     * Tells the people following a group chat live that this account is typing (chats section 4.1). In a public chat
     * the signal names this account; in a private chat it is sealed under the chat's current content key, so the
     * origin relays it without learning who types. Nothing is stored, so call it again every {@link #typingInterval}
     * while the user types; receivers forget a typist once its time to live passed.
     *
     * @param chat The chat.
     */
    public void typing(ChatAddress chat)
    {
        if(chat.isPrivate())
        {
            PrivateSpaceSession<ChatRecord> session = this.privateSession(chat);
            SpaceSecrets current = session.current();
            byte[] key = SpaceCryptography.contentKey(SpaceType.CHAT, session.getNonce(), current.epoch(), current.member());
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
     * Returns how long a typing signal holds, as the server that relays it advertises ({@code chats_typing_ttl}).
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>} (relayed by this account's own server).
     * @return The time to live (ms).
     */
    public long typingTtl(String chat)
    {
        ServerProperty property = ServerProperty.CHATS_TYPING_TTL;
        try
        {
            SocialboxClient relay = ChatMessage.isDirect(chat) ? this.client : this.origin(ChatAddress.parse(chat));
            return property.clamp(relay.getServer().information().getProperty(property));
        }
        catch(RuntimeException e)
        {
            return property.getDefault();
        }
    }

    /**
     * Returns how often to send typing signals while the user types, which is two thirds of the time to live, so
     * receivers never drop a typist between two signals.
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @return The interval (ms).
     */
    public long typingInterval(String chat)
    {
        return this.typingTtl(chat) * 2 / 3;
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

                ChatTyping typing = ChatCryptography.openSignal(SpaceCryptography.contentKey(SpaceType.CHAT,
                        session.getNonce(), epoch, secrets.member()), chat, signal.sealed());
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
            if(from.equals(this.self()) || time > now + skew || time < now - this.typingTtl(chat) - skew)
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
     * @param position The position read up to.
     */
    public void markRead(String chat, long position)
    {
        if(position <= this.getRead(chat))
        {
            return;
        }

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
                try
                {
                    Thread.sleep(wait);
                }
                catch(InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                }

                this.flushRead(chat);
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
            // Kept for the next mark of this chat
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
     * Returns the group chats the account follows.
     *
     * @return The subscriptions.
     */
    public List<ChatSubscription> listSubscriptions()
    {
        return this.client.sync().getAll(SUBSCRIPTIONS).values().stream().map(value -> Codec.decode(Encoding.MSGPACK, value, ChatSubscription.class)).toList();
    }

    /**
     * Registers what chats do with the actions of their notifications, which is joining or declining the public chat an
     * invitation names.
     *
     * @param notifications The notifications.
     */
    public void registerCommands(NotificationsMethods notifications)
    {
        notifications.registerCommand(NotificationCommand.CHAT_JOIN.getName(), entry -> this.join(linkedChat(entry)));
        notifications.registerCommand(NotificationCommand.CHAT_DECLINE.getName(), entry -> this.append(linkedChat(entry), ChatEntryType.DECLINE, null, null, null, null, null));
    }

    /**
     * Resolves the chat address linked by the specified notification entry and verifies that it identifies
     * a non-private chat owned by the notification sender's domain.
     *
     * @param entry the notification entry whose content link and sender information are used to resolve and validate the linked chat
     * @return the validated linked chat address
     * @throws IllegalArgumentException if the notification does not link to a chat, links to a private chat,
     *                                  is not sent by a host, or links to a chat outside the sender's domain
     */
    private static ChatAddress linkedChat(NotificationEntry entry)
    {
        NotificationLink link = entry.content().link();
        ChatAddress chat = link == null || !FunctionSet.CHATS.getName().equals(link.set()) ? null : ChatAddress.parse(link.address());
        if(chat == null || chat.isPrivate() || !entry.sender().isHost() || !chat.domain().equals(entry.sender().domain()))
        {
            throw new IllegalArgumentException("The notification names no chat of its sender");
        }

        return chat;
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
        ChatContent content = type == ChatMessageType.MESSAGE || type == ChatMessageType.EDIT ? ChatMentions.withMentions(typed) :
                typed;
        ChatMessage message = ChatMessage.create(chat.toString(), this.self(), type, target, replyTo, content, this.session());
        if(!chat.isPrivate())
        {
            // The same signed message (the same id) goes every time, so the chat keeps it once
            SocialboxClient origin = this.origin(chat);
            Retries.idempotent(() -> origin.call(StandardMethod.CHATS_SEND, parameters("chat", chat, "message",
                    message, "content", content == null ? null : ChatMessage.encode(content)), ChatMessageView.class));
            return message;
        }

        PrivateChatView view = this.replayPrivate(chat, false);
        ChatCache cache = this.caches.get(chat.toString());
        String refusal = ChatRules.checkMessage(view.state().at(message.time()), message, content, cache == null ? null : cache.target(target), true);
        if(refusal != null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, refusal);
        }

        this.privateSession(chat).put(List.of(new ChatRecord(null, message, content)));
        if(type == ChatMessageType.MESSAGE)
        {
            ChatRules.Target answered = cache == null || replyTo == null ? null : cache.target(replyTo);
            this.notifyPrivate(chat, view.state(), message, content, answered == null ? null : answered.author());
        }

        return message;
    }


    /**
     * Notifies the members a private chat message mentions, and the author of the message it answers, with a sealed
     * {@code inbox.notification} from this account to each. The origin never reads a private chat, so the sender's
     * client tells them itself. Only current members are told, never this account; a member who blocked this account
     * never receives it (its server drops it). Sent in the background; a notification that cannot be sent is a courtesy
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

        notified.keySet().removeIf(account -> account.equals(this.self()) || account.isHost() || switch(state.roleOf(account))
        {
            case OWNER, ADMIN, MEMBER -> false;
            default -> true;
        });
        if(notified.isEmpty())
        {
            return;
        }

        String title = state.getSettings() == null || state.getSettings().title() == null ? "a private group" : state.getSettings().title();
        String text = content == null ? null : NotificationContent.excerpt(content.text());
        NotificationLink link = new NotificationLink(FunctionSet.CHATS.getName(),
                chat.toString(), String.valueOf(message.messageUuid()));
        UUID thread = NotificationContent.threadUuid(this.self(), chat.topic());
        List<Map.Entry<PeerAddress, String>> targets = notified.entrySet().stream().limit(MAX_PRIVATE_NOTIFIED).toList();
        Thread.ofVirtual().name("socialbox-chats-notify").start(() ->
        {
            for(Map.Entry<PeerAddress, String> target : targets)
            {
                boolean reply = NotificationCategory.CHAT_REPLY.getName().equals(target.getValue());
                NotificationContent notification = new NotificationContent(
                        target.getValue(), (reply ? "A reply in " : "You were mentioned in ") + title, text, 1, link, false,
                        List.of(NotificationAction.open()));
                try
                {
                    this.client.inbox().send(MailDraft.notification(List.of(target.getKey()), notification, thread));
                }
                catch(RuntimeException ignored)
                {
                    // Only a courtesy is lost, because the member still sees the message in the chat
                }
            }
        });
    }

    /**
     * Returns the chat a genuine invitation or rekey message carries, for showing it before answering.
     *
     * @param message The opened message.
     * @return The invitation, or null if the message is not a genuine chat invitation or rekey.
     */
    public ChatInvite readInvite(OpenedMessage message)
    {
        InboxMessageType type = message.message().type();
        if(type != InboxMessageType.CHAT_INVITE && type != InboxMessageType.CHAT_REKEY)
        {
            return null;
        }

        try
        {
            return this.openInvite(message, type);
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
     * Returns whether a chat message of the inbox is applied without asking the user. New keys and declines always are,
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
            case CHAT_REKEY, CHAT_DECLINE -> true;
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

        TrustGrant issued = this.client.contacts().issued(inviter);
        if(issued == null || !issued.has(TrustScope.CHATS) || !inviter.equals(issued.grantee()) || !this.self().equals(issued.grantor()))
        {
            return false;
        }

        try
        {
            return issued.check(this.client.contacts().resolve(this.self()), System.currentTimeMillis(), ProtocolConstant.MAX_CLOCK_SKEW.getValue()) ==
                    GrantStatus.VALID;
        }
        catch(SocialboxException | VerificationException | CryptographyException e)
        {
            return false;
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
            case CHAT_REKEY ->
            {
                ChatAddress chat = this.acceptRekey(message);
                yield chat == null ? null : chat.toString();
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
    private ChatInvite openInvite(OpenedMessage message, InboxMessageType type)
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
     * Returns the private space session associated with the specified private chat.
     * If a session for the chat already exists, the cached session is returned.
     * Otherwise, a new session is created from the chat subscription information.
     *
     * @param chat the private chat address used to locate or create the session
     * @return the private space session for the specified chat
     * @throws SocialboxException if the account does not follow the specified private chat or the subscription nonce is unavailable
     */
    private PrivateSpaceSession<ChatRecord> privateSession(ChatAddress chat)
    {
        return this.privateSessions.computeIfAbsent(chat.toString(), key ->
        {
            ChatSubscription subscription = this.getSubscription(chat);
            if(subscription == null || subscription.nonce() == null)
            {
                throw new SocialboxException(StandardError.NOT_FOUND, "This account does not follow the private chat " + chat);
            }

            return new PrivateSpaceSession<>(this.client, chat, subscription.nonce(), subscription.secrets(), subscription.ownerSecret(), ChatRecord.class,
                    ChatsMethods::classOf);
        });
    }

    /**
     * Unfollows the specified chat by deleting its subscription, removing any
     * associated private session and replay state, and closing the session if one
     * was active.
     *
     * @param chat the chat address to unfollow
     */
    private void unfollow(ChatAddress chat)
    {
        this.client.sync().delete(SUBSCRIPTIONS, chat.toString());
        PrivateSpaceSession<ChatRecord> session = this.privateSessions.remove(chat.toString());
        synchronized(this.replays)
        {
            this.replays.remove(chat.toString());
        }

        if(session != null)
        {
            session.close();
        }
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
     * Determines whether the specified author and signer are considered genuine at the given time.
     *
     * @param author the peer address of the claimed author
     * @param signer the typed key used to verify the signer identity
     * @param time the time at which the genuineness check is evaluated
     * @return true if the author and signer are considered genuine at the specified time; false otherwise
     */
    private boolean isGenuine(PeerAddress author, TypedKey signer, long time)
    {
        return this.isGenuine(author, signer, time, true);
    }

    /**
     * Determines whether the specified signer is a genuine session signer for the given author at the specified time.
     *
     * @param author the peer address of the author whose session signature is being checked
     * @param signer the typed key of the signer to validate
     * @param time the time at which the signer should be considered valid
     * @param recheck whether to force or allow a refreshed validation check
     * @return true if the signer is recognized as a valid session signer for the author; false otherwise
     */
    private boolean isGenuine(PeerAddress author, TypedKey signer, long time, boolean recheck)
    {
        return this.client.contacts().signedBySession(author, signer, time, recheck);
    }

    /**
     * Returns a subscription.
     */
    private ChatSubscription getSubscription(ChatAddress chat)
    {
        byte[] value = this.client.sync().get(SUBSCRIPTIONS, chat.toString());
        return value == null ? null : Codec.decode(Encoding.MSGPACK, value, ChatSubscription.class);
    }

    /**
     * Stores the specified chat subscription in the subscription storage.
     *
     * @param subscription the chat subscription to store
     */
    private void putSubscription(ChatSubscription subscription)
    {
        this.client.sync().put(SUBSCRIPTIONS, subscription.chat().toString(), Codec.encode(Encoding.MSGPACK, subscription));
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
     * Stores the specified direct chat in the backing client using its chat UUID as the key.
     * The chat is encoded with MessagePack before being written to the direct chat namespace.
     *
     * @param chat the direct chat to store
     */
    private void putDirect(DirectChat chat)
    {
        this.client.sync().put(DIRECT, String.valueOf(chat.chatUuid()), Codec.encode(Encoding.MSGPACK, chat));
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

        this.privateSessions.values().forEach(PrivateSpaceSession::close);
    }

    /**
     * Returns what a private chat's record is to its origin's cleanup. Governance (and pins, which carry the pinned
     * message) is kept, and messages are content.
     *
     * @param record The record.
     * @return The class.
     */
    private static RecordClass classOf(ChatRecord record)
    {
        return record.entry() != null ? RecordClass.LOG : RecordClass.CONTENT;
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

        if(member == null)
        {
            throw new IllegalArgumentException("A private chat is asked of one of its members");
        }

        Map<String, Object> content = new LinkedHashMap<>();
        content.put("chat", chat.toString());
        if(note != null)
        {
            content.put("note", note);
        }

        this.client.inbox().send(new MailDraft(InboxMessageType.CHAT_REQUEST, List.of(member), null, null, "Request to join " + chat, note, null,
                content, null, null, null, null, null));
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
}
