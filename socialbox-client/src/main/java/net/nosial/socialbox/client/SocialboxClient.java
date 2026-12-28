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

import java.util.function.Supplier;
import net.nosial.socialbox.client.objects.KeptAccount;
import net.nosial.socialbox.classes.rpc.RpcState;
import net.nosial.socialbox.classes.encoding.capnp.CapnpMapper;
import net.nosial.socialbox.classes.encoding.capnp.CapnpStruct;
import net.nosial.socialbox.classes.encoding.capnp.StructSchema;
import net.nosial.socialbox.classes.rpc.RpcMethods;
import net.nosial.socialbox.objects.rpc.CapabilityIndex;
import net.nosial.socialbox.interfaces.CodedEnumInterface;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.classes.AccountVerifier;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.PasswordAuthenticator;
import net.nosial.socialbox.classes.cryptography.ProofOfWork;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.abstracts.AbstractSpaceMethods;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.client.abstracts.AbstractStreamingTransport;
import net.nosial.socialbox.client.classes.DeviceLink;
import net.nosial.socialbox.client.classes.KeyRing;
import net.nosial.socialbox.client.classes.LocalHistory;
import net.nosial.socialbox.client.classes.Outbox;
import net.nosial.socialbox.client.classes.ProxyTunnel;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.client.classes.Session;
import net.nosial.socialbox.client.classes.UpdateStream;
import net.nosial.socialbox.client.interfaces.ChallengeHandlerInterface;
import net.nosial.socialbox.client.interfaces.HostKeyStoreInterface;
import net.nosial.socialbox.client.interfaces.TransportInterface;
import net.nosial.socialbox.client.interfaces.UpdateListenerInterface;
import net.nosial.socialbox.client.methods.ArchiveMethods;
import net.nosial.socialbox.client.methods.BoardsMethods;
import net.nosial.socialbox.client.methods.BotsMethods;
import net.nosial.socialbox.client.methods.InvitationsMethods;
import net.nosial.socialbox.client.methods.ManagementMethods;
import net.nosial.socialbox.client.methods.P2pMethods;
import net.nosial.socialbox.client.methods.ChatsMethods;
import net.nosial.socialbox.client.methods.ContactsMethods;
import net.nosial.socialbox.client.methods.TransparencyMethods;
import net.nosial.socialbox.client.methods.DocumentsMethods;
import net.nosial.socialbox.client.methods.FilesMethods;
import net.nosial.socialbox.client.methods.HostMethods;
import net.nosial.socialbox.client.methods.InboxMethods;
import net.nosial.socialbox.client.methods.LinksMethods;
import net.nosial.socialbox.client.methods.MovingMethods;
import net.nosial.socialbox.client.methods.NotificationsMethods;
import net.nosial.socialbox.client.methods.PicturesMethods;
import net.nosial.socialbox.client.methods.SettingsMethods;
import net.nosial.socialbox.client.methods.SyncMethods;
import net.nosial.socialbox.client.methods.ReportsMethods;
import net.nosial.socialbox.client.methods.UpdatesMethods;
import net.nosial.socialbox.client.methods.VerificationMethods;
import net.nosial.socialbox.client.objects.AcceptedHostKeys;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.LinkedAccount;
import net.nosial.socialbox.client.objects.ResolvedServer;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.client.transports.HttpTransport;
import net.nosial.socialbox.client.transports.Transports;
import net.nosial.socialbox.enums.CleanupScope;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.EnvelopeType;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.InputType;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.RpcException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.interfaces.FileKey;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.objects.CleanupResult;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.SessionInfo;
import net.nosial.socialbox.objects.SignatureVerification;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.UsageEntry;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountLogPage;
import net.nosial.socialbox.objects.accounts.AccountPins;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.accounts.Heartbeat;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotKey;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.portable.AuthorProof;
import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.Envelope;
import net.nosial.socialbox.objects.protocol.FinishResult;
import net.nosial.socialbox.objects.protocol.SealedEnvelope;
import net.nosial.socialbox.objects.protocol.Visit;
import net.nosial.socialbox.objects.server.DnsRecord;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.objects.server.ServerHello;
import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.objects.accounts.FactorAuthorization;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.objects.updates.UpdatePush;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.Semaphore;

public final class SocialboxClient implements AutoCloseable
{
    public static final String DEFAULT_CLIENT_NAME = "Socialbox Java Client";
    public static final String DEFAULT_CLIENT_VERSION = buildVersion();
    public static final long DEFAULT_TIMEOUT = 30_000L;
    private static final long OWN_STANDING_TTL = 5 * 60_000;
    public static final long KEEPALIVE_INTERVAL = 45_000L;
    private static final ReachPass EMPTY_PASS = new ReachPass(null, null, null, null);
    private static final int MAX_SENDS = 3;
    private static final long MIN_SESSION_LIFETIME = 3L * 86_400_000;
    private static final int MAX_RESTARTS = 10;
    private static final long ACK_DELAY = 1_000L;
    private static final int ACK_PAGES = 4;
    private static final long ACK_PAUSE = 250L;
    private static final long CALL_PATIENCE = 5_000L;
    private static final long INFORMATION_FRESHNESS = 600_000L;
    private static final long OWN_STATE_FRESHNESS = 5_000L;
    private static final long OFFLINE_RETRY = 10_000L;
    private static final long REFILL_WINDOW = 12L * 3600 * 1000;
    private static final long SPACE_HEADS_TIMEOUT = 20_000L;
    private static final long OWN_PROOF_INTERVAL = 300_000L;
    private static final long RENEW_INTERVAL = 60_000L;
    private static final long PROOF_PAUSE = 300_000L;
    public static final int DEFAULT_INBOX_WINDOW = 10_000;

    private final ServerResolver resolver;
    private final String domain;
    private final PeerAddress address;
    private final PeerAddress origin;
    private static final int LOG_ATTEMPTS = 8;
    private static final long GENERATION_LIFETIME = 14L * 24 * 60 * 60 * 1000;
    private static final int MAX_BOX_KEYS = 10;
    private final List<TransportType> transports;
    private final SigningKeyPair identityKeyPair;
    private volatile List<KeyExchangeKeyPair> boxKeys;
    private volatile KeyExchangeKeyPair pendingBoxKey;
    private volatile boolean pendingExported;
    private volatile Map<TypedKey, TypedKey> publishedBoxKeys = Map.of();
    private volatile IdentityFile identity;
    private final KeyRing keyRing;
    private final Object ownLock = new Object();
    private volatile AccountState ownState;
    private volatile OwnStanding ownStanding;
    private final ArrayDeque<Long> refills = new ArrayDeque<>();
    private UUID refillSession;
    private long refillUsed = -1;
    private UUID workedFor;
    private final List<AccountLogEntry> ownEntries = new ArrayList<>();
    private volatile List<AccountLogEntry> importLog;
    private volatile long ownFetched;
    private volatile long ownProved;
    private String keptAccount;
    private final Map<String, Long> syncHeads;
    private final String clientName;
    private final String clientVersion;
    private final Object rpcLock = new Object();
    private final Object sendLock = new Object();
    private final Map<FunctionSet, RpcState.Ref> functionSets = new ConcurrentHashMap<>();
    private final AtomicBoolean flushScheduled = new AtomicBoolean();
    private final AtomicBoolean ackScheduled = new AtomicBoolean();
    private final AtomicInteger pagesDone = new AtomicInteger();
    private final Semaphore pingNow = new Semaphore(0);
    private final Receiver receiver = new Receiver();
    private final UpdateListener updateListener = new UpdateListener();
    private final ExecutorService pages = Executors.newSingleThreadExecutor(Thread.ofVirtual().name("socialbox-pages").factory());
    private volatile RpcState<Void> rpc;
    private volatile RpcState.Pending bootstrap;
    private RpcState<Void> listening;
    private volatile CompletableFuture<SealedEnvelope> finishing;
    private final List<UpdateListenerInterface> updateListeners;
    private final Map<String, SocialboxClient> remoteClients;
    private final Map<String, Long> startedOver = new ConcurrentHashMap<>();
    private final Map<String, Object> remoteLocks;
    private final DocumentsMethods documents;
    private final SettingsMethods settings;
    private final VerificationMethods verification;
    private final SyncMethods sync;
    private final UpdatesMethods updates;
    private final ReportsMethods reports;
    private final ContactsMethods contacts;
    private final TransparencyMethods transparency;
    private final FilesMethods files;
    private final PicturesMethods pictures;
    private final InboxMethods inbox;
    private final BoardsMethods boards;
    private final ArchiveMethods archive;
    private final ChatsMethods chats;
    private final NotificationsMethods notifications;
    private final BotsMethods bots;
    private final ManagementMethods management;
    private final InvitationsMethods invitations;
    private final P2pMethods p2p;
    private final HostMethods host;
    private final LinksMethods links;
    private final MovingMethods moving;
    private final Outbox outbox;
    private final Object reconnectLock = new Object();
    private final AtomicLong connectionGeneration = new AtomicLong();
    private volatile TransportType transportType;
    private volatile TransportInterface transport;
    private volatile ResolvedServer server;
    private volatile long informationAt;
    private volatile long lastAck;
    private volatile Session session;
    private volatile SessionInfo sessionInformation;
    private volatile AccountPins logPins;
    private final List<TransparencyProof> ownReceipts = new ArrayList<>();
    private volatile TypedKey recoveryKey;
    private volatile List<TransparencyProof> importReceipts = List.of();
    private boolean importing;
    private volatile SocialboxClient proxy;
    private volatile ProxyTunnel tunnel;
    private volatile boolean proxyRemote;
    private volatile long timeout = DEFAULT_TIMEOUT;
    private volatile int inboxWindow = DEFAULT_INBOX_WINDOW;
    private volatile LocalHistory history;
    private volatile long reconnectNotBefore;
    private volatile int reconnectFailures;
    private final AtomicBoolean reconnecting = new AtomicBoolean();
    private volatile long offlineUntil;
    private volatile UUID resumes;
    private volatile SocialboxException refusal;
    private volatile boolean keysRefused;
    private volatile long renewNotBefore;
    private volatile long provenUntil;
    private final Set<Object> holds = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    private volatile Thread keepalive;
    private volatile byte[] linkedPasswordKey;

    /**
     * Creates a client; use {@link #builder()} or {@link #restore(SessionFile, ServerResolver)}.
     */
    private SocialboxClient(ServerResolver resolver, String domain, PeerAddress address, List<TransportType> transports,
                            SigningKeyPair identityKeyPair, List<KeyExchangeKeyPair> boxKeys, IdentityFile identity,
                            List<byte[]> rootSecrets, List<byte[]> archiveKeys, Map<Long, byte[]> vaults, Map<String, Long> syncHeads, AccountPins logPins, String clientName,
                            String clientVersion, PeerAddress origin)
    {
        this.resolver = resolver;
        this.domain = domain;
        this.address = address;
        this.origin = origin == null ? address : origin;
        this.transports = List.copyOf(transports);
        this.transportType = this.transports.getFirst();
        this.identityKeyPair = identityKeyPair;
        this.boxKeys = List.copyOf(boxKeys);
        this.identity = identity;
        this.keyRing = new KeyRing(this.origin, rootSecrets, archiveKeys, vaults);
        this.syncHeads = new ConcurrentHashMap<>(syncHeads == null ? Map.of() : syncHeads);
        this.logPins = logPins;
        this.clientName = clientName;
        this.clientVersion = clientVersion;
        this.updateListeners = new CopyOnWriteArrayList<>();
        this.remoteClients = new ConcurrentHashMap<>();
        this.remoteLocks = new ConcurrentHashMap<>();
        this.documents = new DocumentsMethods(this);
        this.settings = new SettingsMethods(this);
        this.verification = new VerificationMethods(this);
        this.sync = new SyncMethods(this, this.syncHeads);
        this.updates = new UpdatesMethods(this);
        this.reports = new ReportsMethods(this);
        this.contacts = new ContactsMethods(this);
        this.transparency = new TransparencyMethods(this);
        this.files = new FilesMethods(this);
        this.pictures = new PicturesMethods(this);
        this.inbox = new InboxMethods(this);
        this.boards = new BoardsMethods(this);
        this.archive = new ArchiveMethods(this);
        this.notifications = new NotificationsMethods(this);
        this.bots = new BotsMethods(this);
        this.management = new ManagementMethods(this);
        this.invitations = new InvitationsMethods(this);
        this.p2p = new P2pMethods(this);
        this.host = new HostMethods(this);
        this.links = new LinksMethods(this);
        this.moving = new MovingMethods(this);
        this.outbox = new Outbox(this);
        this.boards.registerCommands(this.notifications);
        this.chats = new ChatsMethods(this);
        this.chats.registerCommands(this.notifications);
    }

    static
    {
        Cryptography.selfTest();
    }

    /**
     * Returns the version of this client.
     *
     * @return The version.
     */
    private static String buildVersion()
    {
        try(InputStream file = SocialboxClient.class.getResourceAsStream("/socialbox-client.properties"))
        {
            Properties properties = new Properties();
            properties.load(file);
            return properties.getProperty("version");
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns a new builder.
     *
     * @return The builder.
     */
    public static Builder builder()
    {
        return new Builder();
    }

    /**
     * Continues an exported session. The server is resolved and verified again, and the session is renewed.
     *
     * @param file The session file.
     * @param resolver The resolver, null for the default resolver.
     * @return The connected client.
     * @throws SocialboxException If the server no longer accepts the session.
     */
    public static SocialboxClient restore(SessionFile file, ServerResolver resolver)
    {
        SocialboxClient client = fromFile(file, resolver);
        try
        {
            client.openTransport();
            client.renew();
            client.startKeepalive();
        }
        catch(RuntimeException e)
        {
            client.close();
            throw e;
        }

        return client;
    }

    /**
     * Continues an exported session on this device's own copy of the account, without waiting for the server. The history opens and
     * everything in it can be read at once. The connection is opened in the background and again whenever it can be, and until
     * then changes fail with {@code SERVER_UNAVAILABLE}. The session file has to hold the root secrets.
     *
     * @param file The session file.
     * @param history The directory of the account's local history.
     * @param resolver The resolver, null for the default resolver.
     * @return The client, whose history is open.
     * @throws IOException If the directory cannot be used.
     */
    public static SocialboxClient open(SessionFile file, Path history, ServerResolver resolver) throws IOException
    {
        SocialboxClient client = fromFile(file, resolver);
        try
        {
            client.openHistory(history);
        }
        catch(IOException | RuntimeException e)
        {
            client.close();
            throw e;
        }

        client.reconnectSoon();
        client.startKeepalive();
        return client;
    }

    /**
     * Opens a device's own copy of an account with nothing but the identity file, for when the server and the session file are
     * gone, or the server shuts the account out. It reads everything the history holds and never connects. The account goes on
     * at another server with {@link MovingMethods#moveTo}.
     *
     * @param identity The account's identity.
     * @param history The directory of the account's local history.
     * @param resolver The resolver, null for the default resolver.
     * @return The client, whose history is open.
     * @throws IOException If the directory cannot be used.
     * @throws CryptographyException If the history is not of this account, or the identity file is not its current one.
     */
    public static SocialboxClient open(IdentityFile identity, Path history, ServerResolver resolver) throws IOException
    {
        KeptAccount kept = LocalHistory.loadAccount(history);
        if(kept == null || kept.box() == null || kept.entries() == null || kept.entries().isEmpty())
        {
            throw new CryptographyException("This directory holds no account the identity file could open");
        }

        AccountState state = AccountState.replay(kept.entries().getFirst().address(), kept.entries());
        if(!identity.accountKeyPair().publicKey().equals(state.getAccountKey()))
        {
            throw new CryptographyException("The history is not of this account, or its account key was changed since the identity file was exported");
        }

        SyncCryptography.OpenedBox opened = SyncCryptography.openKeyBox(state, kept.box(), identity.accountKexKeyPair());
        PeerAddress address = state.getAddress();
        SessionIdentity session = SessionIdentity.generate(address);
        SocialboxClient client = new SocialboxClient(resolver == null ? ServerResolver.getDefault() : resolver, address.domain(), address, List.of(TransportType.TCP),
                session.signingKeyPair(), List.of(session.kexKeyPair()), identity, opened.roots(), null, Map.of(kept.box().generation(), opened.vault()), null,
                AccountPins.of(identity.logHead(), System.currentTimeMillis()), DEFAULT_CLIENT_NAME, DEFAULT_CLIENT_VERSION, state.getOrigin());
        try
        {
            client.openHistory(history);
        }
        catch(IOException | RuntimeException e)
        {
            client.close();
            throw e;
        }

        return client;
    }

    /**
     * Returns the client of a session file, not connected yet.
     */
    private static SocialboxClient fromFile(SessionFile file, ServerResolver resolver)
    {
        SigningKeyPair identity = file.identityKey() == null ? null : SigningKeyPair.fromPrivateString(file.identityKey());
        List<KeyExchangeKeyPair> boxKeys = new ArrayList<>();
        if(file.encryptionKey() != null)
        {
            boxKeys.add(KeyExchangeKeyPair.fromPrivateString(file.encryptionKey()));
            (file.boxKeys() == null ? List.<String>of() : file.boxKeys()).forEach(key -> boxKeys.add(KeyExchangeKeyPair.fromPrivateString(key)));
        }

        SocialboxClient client = new SocialboxClient(resolver == null ? ServerResolver.getDefault() : resolver, file.domain(), file.address(),
                List.of(file.transport()), identity, boxKeys, null, file.rootSecrets(), file.archiveKeys(), file.vaults(), file.syncHeads(), file.logPins(), file.clientName(),
                file.clientVersion(), file.origin());
        client.resumes = file.sessionUuid();
        return client;
    }

    /**
     * Returns every transport, starting with a preferred one, then TCP, HTTP/3, WebSocket and HTTP. HTTP/3 comes early
     * because it keeps a connection across network changes, and a network that blocks UDP only costs one failed connect.
     *
     * @param preferred The preferred transport.
     * @return The preference list.
     */
    public static List<TransportType> preferenceStartingWith(TransportType preferred)
    {
        List<TransportType> order = new ArrayList<>(List.of(TransportType.TCP, TransportType.HTTP3, TransportType.WEBSOCKET, TransportType.HTTP));
        order.remove(preferred);
        order.addFirst(preferred);
        return order;
    }

    /**
     * Resolves the server, opens a transport and performs the handshake.
     */
    private void connect()
    {
        try
        {
            this.openTransport();
            this.handshake(null);
            this.startKeepalive();
        }
        catch(RuntimeException e)
        {
            this.close();
            throw e;
        }
    }

    /**
     * Resolves the server and opens the first preferred transport the server offers. Every transport is served on the
     * host and port of the DNS record; a server answers a transport it does not offer with TRANSPORT_DISABLED, and its
     * signed information lists the transports it offers, so the next preference is tried.
     *
     * @throws TransportException If the server offers none of the preferred transports.
     */
    private void openTransport()
    {
        DnsRecord record = this.resolver.resolveRecord(this.domain);
        record.crypto().requireSupported();
        SocialboxException last = null;
        this.tunnel = this.proxy == null ? null : new ProxyTunnel(this.proxy, this.domain, () -> this.resolver.resolveRecord(this.domain), this.identity == null);
        for(TransportType type : this.tunnel == null ? this.transports : List.of(TransportType.HTTP))
        {
            TransportInterface candidate = null;
            try
            {
                candidate = this.tunnel != null ? new HttpTransport(record.getEndpoint(type), this.tunnel) : Transports.open(type, record.getEndpoint(type));
                boolean known = this.knowsServer(type, record, candidate);
                ServerInfo information = known ? this.server.information() : candidate.getInformation();
                this.resolver.verify(this.domain, record, information);
                if(information.transports() != null && !information.transports().contains(type))
                {
                    throw new SocialboxException(StandardError.TRANSPORT_DISABLED, String.format("%s does not offer the %s transport", this.domain, type.getName()));
                }

                this.transport = candidate;
                this.transportType = type;
                this.server = new ResolvedServer(this.domain, record, information);
                candidate.setListener(this.receiver);
                if(known)
                {
                    this.refreshInformation((AbstractStreamingTransport) candidate, record);
                }
                else
                {
                    this.informationAt = System.currentTimeMillis();
                }

                return;
            }
            catch(SocialboxException e)
            {
                if(candidate != null)
                {
                    candidate.close();
                }

                // A network that blocks UDP fails HTTP/3 alone, so the next transport is tried then too
                if(e.getError() != StandardError.TRANSPORT_DISABLED && !(type == TransportType.HTTP3 && e.getCause() instanceof IOException))
                {
                    throw e;
                }

                last = e;
            }
            catch(RuntimeException e)
            {
                this.informationAt = 0;
                if(candidate != null)
                {
                    candidate.close();
                }

                throw e;
            }
        }

        if(last != null && last.getError() != StandardError.TRANSPORT_DISABLED)
        {
            throw last;
        }

        throw new TransportException(last == null ? "No transport to try" : last.getMessage(), last);
    }

    /**
     * Returns whether a connection is opened again to a server whose information was fetched a moment ago, over the same
     * transport and DNS record. Using it again saves a round trip. A server that never answered on the last connection
     * is asked first, so one that only accepts connections still backs off.
     *
     * @param type The transport type.
     * @param record The DNS record.
     * @param candidate The transport that would be used.
     * @return Whether the server is known and the transport can be used again.
     */
    private boolean knowsServer(TransportType type, DnsRecord record, TransportInterface candidate)
    {
        ResolvedServer known = this.server;
        return known != null && candidate instanceof AbstractStreamingTransport && type == this.transportType && record.equals(known.record()) &&
                System.currentTimeMillis() - this.informationAt < INFORMATION_FRESHNESS &&
                this.transport instanceof AbstractStreamingTransport last && last.isAnswered();
    }

    /**
     * Fetches the server's information again without holding up the connection, since the server may have restarted
     * with other settings. Information that does not verify closes the connection.
     *
     * @param carrier The transport that is used to fetch the information.
     * @param record The DNS record that was used to open the transport.
     */
    private void refreshInformation(AbstractStreamingTransport carrier, DnsRecord record)
    {
        Thread.ofVirtual().name("socialbox-information").start(() ->
        {
            try
            {
                ServerInfo information = carrier.getInformation();
                this.resolver.verify(this.domain, record, information);
                if(this.transport == carrier)
                {
                    this.server = new ResolvedServer(this.domain, record, information);
                    this.informationAt = System.currentTimeMillis();
                }
            }
            catch(VerificationException e)
            {
                this.informationAt = 0;
                carrier.close();
            }
            catch(RuntimeException ignored)
            {
                // The connection failed, which its calls find out themselves
            }
        });
    }

    /**
     * Performs the handshake. It sends the hello, checks the host key and the transcript signature, derives the keys
     * and sends the FINISH that says who the session is and proves it.
     *
     * @param renews The session to continue, null to open a new one.
     */
    private void handshake(UUID renews)
    {
        DnsRecord record = this.server.record();
        KeyExchangeKeyPair ephemeral = KeyExchangeKeyPair.generate();
        ClientHello clientHello = new ClientHello(Protocol.VERSION, record.crypto(), ephemeral.publicKey(), this.domain);

        ServerHello serverHello = this.transport.hello(clientHello);
        if(serverHello == null || !ServerResolver.isActiveKey(record, serverHello.hostKey()) ||
                !this.resolver.isTrusted(this.domain, record, serverHello.hostKey(), List.of()))
        {
            this.resolver.invalidate(this.domain);
            throw new VerificationException(VerificationException.Reason.DNS_MISMATCH, String.format("The handshake of %s is signed by a host key that is not published in DNS or not pinned",
                    this.domain));
        }

        Session.Established established = Session.establish(clientHello, serverHello, ephemeral,
                ProtocolConstant.REPLAY_WINDOW.getInt(), ProtocolConstant.MAX_CLOCK_SKEW.getValue());
        IdentityFile shown = renews == null ? this.identity : null;
        SealedEnvelope finish = established.session().sealFinish(established.transcript(), new ClientFinish(this.address,
                this.identityKeyPair == null ? null : this.identityKeyPair.publicKey(), shown == null ? null : shown.genesis(), renews, this.visit(), this.clientName,
                this.clientVersion, null, null), this.identityKeyPair, shown == null ? null : shown.accountKeyPair());
        CompletableFuture<SealedEnvelope> answer = new CompletableFuture<>();
        this.finishing = answer;
        try
        {
            this.transport.send(finish, 0);
            FinishResult result = established.session().openFinish(await(answer, this.timeout));
            if(result.error() != null || result.session() == null)
            {
                throw refused(result.error());
            }

            this.replaceSession(established.session());
            this.sessionInformation = result.session();
        }
        finally
        {
            this.finishing = null;
        }
    }

    /**
     * Returns what lets the server of another domain ask about this session at its home server, null at home and for sessions
     * that belong to no account.
     *
     * @return The visit, null at home and for sessions that belong to no account.
     */
    private Visit visit()
    {
        return this.address == null || this.address.isHost() || this.address.domain().equals(this.domain) ? null :
                Visit.create(this.address, this.domain, this.identityKeyPair);
    }

    /**
     * Returns the transport error of a refused finish, as the server would have sent it had it not been sealed.
     *
     * @param failure The handshake failure, null if the server answered nothing.
     * @return The transport exception.
     */
    private static TransportException refused(FinishResult.Failure failure)
    {
        if(failure == null)
        {
            return new TransportException(StandardError.RPC_BAD_REQUEST, "The server answered the handshake with nothing");
        }

        StandardError error = CodedEnumInterface.fromCode(StandardError.class, failure.code());
        error = error == null ? StandardError.UNKNOWN : error;
        Map<String, Object> data = new HashMap<>();
        if(failure.data() instanceof Map<?, ?> map)
        {
            map.forEach((key, value) -> data.put(String.valueOf(key), value));
        }

        Long retryAfter = data.get(SocialboxException.RETRY_AFTER) instanceof Number seconds ? seconds.longValue() : null;
        StandardError reported = error.isTransport() ? error : switch(error)
        {
            case RATE_LIMITED -> StandardError.TOO_MANY_REQUESTS;
            case INTERNAL_SERVER_ERROR -> StandardError.SERVER_ERROR;
            default -> StandardError.HANDSHAKE_REFUSED;
        };
        if(reported == StandardError.HANDSHAKE_REFUSED)
        {
            data.put("reason", failure.code());
        }

        return new TransportException(reported, failure.message(), data, null, 0, retryAfter, null);
    }

    /**
     * Puts a session in place of the one before. Its RPC starts over, so calls still waiting on the old one fail and
     * followers subscribe again.
     *
     * @param established The new session.
     */
    private void replaceSession(Session established)
    {
        RpcState<Void> old;
        synchronized(this.rpcLock)
        {
            old = this.rpc;
            this.rpc = null;
            this.functionSets.clear();
            this.session = established;
            this.keysRefused = false;
        }

        this.connectionGeneration.incrementAndGet();
        if(old != null)
        {
            old.fail(new TransportException("The session was renewed"));
        }
    }

    /**
     * Continues the session under new transport keys with a new handshake. Anonymous sessions and those of
     * servers have nothing to carry over and are opened anew.
     *
     * @throws TransportException With SESSION_EXPIRED if the session ended.
     */
    private void renew()
    {
        synchronized(this.reconnectLock)
        {
            this.renewNotBefore = System.currentTimeMillis() + RENEW_INTERVAL;
            this.handshake(this.address == null || this.address.isHost() ? null : this.getSessionUuid());
            this.getSessionState();
        }
    }

    /**
     * Renews the session in the background once its keys are a day old and nothing runs that would break.
     */
    private void renewSoon()
    {
        Session current = this.session;
        if(!this.isRenewalDue(current) || System.currentTimeMillis() < this.renewNotBefore)
        {
            return;
        }

        this.renewNotBefore = System.currentTimeMillis() + RENEW_INTERVAL;
        Thread.ofVirtual().name("socialbox-renew").start(() ->
        {
            try
            {
                synchronized(this.reconnectLock)
                {
                    if(this.session == current && this.isRenewalDue(current))
                    {
                        this.renew();
                    }
                }
            }
            catch(RuntimeException ignored)
            {
                // The session goes on under its keys, and this is tried again
            }
        });
    }

    /**
     * Returns whether the session is due for renewal, which is when it is old enough and nothing runs that would break.
     *
     * @param current The current session.
     * @return Whether the session is due for renewal.
     */
    private boolean isRenewalDue(Session current)
    {
        RpcState<Void> state = this.rpc;
        return current != null && !this.closed && current.getAge() >= ProtocolConstant.SESSION_RENEWAL.getValue() && System.currentTimeMillis() >= this.provenUntil && this.isConnected() &&
                this.holds.isEmpty() && (state == null || state.pendingCalls() == 0);
    }

    /**
     * Returns the session something is about to be proven for, such as an answer for the password. The session is not renewed
     * on its own for a while then, so the server gets the proof from the session it names.
     *
     * @return The session identifier, null without a session.
     */
    public UUID provingSession()
    {
        synchronized(this.reconnectLock)
        {
            this.provenUntil = System.currentTimeMillis() + PROOF_PAUSE;
            return this.getSessionUuid();
        }
    }

    /**
     * Keeps the session from being renewed on its own while something runs that would break, such as a transfer or a call.
     *
     * @param work What runs, given to {@link #release} once it ended.
     */
    public void hold(Object work)
    {
        this.holds.add(work);
    }

    /**
     * Ends a {@link #hold}.
     *
     * @param work What ran.
     */
    public void release(Object work)
    {
        this.holds.remove(work);
    }

    /**
     * Solves a registration's proof-of-work challenge, once per session, and only the challenge intended for
     * this server and session, so a server cannot spend the device's power on work of its choosing.
     *
     * @param challenge The challenge.
     * @return The solution.
     */
    private String solveProofOfWork(Challenge challenge)
    {
        Object encoded = challenge.parameters() == null ? null : challenge.parameters().get("challenge");
        Object bits = challenge.parameters() == null ? null : challenge.parameters().get("bits");
        UUID session = this.provingSession();
        if(!(encoded instanceof String text) || !(bits instanceof Number number) || session == null ||
                !Arrays.equals(Base64Url.decode(text), ProofOfWork.registrationChallenge(this.domain, session)))
        {
            throw new IllegalArgumentException("The proof-of-work challenge is malformed");
        }

        synchronized(this.refills)
        {
            if(session.equals(this.workedFor))
            {
                throw new IllegalArgumentException("The server asked for a second proof of work for one session");
            }

            this.workedFor = session;
        }

        return Long.toString(ProofOfWork.solve(Base64Url.decode(text), number.intValue()));
    }

    /**
     * Answers the session's challenges until it is authenticated or no challenge is left that can be answered.
     * A password is never sent. Setting one sends the public key derived from it, and answering for one a signature.
     *
     * @param handler The challenge handler.
     * @return The final session state.
     * @throws SocialboxException If a required challenge cannot be completed.
     */
    public SessionInfo completeChallenges(ChallengeHandlerInterface handler)
    {
        for(int round = 0; round < 64; round++)
        {
            SessionInfo state = this.getSessionState();
            if(state.authenticated())
            {
                this.linkedPasswordKey = null;
            }

            if(state.authenticated() || state.challenges() == null || state.challenges().isEmpty())
            {
                return state;
            }

            if(this.identity != null && this.recoveryKey == null && !this.importing && state.flags().contains(SessionFlag.REGISTRATION_REQUIRED))
            {
                throw noRecoveryKey();
            }

            boolean progressed = false;
            List<Challenge> invitation = state.challenges().stream().filter(challenge -> challenge.flag() == SessionFlag.VER_INVITATION).toList();
            if(invitation.isEmpty() && state.challenges().stream().anyMatch(challenge -> challenge.flag() == SessionFlag.LOG_IMPORT))
            {
                // A moved account's log comes before the steps left
                this.sendImportLog();
                continue;
            }

            for(Challenge challenge : invitation.isEmpty() ? state.challenges() : invitation)
            {
                if(challenge.flag() == SessionFlag.LOG_SESSION)
                {
                    // Answered with the account key once every other challenge is done
                    continue;
                }

                if(challenge.method() == null)
                {
                    if(challenge.optional())
                    {
                        continue;
                    }

                    throw new SocialboxException(StandardError.UNSUPPORTED_CHALLENGE,
                            String.format("The server requires the unsupported challenge %s", challenge.flag()));
                }

                // A proof of work is the device's to answer, never the user's
                String answer = challenge.flag() == SessionFlag.VER_PROOF_OF_WORK ? solveProofOfWork(challenge) : handler.answer(challenge);
                if(answer == null)
                {
                    if(challenge.optional())
                    {
                        continue;
                    }

                    throw new SocialboxException(StandardError.AUTHENTICATION_REQUIRED, String.format("The challenge %s was not answered",
                            challenge.flag()));
                }

                Map<String, Object> parameters = new LinkedHashMap<>();
                if(challenge.parameters() != null)
                {
                    parameters.putAll(challenge.parameters());
                }

                if(challenge.flag() == SessionFlag.VER_PROOF_OF_WORK)
                {
                    parameters.clear();
                    parameters.put("solution", Long.parseLong(answer));
                }
                else if(challenge.input() != null && challenge.input().parameter() != null)
                {
                    parameters.put(challenge.input().parameter(), challenge.input().type() != InputType.PASSWORD ? answer :
                            challenge.flag() == SessionFlag.SET_PASSWORD ? this.passwordKeyPair(answer).publicKey() : this.provePassword(challenge.method(), answer));
                }

                boolean accepted;
                try
                {
                    accepted = !Boolean.FALSE.equals(this.call(challenge.method(), parameters, 0));
                }
                catch(SocialboxException e)
                {
                    if(e.getError() != StandardError.INCORRECT_ANSWER)
                    {
                        throw e;
                    }

                    accepted = false;
                }

                handler.onResult(challenge, accepted);
                progressed = true;
                // Challenges can depend on each other (one-time password setup needs the password); refresh after each
                break;
            }

            if(!progressed && state.challenges().stream().anyMatch(challenge -> challenge.flag() == SessionFlag.LOG_SESSION))
            {
                this.logSession();
                progressed = true;
            }

            if(!progressed)
            {
                return state;
            }
        }

        return this.getSessionState();
    }

    /**
     * Calls a method by name and returns its result, typed as the method declares.
     *
     * @param method The method name.
     * @param parameters The parameters, may be null.
     * @param timeoutMillis How long to wait for the answer at least, 0 for the default.
     * @return The result.
     * @throws SocialboxException If the server answered with an error.
     * @throws TransportException If the client is not connected or the server does not answer.
     */
    public Object call(String method, Map<String, Object> parameters, long timeoutMillis)
    {
        StandardMethod standard = NamedEnumInterface.fromName(StandardMethod.class, method);
        if(standard == null || !standard.getName().equals(method))
        {
            throw new RpcException(StandardError.RPC_METHOD_NOT_FOUND, String.format("Unknown method '%s'", method), null, method);
        }

        return this.call(standard, parameters, timeoutMillis);
    }

    /**
     * Calls a standard method and returns its result, typed as the method declares.
     *
     * @param method The method.
     * @param parameters The parameters, may be null.
     * @param timeoutMillis How long to wait for the answer at least, 0 for the default.
     * @return The result.
     * @throws SocialboxException If the server answered with an error.
     */
    public Object call(StandardMethod method, Map<String, Object> parameters, long timeoutMillis)
    {
        int restarts = 0;
        boolean refilled = false;
        for(int attempt = 1; ; attempt++)
        {
            RpcState.Pending pending = this.start(method, parameters);
            RpcState<Void> sentOn = this.rpc;
            this.flushRpc(0);
            try
            {
                Object result = this.await(method, pending, timeoutMillis);
                this.renewSoon();
                return result;
            }
            catch(RpcRestarted e)
            {
                if(++restarts > MAX_RESTARTS)
                {
                    throw e;
                }

                attempt--;
            }
            catch(RpcException e)
            {
                if(!refilled && this.refill(method, e))
                {
                    // A spent budget the call never ran against; sent once more after the refill
                    refilled = true;
                    attempt--;
                    continue;
                }

                if(e.getError() == StandardError.RPC_BAD_REQUEST && attempt == 1)
                {
                    this.restartRpc(e, sentOn);
                    continue;
                }

                ReplayRefusal refusal = replayRefusal(e);
                Session current = this.session;
                if(refusal == null || current == null || !current.advancePast(refusal.highest()))
                {
                    throw e;
                }

                this.restartRpc(e, sentOn);
                if(!refusal.stale() || attempt >= MAX_SENDS)
                {
                    throw e;
                }
            }
            catch(SocialboxException e)
            {
                if(refilled || !this.refill(method, e))
                {
                    throw e;
                }

                refilled = true;
                attempt--;
            }
        }
    }

    /**
     * Answers a {@code RATE_LIMITED} refusal that offers a refill by solving its proof of work
     * and calling {@code sessionsRefill}. Class budgets are charged before a method runs, so the refused call never ran
     * and may be sent again.
     *
     * @param method The refused call's method.
     * @param error The refusal.
     * @return True if the budgets were refilled.
     */
    private boolean refill(StandardMethod method, SocialboxException error)
    {
        if(error.getError() != StandardError.RATE_LIMITED || method == StandardMethod.SESSIONS_REFILL ||
                !(error.getData() instanceof Map<?, ?> data) || !(data.get("refill") instanceof Map<?, ?> refill) ||
                !(refill.get("challenge") instanceof String challenge) || !(refill.get("bits") instanceof Number bits) ||
                !(refill.get("n") instanceof Number used) || bits.intValue() < 1 || bits.intValue() > ProofOfWork.MAX_BITS)
        {
            return false;
        }

        // Only the named challenge, each count once, and at most MAX_REFILLS in 12 hours, whatever the server asks
        UUID session = this.provingSession();
        long now = System.currentTimeMillis();
        synchronized(this.refills)
        {
            if(session == null || !Arrays.equals(Base64Url.decode(challenge), ProofOfWork.refillChallenge(this.domain, session, used.longValue())) ||
                    (session.equals(this.refillSession) && used.longValue() <= this.refillUsed))
            {
                return false;
            }

            this.refills.removeIf(time -> now - time > REFILL_WINDOW);
            if(this.refills.size() >= ProtocolConstant.MAX_REFILLS.getInt())
            {
                return false;
            }

            this.refills.add(now);
            this.refillSession = session;
            this.refillUsed = used.longValue();
        }

        try
        {
            long solution = ProofOfWork.solve(Base64Url.decode(challenge), bits.intValue());
            this.call(StandardMethod.SESSIONS_REFILL, Map.of("solution", solution), 0);
            return true;
        }
        catch(SocialboxException | IllegalArgumentException e)
        {
            return false;
        }
    }

    /**
     * Starts a batch, which sends several calls in one sealed envelope. Each call is answered on its own; one call's
     * error never fails the others.
     *
     * @return The batch.
     */
    public RpcBatch batch()
    {
        return new RpcBatch(this);
    }

    /**
     * Queues a call of a standard method on the function set's capability, without sending it.
     *
     * @param method The method.
     * @param parameters The parameters, may be null. A value that is an {@link RpcState.Target} is passed as a capability.
     * @return The pending call.
     * @throws TransportException If the client is not connected.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if the method does not take the parameters,
     *                            RPC_METHOD_NOT_FOUND if the server does not run the method's function set.
     */
    RpcState.Pending start(StandardMethod method, Map<String, Object> parameters)
    {
        this.requireConnected();
        if(this.server != null && method.getFunctionSet() != FunctionSet.MANAGEMENT && !this.server.information().supports(method.getFunctionSet()))
        {
            throw new SocialboxException(StandardError.RPC_METHOD_NOT_FOUND, String.format("%s does not run the %s function set", this.domain,
                    method.getFunctionSet().getName()));
        }

        boolean capabilities = parameters != null && parameters.values().stream().anyMatch(value -> value instanceof RpcState.Target<?>);
        Record prepared = capabilities ? null : RpcMethods.params(method, parameters);
        synchronized(this.rpcLock)
        {
            RpcState<Void> state = this.rpc();
            if(this.listening != state)
            {
                this.registerListener(state);
            }

            return this.queue(state, method, parameters, prepared);
        }
    }

    /**
     * Registers the update listener on a fresh RPC state, in the envelope of the call that starts it. It only registers
     * the listener (an empty list of streams), so the server pushes the session's default streams once it is
     * authenticated, unless the session opted out of them. A failure leaves the next call to try again.
     *
     * @param state The RPC state.
     */
    private void registerListener(RpcState<Void> state)
    {
        this.listening = state;
        RpcState.Pending registration = this.queue(state, StandardMethod.UPDATES_SUBSCRIBE,
                Map.of("listener", this.updateListener, "streams", List.of()), null);
        registration.result().whenComplete((returned, error) ->
        {
            if(error != null)
            {
                synchronized(this.rpcLock)
                {
                    if(this.listening == state)
                    {
                        this.listening = null;
                    }
                }
            }
        });
    }

    /**
     * Queues a call on the function set's capability of an RPC state. Runs under the RPC lock.
     *
     * @param state The RPC state.
     * @param method The method.
     * @param parameters The parameters, may be null.
     * @return The pending call.
     */
    private RpcState.Pending queue(RpcState<Void> state, StandardMethod method, Map<String, Object> parameters, Record prepared)
    {
        RpcMethods.Entry entry = RpcMethods.entry(method);
        RpcState.Ref target = this.functionSets.computeIfAbsent(method.getFunctionSet(), set ->
                state.call(this.bootstrap.pipeline(), RpcMethods.SESSION_INTERFACE, set.getIndex(), (content, caps) -> {}, true).pipeline(0));
        return state.call(target, entry.interfaceId(), entry.ordinal(), (content, caps) ->
        {
            if(prepared != null)
            {
                RpcMethods.writeParams(method, prepared, content);
            }
            else
            {
                RpcMethods.writeParams(method, withCapabilities(parameters, caps), content);
            }
        });
    }

    /**
     * Waits for a call to return. If the connection stays silent meanwhile it is pinged early, so a call on a
     * connection that died fails soon and the connection is opened again.
     *
     * @param pending The pending call.
     * @param timeoutMillis How long to wait, 0 for the default.
     * @return The result.
     * @throws ExecutionException If the call failed.
     * @throws InterruptedException If the thread was interrupted while waiting.
     * @throws TimeoutException If the call timed out.
     */
    private RpcState.Returned awaitReturn(RpcState.Pending pending, long timeoutMillis) throws ExecutionException, InterruptedException, TimeoutException
    {
        long left = timeoutMillis;
        if(left > CALL_PATIENCE && this.transport instanceof AbstractStreamingTransport carrier)
        {
            try
            {
                return pending.result().get(CALL_PATIENCE, TimeUnit.MILLISECONDS);
            }
            catch(TimeoutException e)
            {
                left -= CALL_PATIENCE;
                if(carrier.getSilence() >= CALL_PATIENCE)
                {
                    this.pingNow.release();
                }
            }
        }

        return pending.result().get(left, TimeUnit.MILLISECONDS);
    }

    /**
     * Waits for a call's result.
     *
     * @param method The method.
     * @param pending The pending call.
     * @param timeoutMillis How long to wait, 0 for the default.
     * @return The result.
     * @throws RpcException If the server answered with an error.
     * @throws TransportException If the call failed on the way or timed out.
     */
    Object await(StandardMethod method, RpcState.Pending pending, long timeoutMillis)
    {
        RpcState.Returned returned;
        try
        {
            returned = this.awaitReturn(pending, timeoutMillis > 0 ? timeoutMillis : this.timeout);
        }
        catch(ExecutionException e)
        {
            if(e.getCause() instanceof TransportException transport)
            {
                throw transport;
            }

            if(e.getCause() instanceof SocialboxException error)
            {
                throw new RpcException(error.getError(), error.getMessage(), error.getData(), method.getName());
            }

            throw new TransportException("The call failed", e.getCause());
        }
        catch(TimeoutException e)
        {
            this.cancel(pending, new TransportException("Timed out waiting for the server", e));
            throw new TransportException("Timed out waiting for the server", e);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            this.cancel(pending, new TransportException("Interrupted while waiting for the server", e));
            throw new TransportException("Interrupted while waiting for the server", e);
        }

        try
        {
            return RpcMethods.readResults(method, returned.content());
        }
        catch(SocialboxException e)
        {
            throw new RpcException(e.getError(), e.getMessage(), e.getData(), method.getName());
        }
        catch(RuntimeException e)
        {
            throw new TransportException(StandardError.RPC_BAD_REQUEST, "The server's result of " + method.getName() + " is malformed", e);
        }
    }

    /**
     * Sends what waits in the session's RPC, in as many envelopes as it takes. On HTTP, with a wait, it then sends an
     * empty envelope that the server holds until it has something for the session.
     *
     * @param waitMillis How long an HTTP request may wait for pushes, 0 for none.
     * @throws SocialboxException If the transport failed; the session's RPC then starts over.
     */
    void flushRpc(long waitMillis)
    {
        RpcState<Void> state;
        Session current;
        synchronized(this.rpcLock)
        {
            // Together, since a renewal replaces both
            state = this.rpc;
            current = this.session;
        }

        TransportInterface carrier = this.transport;
        if(state == null || current == null || carrier == null)
        {
            return;
        }

        while(true)
        {
            SealedEnvelope envelope;
            CompletableFuture<?> blocker = null;
            boolean onlyWaiting = false;
            synchronized(this.sendLock)
            {
                this.pagesDone.set(0);
                byte[] body = state.flush();
                if(body == null)
                {
                    if(waitMillis > 0)
                    {
                        body = RpcState.emptyMessages();
                        onlyWaiting = true;
                    }
                    else
                    {
                        blocker = state.blocker();
                        if(blocker == null)
                        {
                            return;
                        }
                    }
                }

                envelope = body == null ? null : current.sealMessages(body);
            }

            if(blocker != null)
            {
                try
                {
                    blocker.handle((ignored, error) -> null).get(this.timeout, TimeUnit.MILLISECONDS);
                }
                catch(TimeoutException | ExecutionException e)
                {
                    return;
                }
                catch(InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                    return;
                }

                continue;
            }

            try
            {
                carrier.send(envelope, onlyWaiting ? waitMillis : 0);
            }
            catch(SocialboxException e)
            {
                // A wait the caller gave up on carried no calls, so the calls in flight on other requests stay
                if(!(onlyWaiting && Thread.currentThread().isInterrupted()))
                {
                    this.resetRpc(e);
                }

                throw e;
            }

            if(onlyWaiting)
            {
                return;
            }
        }
    }

    /**
     * Waits on HTTP for what the server has for the session (pushes), up to a time. Streaming transports receive it
     * as it comes, so this only sends what waits.
     *
     * @param waitMillis The longest wait.
     */
    public void awaitPushes(long waitMillis)
    {
        this.requireConnected();
        this.rpc();
        this.flushRpc(this.transportType.isStreaming() ? 0 : waitMillis);
    }

    /**
     * Returns the update listener capability, which {@code updatesSubscribe} registers.
     *
     * @return The capability.
     */
    public RpcState.Target<Void> getUpdateListener()
    {
        return this.updateListener;
    }

    /**
     * Returns the session's RPC state, starting a fresh one (with its Bootstrap, which tells the server to drop the
     * old one) when there is none.
     *
     * @return The RPC state.
     */
    private RpcState<Void> rpc()
    {
        synchronized(this.rpcLock)
        {
            RpcState<Void> state = this.rpc;
            if(state == null || state.isAborted())
            {
                state = new RpcState<>(null, RpcState.Limits.DEFAULT, this::scheduleFlush);
                this.functionSets.clear();
                this.bootstrap = state.bootstrap();
                this.rpc = state;
            }

            return state;
        }
    }

    /**
     * Drops the session's RPC state after a failure; every waiting call fails with it. The next call starts afresh, and
     * the generation changes so followers subscribe again.
     *
     * @param cause The failure.
     */
    private void resetRpc(SocialboxException cause)
    {
        if(cause.getError() == StandardError.SESSION_EXPIRED)
        {
            // Nobody signed that, so it only makes the next call renew first. The calls that failed are not sent again
            this.keysRefused = true;
        }

        this.resetRpc(cause, null);
    }

    /**
     * Starts the RPC over after a call was refused in a way that means its envelope never ran (a replay refusal, a
     * target the server no longer knows). The other calls waiting on the state fail with {@link RpcRestarted}, which
     * sends them again. Only the state the refused call went out on is replaced, so refusals of one old state do not
     * replace one new state after another.
     *
     * @param refusal The refusal.
     * @param sentOn The RPC state the refused call was sent on.
     */
    private void restartRpc(SocialboxException refusal, RpcState<Void> sentOn)
    {
        this.resetRpc(new RpcRestarted(refusal), sentOn);
    }

    private void resetRpc(SocialboxException cause, RpcState<Void> expected)
    {
        RpcState<Void> old;
        synchronized(this.rpcLock)
        {
            if(expected != null && this.rpc != expected)
            {
                // Another call already started the RPC over
                return;
            }

            old = this.rpc;
            this.rpc = null;
            this.functionSets.clear();
        }

        if(old != null)
        {
            old.fail(cause);
            this.connectionGeneration.incrementAndGet();
        }
    }

    /**
     * A call that waited on an RPC state another call's refusal replaced. It did not get an answer, and is sent again.
     */
    private static final class RpcRestarted extends TransportException
    {
        private RpcRestarted(SocialboxException refusal)
        {
            super(refusal.getError(), "The RPC started over: " + refusal.getMessage(), refusal);
        }
    }

    /**
     * Cancels an ongoing RPC operation with the provided pending state and error details.
     *
     * @param pending the pending state of the RPC operation to be canceled
     * @param error the error details associated with the cancellation
     */
    private void cancel(RpcState.Pending pending, SocialboxException error)
    {
        RpcState<Void> state = this.rpc;
        if(state != null)
        {
            state.cancel(pending, error);
        }
    }

    /**
     * Sends what waits (acknowledgements of pushes, finishes) within a second, together, rather than one envelope each.
     */
    private void scheduleFlush()
    {
        this.flushLater(this.flushScheduled, ACK_DELAY);
    }

    /**
     * Counts a page that was taken in. The server sends only a few pages ahead of their answers, so once several wait
     * they are answered without the usual delay, at most a few times a second.
     */
    private void pageDone()
    {
        if(this.pagesDone.incrementAndGet() >= ACK_PAGES)
        {
            long now = System.currentTimeMillis();
            long wait = Math.clamp(this.lastAck + ACK_PAUSE - now, 0L, ACK_PAUSE);
            if(this.flushLater(this.ackScheduled, wait))
            {
                this.lastAck = now + wait;
            }
        }
    }

    /**
     * Schedules a flush of the session's RPC state after a delay, if not already scheduled.
     *
     * @param scheduled an atomic boolean indicating whether a flush is already scheduled
     * @param delay the delay in milliseconds before the flush should occur
     * @return true if a flush was scheduled, false if one was already scheduled or the client is closed
     */
    private boolean flushLater(AtomicBoolean scheduled, long delay)
    {
        if(this.closed || !scheduled.compareAndSet(false, true))
        {
            return false;
        }

        Thread.ofVirtual().name("socialbox-flush").start(() ->
        {
            try
            {
                Thread.sleep(delay);
            }
            catch(InterruptedException e)
            {
                return;
            }
            finally
            {
                scheduled.set(false);
            }

            try
            {
                this.flushRpc(0);
            }
            catch(RuntimeException ignored)
            {
                // The RPC started over; the next call sends again
            }
        });
        return true;
    }

    /**
     * Throws if no transport is open and it cannot be opened again, or if the server refuses to go on with the session.
     */
    private void requireConnected()
    {
        if(this.getSessionUuid() != null && (this.session == null || !this.isConnected()))
        {
            this.reconnect();
        }

        if(this.session == null || !this.isConnected())
        {
            SocialboxException reason = this.refusal;
            if(reason != null)
            {
                throw reason;
            }

            long retryAfter = Math.max(1L, (this.reconnectNotBefore - System.currentTimeMillis() + 999) / 1000);
            throw new TransportException(StandardError.SERVER_UNAVAILABLE, "The client is not connected", Map.of(SocialboxException.RETRY_AFTER, retryAfter),
                    null, 0, retryAfter, null);
        }

        if(this.keysRefused && System.currentTimeMillis() >= this.renewNotBefore)
        {
            synchronized(this.reconnectLock)
            {
                if(this.keysRefused)
                {
                    this.keysRefused = false;
                    this.renew();
                }
            }
        }
    }

    /**
     * Processes the given parameters map to replace any instances of {@code RpcState.Target<?>}
     * with corresponding {@code CapabilityIndex} objects based on the provided capability table.
     *
     * @param parameters the map containing keys and values, where values may include instances of {@code RpcState.Target<?>}
     * @param caps the capability table used to manage and assign capabilities of type {@code RpcState.Target<Void>}
     * @return a new map where any {@code RpcState.Target<?>} values have been replaced with
     *         {@code CapabilityIndex} objects, or the original map if no replacements were necessary
     */
    private static Map<String, Object> withCapabilities(Map<String, Object> parameters, RpcState.CapTable<Void> caps)
    {
        if(parameters == null || parameters.values().stream().noneMatch(value -> value instanceof RpcState.Target<?>))
        {
            return parameters;
        }

        Map<String, Object> replaced = new LinkedHashMap<>(parameters);
        replaced.replaceAll((name, value) ->
        {
            if(value instanceof RpcState.Target<?> target)
            {
                @SuppressWarnings("unchecked")
                RpcState.Target<Void> own = (RpcState.Target<Void>) target;
                return new CapabilityIndex(caps.add(own));
            }

            return value;
        });
        return replaced;
    }

    private final class Receiver implements TransportInterface.Listener
    {
        @Override
        public void onEnvelope(SealedEnvelope sealed)
        {
            CompletableFuture<SealedEnvelope> answer = SocialboxClient.this.finishing;
            if(answer != null && !answer.isDone() && sealed.header().type() == EnvelopeType.FINISH)
            {
                answer.complete(sealed);
                return;
            }

            Session current = SocialboxClient.this.session;
            if(current == null)
            {
                return;
            }

            CapnpStruct.Reader messages;
            try
            {
                Envelope envelope = current.open(sealed);
                messages = RpcState.readMessages(envelope.body(), ProtocolConstant.MAX_FRAME_SIZE.getInt());
            }
            catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
            {
                // Forged, replayed or malformed; dropped. Calls it would have answered time out
                return;
            }

            try
            {
                SocialboxClient.this.rpc().receive(messages, null);
            }
            catch(RpcState.AbortException | IllegalArgumentException | org.capnproto.DecodeException e)
            {
                SocialboxClient.this.resetRpc(new TransportException(StandardError.RPC_BAD_REQUEST, "The server broke the RPC protocol: " + e.getMessage(), e));
            }
        }

        @Override
        public void onError(long ref, SocialboxException error)
        {
            CompletableFuture<SealedEnvelope> answer = SocialboxClient.this.finishing;
            if(answer != null && !answer.isDone())
            {
                answer.completeExceptionally(error);
                return;
            }

            // A refused envelope, or a lost connection. Whether the calls it carried ran is unknown, so they fail, and
            // the RPC starts over
            SocialboxClient.this.resetRpc(error);
        }
    }

    private final class UpdateListener implements RpcState.Target<Void>
    {
        private static final StructSchema PUSH = CapnpMapper.structOf(UpdatePush.class);

        @Override
        public RpcState.Results call(long interfaceId, int methodId, RpcState.Call<Void> call)
        {
            if(interfaceId != RpcMethods.LISTENER_INTERFACE || methodId != 0)
            {
                throw new SocialboxException(StandardError.RPC_METHOD_NOT_FOUND, "Unknown method");
            }

            UpdatePage page = CapnpMapper.<UpdatePush>read(call.params().getAs(PUSH.factory()), UpdatePush.class).page();
            RpcState.Deferred done = RpcState.Results.deferred();
            try
            {
                SocialboxClient.this.pages.execute(() ->
                {
                    try
                    {
                        SocialboxClient.this.onPage(page);
                    }
                    finally
                    {
                        done.complete(RpcState.Results.of(content -> {}));
                        SocialboxClient.this.pageDone();
                    }
                });
            }
            catch(RejectedExecutionException e)
            {
                done.complete(RpcState.Results.of(content -> {}));
            }

            return done;
        }
    }

    /**
     * Waits for the completion of the provided CompletableFuture within the given timeout period.
     * If the future completes successfully, its result is returned. If an exception occurs during
     * the execution, it is caught and processed appropriately.
     *
     * @param <T> the type of the result returned by the CompletableFuture
     * @param future the CompletableFuture to wait on for completion
     * @param timeoutMillis the maximum time in milliseconds to wait for the CompletableFuture to complete
     * @return the result of the CompletableFuture if it completes successfully within the timeout period
     * @throws TransportException if an exception occurs during execution (e.g., timeout, interruption, or a request error)
     * @throws SocialboxException if the cause of the ExecutionException is an instance of SocialboxException
     */
    private static <T> T await(CompletableFuture<T> future, long timeoutMillis)
    {
        try
        {
            return future.get(timeoutMillis, TimeUnit.MILLISECONDS);
        }
        catch(ExecutionException e)
        {
            if(e.getCause() instanceof SocialboxException error)
            {
                throw error;
            }

            throw new TransportException("Request failed", e.getCause());
        }
        catch(TimeoutException e)
        {
            throw new TransportException("Timed out waiting for the server", e);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new TransportException("Interrupted while waiting for the server", e);
        }
    }

    /**
     * A sealed refusal of a request's sequence number.
     *
     * @param stale True if the request never ran (below the window), false if the number was received before.
     * @param highest The server's highest received sequence number.
     */
    private record ReplayRefusal(boolean stale, long highest)
    {
    }

    /**
     * Returns the sealed replay refusal an error is, or null for any other error. A refusal is REPLAY_DETECTED with
     * the reason ({@code stale} or {@code seen}) and the server's {@code highest} sequence number.
     */
    private static ReplayRefusal replayRefusal(RpcException error)
    {
        if(error.getError() != StandardError.REPLAY_DETECTED || !(error.getData() instanceof Map<?, ?> data) ||
                !(data.get("highest") instanceof Number highest) || !(data.get("reason") instanceof String reason) ||
                !(reason.equals("stale") || reason.equals("seen")))
        {
            return null;
        }

        return new ReplayRefusal(reason.equals("stale"), highest.longValue());
    }

    /**
     * Calls a standard method and returns its result as a type.
     *
     * @param method The method.
     * @param parameters The parameters, may be null.
     * @param type The result type.
     * @param <T> The result type.
     * @return The result, null if the server returned none.
     * @throws SocialboxException If the server answered with an error.
     */
    public <T> T call(StandardMethod method, Map<String, Object> parameters, Class<T> type)
    {
        return this.call(method, parameters, 0, type);
    }

    /**
     * Calls a standard method, waiting up to a given time, and returns its result as a type.
     *
     * @param method The method.
     * @param parameters The parameters, may be null.
     * @param timeoutMillis How long to wait for the answer at least, 0 for the default.
     * @param type The result type.
     * @param <T> The result type.
     * @return The result, null if the server returned none.
     * @throws SocialboxException If the server answered with an error.
     */
    public <T> T call(StandardMethod method, Map<String, Object> parameters, long timeoutMillis, Class<T> type)
    {
        return as(this.call(method, parameters, timeoutMillis), type);
    }

    /**
     * Calls a standard method and returns its result as a generic type.
     *
     * @param method The method.
     * @param parameters The parameters, may be null.
     * @param type The result type.
     * @param <T> The result type.
     * @return The result, null if the server returned none.
     * @throws SocialboxException If the server answered with an error.
     */
    public <T> T call(StandardMethod method, Map<String, Object> parameters, TypeReference<T> type)
    {
        Object result = this.call(method, parameters, 0);
        Class<?> raw = com.fasterxml.jackson.databind.type.TypeFactory.defaultInstance().constructType(type.getType()).getRawClass();
        @SuppressWarnings("unchecked")
        T typed = result == null ? null : raw.isInstance(result) ? (T) result : Codec.convert(result, type);
        return typed;
    }

    /**
     * Returns a result as the type a caller asked for. Results arrive typed as the method declares; a caller asking
     * for an array of a declared list, or another view of it, gets it converted.
     *
     * @param result The result.
     * @param type The type.
     * @param <T> The type.
     * @return The result.
     */
    static <T> T as(Object result, Class<T> type)
    {
        if(result == null || type == null || type == Void.class)
        {
            return null;
        }

        if(type.isInstance(result))
        {
            return type.cast(result);
        }

        if(type.isArray() && result instanceof List<?> list && !type.getComponentType().isPrimitive())
        {
            Object array = java.lang.reflect.Array.newInstance(type.getComponentType(), list.size());
            for(int i = 0; i < list.size(); i++)
            {
                java.lang.reflect.Array.set(array, i, list.get(i));
            }

            return type.cast(array);
        }

        // shortcut: converts through Jackson for any other view of a typed result; type the call site if it is hot
        return Codec.convert(result, type);
    }

    /**
     * Checks that the server answers.
     *
     * @return True if the server answered.
     */
    public boolean ping()
    {
        return Boolean.TRUE.equals(this.call(StandardMethod.PING, null, Boolean.class));
    }

    /**
     * Fetches the server's signed information through the session. The information verified while connecting is
     * {@link #getServer()}.
     *
     * @return The server information.
     */
    public ServerInfo getServerInfo()
    {
        return this.call(StandardMethod.SERVER_GET_INFO, null, ServerInfo.class);
    }

    /**
     * Lists the methods the session may call on the current transport, grouped by function set name.
     *
     * @return The method names by function set.
     */
    public Map<String, List<String>> getAllowedMethods()
    {
        return this.call(StandardMethod.SESSIONS_LIST_METHODS, null, new TypeReference<>() {});
    }

    /**
     * Lists the methods the session may call on the current transport, whatever their function set.
     *
     * @return The method names.
     */
    public List<String> getAllowedMethodNames()
    {
        return this.getAllowedMethods().values().stream().flatMap(List::stream).toList();
    }

    /**
     * Returns the session's own peer with every information field.
     *
     * @return The peer.
     */
    public Peer getSelf()
    {
        return this.call(StandardMethod.ACCOUNTS_GET_SELF, null, Peer.class);
    }

    /**
     * Returns quota usage on this server. On the account's own server it covers its sync store, files (with its uploads
     * per container), mailbox, direct chat relay and the public spaces it owns there; elsewhere it covers the public
     * spaces it owns on that server.
     *
     * @return The usage entries.
     */
    public List<UsageEntry> getUsage()
    {
        return this.call(StandardMethod.ACCOUNTS_GET_USAGE, null, new TypeReference<>() {});
    }

    /**
     * Asks the account's own server to free what it no longer holds for any active device of the account. This covers
     * mail and direct chat events every active device stored, sync tombstones every active device listed past, and
     * orphaned files. Nothing another device still needs goes. Servers limit how often an account asks.
     *
     * @param scopes What to clean up; none for everything.
     * @return What each scope freed, and the usage afterwards.
     */
    public CleanupResult requestCleanup(CleanupScope... scopes)
    {
        return this.call(StandardMethod.ACCOUNTS_REQUEST_CLEANUP, scopes.length == 0 ? null : Map.of("scopes", List.of(scopes)), CleanupResult.class);
    }

    /**
     * Returns the session state, flags and pending challenges, and remembers it.
     *
     * @return The session state.
     */
    public SessionInfo getSessionState()
    {
        SessionInfo state = this.call(StandardMethod.SESSIONS_GET_STATE, null, SessionInfo.class);
        this.sessionInformation = state;
        return state;
    }

    /**
     * Closes the session on the server; the client cannot be used afterwards.
     */
    public void closeSession()
    {
        try
        {
            this.call(StandardMethod.SESSIONS_CLOSE, null, Boolean.class);
        }
        finally
        {
            this.close();
        }
    }

    /**
     * Resolves a local or remote peer and the information fields visible to this session.
     *
     * @param peer The peer.
     * @return The peer.
     */
    public Peer resolvePeer(PeerAddress peer)
    {
        return this.resolvePeer(peer, this.reachFor(peer).pass());
    }

    /**
     * Resolves a peer, showing a reach pass of it
     *
     * @param peer The peer.
     * @param pass The pass, null for none.
     * @return The peer.
     */
    public Peer resolvePeer(PeerAddress peer, ReachPass pass)
    {
        return this.originOf(peer.domain()).call(StandardMethod.PEERS_RESOLVE, AbstractMethods.parameters("peer", peer, "pass", pass), Peer.class);
    }

    /**
     * What this client can show a domain to see one of its accounts while the account is not discoverable
     *
     * @param pass A reach pass of the account it holds, null for none.
     * @param known A head of the account's log it pinned or cached, null for none.
     */
    public record Reach(ReachPass pass, AccountLogHead known)
    {
    }

    /**
     * Returns what this client holds to see an account: a pass from a contact grant or a contact link, and the head of
     * the account's log it pinned or cached. Sessions without an account of their own hold nothing.
     *
     * @param peer The account.
     * @return What it holds.
     */
    public Reach reachFor(PeerAddress peer)
    {
        if(this.address == null || this.address.isHost() || peer.equals(this.address))
        {
            return new Reach(null, null);
        }

        try
        {
            return new Reach(this.contacts().shownPass(peer), this.contacts().knownHead(peer));
        }
        catch(RuntimeException e)
        {
            // The sync store may not be ready yet; without it the account is asked for as anyone would
            return new Reach(null, null);
        }
    }

    /**
     * Returns the client that asks a domain about its own accounts: this one for this server's accounts (and for
     * sessions that cannot sign in elsewhere), otherwise this session signed in at that domain. Facts about an account
     * come from its own server, never relayed by this one, so no home server can vouch for another domain
     *
     * @param domain The domain.
     * @return The client.
     */
    public SocialboxClient originOf(String domain)
    {
        // Bots may not sign in elsewhere, and asking their custodian server about other domains trusts no one new
        return domain.equals(this.domain) || this.getSessionIdentity() == null || (this.address != null && this.address.isBot()) ? this : this.forDomain(domain);
    }

    /**
     * Resolves many peers in one call (at most 100 per call; longer lists are split). Each answer comes in the order
     * asked, null for a peer that does not exist or cannot be resolved right now. Faster than one call per peer, and
     * lighter on every server involved.
     *
     * @param peers The peers.
     * @return The peers, in order, null where none.
     */
    public List<Peer> resolvePeers(List<PeerAddress> peers)
    {
        List<Peer> resolved = new ArrayList<>(peers.size());
        for(int from = 0; from < peers.size(); from += 100)
        {
            List<PeerAddress> part = List.copyOf(new LinkedHashSet<>(peers.subList(from, Math.min(peers.size(), from + 100))));
            Map<PeerAddress, Peer> byAddress = new HashMap<>();
            Map<String, List<PeerAddress>> byDomain = new LinkedHashMap<>();
            part.forEach(peer -> byDomain.computeIfAbsent(peer.domain(), domain -> new ArrayList<>()).add(peer));
            byDomain.forEach((domain, asked) ->
            {
                // By position, an empty pass for none, since a list holds no nulls
                List<ReachPass> passes = asked.stream().map(peer -> Objects.requireNonNullElse(this.reachFor(peer).pass(), EMPTY_PASS)).toList();
                Peer[] answers = this.originOf(domain).call(StandardMethod.PEERS_RESOLVE_MANY, AbstractMethods.parameters("peers", asked, "passes",
                        passes.stream().allMatch(pass -> pass == EMPTY_PASS) ? null : passes), Peer[].class);
                for(int i = 0; i < asked.size() && answers != null && i < answers.length; i++)
                {
                    if(answers[i] != null)
                    {
                        byAddress.put(asked.get(i), answers[i]);
                    }
                }
            });

            for(PeerAddress peer : peers.subList(from, Math.min(peers.size(), from + 100)))
            {
                resolved.add(byAddress.get(peer));
            }
        }

        return resolved;
    }

    /**
     * Returns entries of a peer's account log, asked from the peer's own server. The entries are signed by the peer's
     * account key; {@link #resolveAccountState(PeerAddress)} verifies them.
     *
     * @param peer The peer.
     * @param after The seq after which to start, -1 for the whole log.
     * @return The entries, oldest first; at most one page.
     */
    public List<AccountLogEntry> getAccountLog(PeerAddress peer, long after)
    {
        Reach reach = this.reachFor(peer);
        return this.getAccountLog(peer, after, reach.pass(), reach.known(), null);
    }

    /**
     * Returns entries of a peer's account log, showing what proves the caller may see the account
     *
     * @param peer The peer.
     * @param after The seq after which to start, -1 for the whole log.
     * @param pass A reach pass of the peer, may be null.
     * @param known A head of the peer's log the caller holds, may be null.
     * @param sessionKey A session key of the peer the caller saw sign something, may be null.
     * @return The entries, oldest first; at most one page.
     */
    public List<AccountLogEntry> getAccountLog(PeerAddress peer, long after, ReachPass pass, AccountLogHead known, TypedKey sessionKey)
    {
        return this.getAccountLogPage(peer, after, pass, known, sessionKey).entries();
    }

    /**
     * Returns a page of a peer's account log like {@link #getAccountLog(PeerAddress, long, ReachPass, AccountLogHead, TypedKey)}, with the
     * override receipts that name one of its entries.
     *
     * @param peer The peer.
     * @param after The seq after which to start, -1 for the whole log.
     * @param pass A reach pass of the peer, may be null.
     * @param known A head of the peer's log the caller holds, may be null.
     * @param sessionKey A session key of the peer the caller saw sign something, may be null.
     * @return The page.
     */
    public AccountLogPage getAccountLogPage(PeerAddress peer, long after, ReachPass pass, AccountLogHead known, TypedKey sessionKey)
    {
        return this.originOf(peer.domain()).call(StandardMethod.ACCOUNTS_GET_LOG, AbstractMethods.parameters("peer", peer, "after", after,
                "pass", pass, "known", known, "session_key", sessionKey), AccountLogPage.class);
    }

    /**
     * Returns every override receipt of a peer's account log. They are needed only when a log replaced entries that were final here.
     *
     * @param peer The peer.
     * @param pass A reach pass of the peer, may be null.
     * @param known A head of the peer's log the caller holds, may be null.
     * @param sessionKey A session key of the peer the caller saw sign something, may be null.
     * @return The receipts, unverified.
     */
    public List<TransparencyProof> getReceipts(PeerAddress peer, ReachPass pass, AccountLogHead known, TypedKey sessionKey)
    {
        List<TransparencyProof> receipts = new ArrayList<>();
        long after = -1;
        while(true)
        {
            AccountLogPage page = this.getAccountLogPage(peer, after, pass, known, sessionKey);
            // A server that repeats itself does not keep the client busy
            if(page.entries().isEmpty() || page.entries().getLast().seq() <= after || after >= ProtocolConstant.ACCOUNT_LOG_MAX_ENTRIES.getValue())
            {
                return receipts;
            }

            receipts.addAll(page.receipts());
            after = page.entries().getLast().seq();
        }
    }

    /**
     * Returns every override receipt of a peer's account log, showing what this account knows of the peer.
     *
     * @param peer The peer.
     * @return The receipts, unverified.
     */
    public List<TransparencyProof> getReceipts(PeerAddress peer)
    {
        Reach reach = this.reachFor(peer);
        return this.getReceipts(peer, reach.pass(), reach.known(), null);
    }

    /**
     * Fetches a peer's whole account log and verifies it entry by entry.
     *
     * @param peer The peer.
     * @return The replayed state.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID if any entry is not valid.
     */
    public AccountState resolveAccountState(PeerAddress peer)
    {
        return this.resolveAccountState(peer, null);
    }

    /**
     * Fetches a peer's whole account log and verifies it entry by entry, showing a session key of the peer that signed
     * something this client verifies, which lets it see an account it was never shown otherwise
     *
     * @param peer The peer.
     * @param sessionKey The session key, may be null.
     * @return The replayed state.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID if any entry is not valid.
     */
    public AccountState resolveAccountState(PeerAddress peer, TypedKey sessionKey)
    {
        Reach reach = this.reachFor(peer);
        AccountVerifier.LogSource source = (asked, after) -> this.getAccountLog(asked, after, reach.pass(), reach.known(), sessionKey);
        List<AccountLogEntry> entries = new ArrayList<>();
        AccountState state = AccountVerifier.requireHeld(AccountVerifier.replay(AccountState.empty(peer), source, Long.MAX_VALUE, entries::addAll), peer);
        state = this.transparency.check(peer, state, from -> AccountVerifier.requireHeld(AccountVerifier.replay(from, source, Long.MAX_VALUE, entries::addAll), peer));
        LocalHistory history = this.history;
        if(sessionKey != null && history != null)
        {
            // The account signed something this device checks, and its server may be gone when that is checked again
            history.keepAuthor(new AuthorProof(peer, entries));
        }

        return state;
    }

    /**
     * Returns a peer's whole account log, verified entry by entry and against the peer's pinned head, as the author
     * proof portable files carry.
     *
     * @param peer The peer.
     * @return The proof.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID if an entry is not valid.
     */
    public AuthorProof authorProof(PeerAddress peer)
    {
        List<AccountLogEntry> entries = new ArrayList<>();
        AccountState state = AccountVerifier.replay(AccountState.empty(peer), this::getAccountLog, Long.MAX_VALUE, entries::addAll);

        if(!peer.equals(this.address))
        {
            // The same log the contact's pin vouches for
            this.contacts().observe(state);
        }

        return new AuthorProof(peer, entries);
    }

    /**
     * Returns the whole account log an author's server shows now, for an author a portable file names. The file's own log shows the
     * server that this client knows the account.
     *
     * @param held The log the file carries, verified.
     * @param peer The author.
     * @return The current log, verified and committed to by the author's domain.
     */
    public AuthorProof currentProof(AccountState held, PeerAddress peer)
    {
        AccountLogHead known = new AccountLogHead(0, held.getMarks().getFirst().hash());
        AccountVerifier.LogSource source = (asked, after) -> this.getAccountLog(asked, after, this.reachFor(peer).pass(), known, null);
        List<AccountLogEntry> entries = new ArrayList<>();
        AccountState state = AccountVerifier.replay(AccountState.empty(peer), source, Long.MAX_VALUE, entries::addAll);
        this.transparency.check(peer, state, from -> AccountVerifier.requireHeld(AccountVerifier.replay(from, source, Long.MAX_VALUE, entries::addAll), peer));
        return new AuthorProof(peer, entries);
    }

    /**
     * Returns the proofs of several authors for one portable file. An author whose account is gone has none, so the file
     * still holds everything but no longer checks out offline.
     *
     * @param authors The authors.
     * @return The proofs that could be had.
     * @throws TransportException If an author's server does not answer, since the file would lack a proof it can have later.
     */
    public List<AuthorProof> authorProofs(Collection<PeerAddress> authors)
    {
        List<AuthorProof> proofs = new ArrayList<>();
        for(PeerAddress author : authors)
        {
            try
            {
                proofs.add(this.authorProof(author));
            }
            catch(TransportException e)
            {
                AuthorProof kept = this.history == null ? null : this.history.author(author);
                if(kept == null)
                {
                    throw e;
                }

                proofs.add(kept);
            }
            catch(SocialboxException e)
            {
                if(!e.is(StandardError.PEER_NOT_FOUND))
                {
                    throw e;
                }
            }
            catch(VerificationException e)
            {
                if(!e.is(VerificationException.Reason.ACCOUNT_REPLACED))
                {
                    throw e;
                }
            }
        }

        return proofs;
    }

    /**
     * Verifies a detached content signature made by one of a peer's sessions.
     *
     * @param peer The peer.
     * @param sessionKey The signing key of the session that signed.
     * @param signature The signature.
     * @param sha256 The SHA-256 of the signed content.
     * @param time When the content was signed, in milliseconds.
     * @return The verification result.
     */
    public SignatureVerification verifySignature(PeerAddress peer, TypedKey sessionKey, byte[] signature, byte[] sha256, long time)
    {
        return this.call(StandardMethod.SIGNATURES_VERIFY, AbstractMethods.parameters("peer", peer, "session_key", sessionKey, "signature", signature,
                "sha256", sha256, "time", time), SignatureVerification.class);
    }

    /**
     * Returns this session's own standing, which goes with what it signs so others can check that once this account is gone
     * One fetched in the last few minutes is used again.
     *
     * @return The standing, null if the server gives none right now, which only matters once this account is gone.
     */
    public Standing getOwnStanding()
    {
        OwnStanding held = this.ownStanding;
        TypedKey key = this.identityKeyPair == null ? null : this.identityKeyPair.publicKey();
        if(held != null && System.currentTimeMillis() - held.fetched() < OWN_STANDING_TTL && held.standing().sessionKey().equals(key))
        {
            return held.standing();
        }

        try
        {
            Standing standing = key == null ? null : this.getStanding(this.requireAddress(), key);
            if(standing == null || !standing.isGood() || !key.equals(standing.sessionKey()))
            {
                return null;
            }

            this.ownStanding = new OwnStanding(standing, System.currentTimeMillis());
            return standing;
        }
        catch(RuntimeException e)
        {
            return null;
        }
    }

    /**
     * This session's standing and when it was fetched by this device's clock (ms).
     */
    private record OwnStanding(Standing standing, long fetched)
    {
    }

    /**
     * Returns a standing statement for an account of the server, signed by its host key.
     *
     * @param peer The account.
     * @return The standing.
     */
    public Standing getStanding(PeerAddress peer)
    {
        return this.getStanding(peer, null);
    }

    /**
     * Returns a fresh standing statement for an account, asked about one of its sessions. The statement then also says
     * whether the home server still serves that session.
     *
     * @param peer The account.
     * @param sessionKey The session's signing key, may be null.
     * @return The statement, unverified, so check it with {@code AccountVerifier.verifyStanding}.
     */
    public Standing getStanding(PeerAddress peer, TypedKey sessionKey)
    {
        Reach reach = this.reachFor(peer);
        return this.getStanding(peer, sessionKey, reach.pass(), reach.known(), null);
    }

    /**
     * Returns a fresh standing statement for an account, showing what proves the caller may see it
     *
     * @param peer The account.
     * @param sessionKey The session's signing key, may be null.
     * @param pass A reach pass of the account, may be null.
     * @param known A head of the account's log the caller holds, may be null.
     * @param visit The visit of the session key, which a server of another domain has to show, null otherwise.
     * @return The statement, unverified.
     */
    public Standing getStanding(PeerAddress peer, TypedKey sessionKey, ReachPass pass, AccountLogHead known, Visit visit)
    {
        return this.call(StandardMethod.ACCOUNTS_GET_STANDING, AbstractMethods.parameters("peer", peer, "session_key", sessionKey, "pass", pass,
                "known", known, "visit", visit), Standing.class);
    }

    /**
     * Returns the server document methods.
     *
     * @return The methods.
     */
    public DocumentsMethods documents()
    {
        return this.documents;
    }

    /**
     * Returns the invitation methods.
     *
     * @return The methods.
     */
    public InvitationsMethods invitations()
    {
        return this.invitations;
    }

    /**
     * Returns the account settings methods.
     *
     * @return The methods.
     */
    public SettingsMethods settings()
    {
        return this.settings;
    }

    /**
     * Returns the sign-in verification methods.
     *
     * @return The methods.
     */
    public VerificationMethods verification()
    {
        return this.verification;
    }

    /**
     * Returns the sync store methods.
     *
     * @return The methods.
     */
    public SyncMethods sync()
    {
        return this.sync;
    }

    /**
     * Returns the update methods.
     *
     * @return The methods.
     */
    public UpdatesMethods updates()
    {
        return this.updates;
    }

    /**
     * Returns the report methods.
     *
     * @return The methods.
     */
    public ReportsMethods reports()
    {
        return this.reports;
    }

    /**
     * Returns the contacts, which are also the client's key pins.
     *
     * @return The contact methods.
     */
    public ContactsMethods contacts()
    {
        return this.contacts;
    }

    /**
     * Returns the transparency checks of account logs.
     *
     * @return The transparency methods.
     */
    public TransparencyMethods transparency()
    {
        return this.transparency;
    }

    /**
     * Returns the files methods ({@code files}).
     *
     * @return The files methods.
     */
    public FilesMethods files()
    {
        return this.files;
    }

    /**
     * Returns the display picture methods
     *
     * @return The picture methods.
     */
    public PicturesMethods pictures()
    {
        return this.pictures;
    }

    /**
     * Returns the inbox methods ({@code inbox}).
     *
     * @return The inbox methods.
     */
    public InboxMethods inbox()
    {
        return this.inbox;
    }

    /**
     * Returns the boards methods ({@code board}).
     *
     * @return The boards methods.
     */
    public BoardsMethods boards()
    {
        return this.boards;
    }

    /**
     * Returns the portable file methods, which save mail, posts and chat messages as self-contained, offline-verifiable
     * files.
     *
     * @return The archive methods.
     */
    public ArchiveMethods archive()
    {
        return this.archive;
    }

    /**
     * Returns the chats methods ({@code chat}).
     *
     * @return The methods.
     */
    public ChatsMethods chats()
    {
        return this.chats;
    }

    /**
     * Returns the notifications methods (core).
     *
     * @return The notifications methods.
     */
    public NotificationsMethods notifications()
    {
        return this.notifications;
    }

    /**
     * Returns the bot methods.
     *
     * @return The methods.
     */
    public BotsMethods bots()
    {
        return this.bots;
    }

    /**
     * Returns the management methods, for administrators of the account's own server.
     *
     * @return The methods.
     */
    public ManagementMethods management()
    {
        return this.management;
    }

    /**
     * Returns the p2p methods, which signal calls and data tunnels between devices
     *
     * @return The methods.
     */
    public P2pMethods p2p()
    {
        return this.p2p;
    }

    /**
     * Returns the hotlink methods, which find hotlinks in text and resolve them (accounts, spaces, items, files) to
     * what their origin verifiably holds.
     *
     * @return The methods.
     */
    public LinksMethods links()
    {
        return this.links;
    }

    /**
     * Returns the methods that move the account to another server and recover it with its recovery key
     *
     * @return The method group.
     */
    public MovingMethods moving()
    {
        return this.moving;
    }

    /**
     * Returns the outbox: sends kept in the local history until their server answered, for showing them as sending and
     * sending them again ({@link Outbox#resend()}) once the network is back.
     *
     * @return The outbox.
     */
    public Outbox outbox()
    {
        return this.outbox;
    }

    /**
     * Returns the id of this client's current session at its server, which a group call's origin routes directed
     * signals to
     *
     * @return The session's id, null when not connected.
     */
    public UUID getSessionUuid()
    {
        Session current = this.session;
        return current == null ? this.resumes : current.getSessionUuid();
    }

    /**
     * Returns the methods only a host session (one server calling another) uses.
     *
     * @return The methods.
     */
    public HostMethods host()
    {
        return this.host;
    }

    /**
     * Adds a listener of the update pages pushed to this connection (TCP and WebSocket), as they arrive. Use
     * {@link #openUpdateStream()} for in-order delivery on every transport.
     *
     * @param listener The listener.
     */
    public void addUpdateListener(UpdateListenerInterface listener)
    {
        this.updateListeners.add(listener);
    }

    /**
     * Removes an update listener.
     *
     * @param listener The listener.
     */
    public void removeUpdateListener(UpdateListenerInterface listener)
    {
        this.updateListeners.remove(listener);
    }

    /**
     * Opens the account's local history in a directory, which archives everything the update stream delivers and keeps
     * it on this device for good.
     *
     * @param directory The directory.
     * @return The history.
     * @throws IOException If the directory cannot be used.
     */
    public LocalHistory openHistory(Path directory) throws IOException
    {
        return new LocalHistory(this, directory);
    }

    /**
     * Returns the local history open for this client, which the method groups read from when the server no longer has
     * something (for example a message the server let go once this device kept it).
     *
     * @return The history, or null if none is open.
     */
    public LocalHistory getHistory()
    {
        return this.history;
    }

    /**
     * Makes a history the one this client reads from; called by {@link LocalHistory} when it opens.
     *
     * @param history The history.
     */
    public void attachHistory(LocalHistory history)
    {
        this.history = history;
    }

    /**
     * Stops reading from a history; called by {@link LocalHistory} when it closes.
     *
     * @param history The history.
     */
    public void detachHistory(LocalHistory history)
    {
        if(this.history == history)
        {
            this.history = null;
        }
    }

    /**
     * Opens an update stream over the account's own streams, starting with what is new. It delivers their changes in
     * order, exactly once, on every transport.
     *
     * @return The started stream.
     */
    public UpdateStream openUpdateStream()
    {
        Map<String, Long> streams = new LinkedHashMap<>();
        UpdateStream.ownStreams(this).forEach(stream -> streams.put(stream, null));
        return this.openUpdateStream(streams);
    }

    /**
     * Opens an update stream over chosen streams.
     *
     * @param streams The streams and the positions to start after; a null position starts with what is new.
     * @return The started stream.
     */
    public UpdateStream openUpdateStream(Map<String, Long> streams)
    {
        UpdateStream stream = new UpdateStream(this, streams);
        stream.start();
        return stream;
    }

    /**
     * Handles a page the server pushed.
     *
     * @param page The page.
     */
    private void onPage(UpdatePage page)
    {
        try
        {
            if(page.stream() == null)
            {
                return;
            }

            if(UpdateStreams.SYNC.equals(page.stream()) && !page.items().isEmpty() && this.sync != null)
            {
                this.sync.invalidate();
            }

            if(UpdateStreams.ACCOUNT.equals(page.stream()) && !page.items().isEmpty())
            {
                this.invalidateOwnState();
            }

            for(UpdateListenerInterface listener : this.updateListeners)
            {
                try
                {
                    listener.onUpdate(page);
                }
                catch(RuntimeException ignored)
                {
                    // A failing listener must not keep the others from the event
                }
            }
        }
        catch(RuntimeException ignored)
        {
            // A malformed or forged page is dropped; update streams catch up through updatesPoll
        }
    }

    /**
     * Sends the log of an account moving to this server, in pages from its genesis
     *
     * @throws SocialboxException With UNSUPPORTED_CHALLENGE if the client was not built to take the account in.
     */
    private void sendImportLog()
    {
        List<AccountLogEntry> log = this.importLog;
        if(log == null || log.isEmpty())
        {
            throw new SocialboxException(StandardError.UNSUPPORTED_CHALLENGE, "Moving the account here needs its log; see Builder.importing");
        }

        int page = CoreMethods.AccountsAppendLog.MAX_ENTRIES;
        for(int from = 0; from < log.size(); from += page)
        {
            List<AccountLogEntry> entries = log.subList(from, Math.min(log.size(), from + page));
            List<TransparencyProof> receipts = this.importReceipts.stream().filter(receipt -> receipt.seq() >= entries.getFirst().seq() && receipt.seq() <= entries.getLast().seq()).toList();
            this.pinOwn(this.call(StandardMethod.ACCOUNTS_IMPORT_LOG, AbstractMethods.parameters("entries", entries, "receipts", receipts.isEmpty() ? null : receipts),
                    AccountLogHead.class));
        }

        this.importLog = null;
    }

    /**
     * Adds this session to the account log right away when that is the only challenge left, so a client holding the
     * identity file is usable without a challenge handler once no second factor is pending. Does nothing otherwise.
     */
    public void logSessionIfOnlyChallenge()
    {
        if(this.identity == null)
        {
            return;
        }

        SessionInfo state = this.getSessionState();
        if(state.challenges() != null && !state.challenges().isEmpty() && state.challenges().stream().allMatch(challenge -> challenge.flag() == SessionFlag.LOG_SESSION))
        {
            this.logSession();
            this.getSessionState();
        }
    }

    /**
     * Adds this session to the account log with the account key. It fetches and verifies the log, signs a
     * {@code session_add} for this session's keys and appends it. Retried a few times if another session moved the head
     * in between.
     *
     * @throws SocialboxException With UNSUPPORTED_CHALLENGE if the client was not built with the identity file.
     */
    private void logSession()
    {
        SessionIdentity session = this.getSessionIdentity();
        if(this.identity == null || session == null)
        {
            throw new SocialboxException(StandardError.UNSUPPORTED_CHALLENGE, "Adding this session to the account log needs the identity file");
        }

        for(int attempt = 1; ; attempt++)
        {
            AccountState state = this.resolveOwnState();
            List<AccountLogEntry> entries = new ArrayList<>();
            if(state.getSeq() == 0)
            {
                if(this.recoveryKey == null)
                {
                    throw noRecoveryKey();
                }

                entries.add(AccountLogEntry.create(state, state.getAddress(), AccountLogEntryType.RECOVERY_KEY_SET, this.recoveryKey, null, null, this.identity.accountKeyPair()));
            }

            AccountState before = state.apply(entries);
            entries.add(this.identity.addSession(before, session));
            List<KeyBox> boxes = List.of();
            SyncCryptography.Secrets firstSecrets = null;
            if(state.getGenerations().isEmpty())
            {
                AccountState added = state.apply(entries);
                firstSecrets = SyncCryptography.Secrets.generate();
                entries.add(SyncCryptography.generationEntry(added, this.address, this.origin, firstSecrets, List.of(session.signingKeyPair().publicKey()), 0,
                        this.identity.accountKeyPair()));
                TypedKey accountKex = this.identity.accountKexKeyPair().publicKey();
                boxes = List.of(SyncCryptography.sealKeyBox(this.origin, session.signingKeyPair().publicKey(), session.kexKeyPair().publicKey(), 1,
                        firstSecrets), SyncCryptography.sealKeyBox(this.origin, accountKex, accountKex, 1, firstSecrets));
            }

            try
            {
                this.pinOwn(this.settings.appendAccountLog(entries, boxes));
                if(firstSecrets != null)
                {
                    this.keyRing.update(List.of(firstSecrets.root()), firstSecrets.vault());
                }

                return;
            }
            catch(SocialboxException e)
            {
                if((e.getError() != StandardError.ACCOUNT_LOG_INVALID && e.getError() != StandardError.CONFLICT) || attempt >= LOG_ATTEMPTS)
                {
                    throw e;
                }

                backOff(attempt);
            }
        }
    }

    /**
     * Returns the exception thrown when a client without a recovery key tries to register an account.
     *
     * @return The exception.
     */
    private static SocialboxException noRecoveryKey()
    {
        return new SocialboxException(StandardError.UNSUPPORTED_CHALLENGE, "Registering an account needs its recovery key; see Builder.recoveryKey");
    }

    /**
     * Fetches the account's own log, verifies it and checks that it extends the newest head this session saw, so a
     * server cannot roll the log back (to hide a revocation or a new generation) without being caught.
     *
     * @return The replayed state.
     * @throws SocialboxException With ACCOUNT_LOG_FORKED if the log does not extend the head this session saw.
     */
    public AccountState resolveOwnState()
    {
        synchronized(this.ownLock)
        {
            AccountState current = this.ownState;
            return current != null && System.currentTimeMillis() - this.ownFetched < OWN_STATE_FRESHNESS ? current : this.readOr(this::fetchOwnState, this::heldState);
        }
    }

    /**
     * Returns the account's state as this device verified it last, in this run or an earlier one, without asking the server.
     *
     * @return The state, null if this device has none.
     */
    private AccountState heldState()
    {
        if(this.ownState != null)
        {
            return this.ownState;
        }

        List<AccountLogEntry> kept = this.getOwnLog();
        if(kept.isEmpty())
        {
            return null;
        }

        AccountState state = AccountState.replay(kept.getFirst().address(), kept);
        AccountPins seen = this.logPins;
        // The file lies open on the device, so it counts only if it is this account's and reaches what the session saw
        if(!state.getOrigin().equals(this.origin) || !state.getAddress().equals(this.address) || (seen != null && !state.extendsHead(seen.head().seq(), seen.head().hash())))
        {
            return null;
        }

        List<TransparencyProof> receipts = this.getOwnReceipts();
        this.ownReceipts.clear();
        this.ownReceipts.addAll(receipts);
        this.ownEntries.clear();
        this.ownEntries.addAll(kept);
        this.logPins = advance(seen, state);
        this.ownState = state;
        return state;
    }

    /**
     * Fetches the account's own log from its server like {@link #resolveOwnState()}, and fails if the server cannot be reached.
     *
     * @return The replayed state.
     */
    public AccountState fetchOwnState()
    {
        synchronized(this.ownLock)
        {
            long now = System.currentTimeMillis();
            AccountState cached = this.ownState;
            if(cached != null && now - this.ownFetched < OWN_STATE_FRESHNESS)
            {
                return cached;
            }

            PeerAddress address = this.requireAddress();
            // Taken over only once all of it checked, so an interrupted fetch leaves what this device verified before
            List<AccountLogEntry> fetched = new ArrayList<>();
            List<TransparencyProof> receipts = new ArrayList<>();
            AccountVerifier.LogSource source = (asked, after) ->
            {
                Reach reach = this.reachFor(asked);
                AccountLogPage page = this.getAccountLogPage(asked, after, reach.pass(), reach.known(), null);
                receipts.addAll(page.receipts());
                return page.entries();
            };
            AccountState state;
            try
            {
                state = AccountVerifier.replay(cached == null ? AccountState.empty(address) : cached, source, Long.MAX_VALUE, fetched::addAll);
            }
            catch(VerificationException e)
            {
                if(cached == null)
                {
                    throw e;
                }

                cached = null;
                fetched.clear();
                receipts.clear();
                state = AccountVerifier.replay(AccountState.empty(address), source, Long.MAX_VALUE, fetched::addAll);
            }

            if(cached == null || state.getSeq() != cached.getSeq() || now - this.ownProved > OWN_PROOF_INTERVAL)
            {
                state = this.transparency.check(address, state, from -> AccountVerifier.replay(from, source, Long.MAX_VALUE, fetched::addAll));
                this.ownProved = now;
            }

            AccountVerifier.requireHeld(state, address);
            AccountPins seen = this.logPins;
            if(seen != null)
            {
                AccountVerifier.requireExtends(state, seen, now, () -> receipts, this.transparency::agrees);
            }

            this.logPins = advance(seen, state);
            if(cached == null)
            {
                this.ownEntries.clear();
                this.ownReceipts.clear();
            }

            this.ownEntries.addAll(fetched);
            this.ownReceipts.addAll(receipts);
            this.ownState = state;
            this.ownFetched = now;
            this.offlineUntil = 0;
            this.keepAccount();
            return state;
        }
    }

    /**
     * Returns the account's log as this device verified it, so the account can move without its server what this client
     * fetched, or else what the local history kept.
     *
     * @return The entries from the genesis on, empty if neither has any.
     */
    public List<AccountLogEntry> getOwnLog()
    {
        synchronized(this.ownLock)
        {
            if(!this.ownEntries.isEmpty())
            {
                return List.copyOf(this.ownEntries);
            }
        }

        LocalHistory history = this.history;
        try
        {
            KeptAccount kept = history == null ? null : LocalHistory.loadAccount(history.getDirectory());
            return kept == null || kept.entries() == null ? List.of() : kept.entries();
        }
        catch(IOException e)
        {
            return List.of();
        }
    }

    /**
     * Returns the override receipts of the account's log as this device holds them, for the server the account moves to.
     *
     * @return The receipts, oldest first.
     */
    public List<TransparencyProof> getOwnReceipts()
    {
        synchronized(this.ownLock)
        {
            if(!this.ownEntries.isEmpty())
            {
                return List.copyOf(this.ownReceipts);
            }
        }

        LocalHistory history = this.history;
        try
        {
            KeptAccount kept = history == null ? null : LocalHistory.loadAccount(history.getDirectory());
            return kept == null ? List.of() : kept.receipts();
        }
        catch(IOException e)
        {
            return List.of();
        }
    }

    /**
     * Returns the account's log head this session saw, which it uses to check that the server does not roll the log back.
     *
     * @return The head, null if this session has not seen any yet.
     */
    private static AccountPins advance(AccountPins seen, AccountState state)
    {
        long now = System.currentTimeMillis();
        return seen == null ? AccountPins.of(state, now) : seen.advance(state, now);
    }

    /**
     * Updates the account's log head this session saw, which it uses to check that the server does not roll the log back.
     *
     * @param head The new head.
     */
    private void pinOwn(AccountLogHead head)
    {
        long now = System.currentTimeMillis();
        AccountPins seen = this.logPins;
        this.logPins = seen == null ? AccountPins.of(head, now) : seen.advance(head, now);
    }

    /**
     * Saves the account's log beside the local history, when one is open, with this device's secrets sealed to the account key. The
     * device seals them itself, so opening its copy never depends on a box a server made up.
     */
    private void keepAccount()
    {
        synchronized(this.ownLock)
        {
            // Only once an archive key is known, since finding one resolves the own state, which would keep the log again endlessly
            LocalHistory history = this.history;
            AccountState state = this.ownState;
            if(history == null || !history.isUnlocked() || state == null || this.ownEntries.isEmpty() || this.keyRing.newestArchiveKey() == null)
            {
                return;
            }

            Generation current = state.getCurrentGeneration();
            boolean held = current != null && this.keyRing.getGeneration() >= current.number() && this.keyRing.hasVault(current.number());
            String kept = history.getDirectory() + "|" + state.getSeq() + "|" + held;
            if(kept.equals(this.keptAccount))
            {
                return;
            }

            try
            {
                KeptAccount older = held ? null : LocalHistory.loadAccount(history.getDirectory());
                KeyBox box = held ? SyncCryptography.sealKeptBox(state, this.keyRing.getSecrets(), this.keyRing.getVaults().get((long) current.number()), Map.copyOf(this.syncHeads)) :
                        older == null ? null : older.box();
                history.saveAccount(new KeptAccount(List.copyOf(this.ownEntries), List.copyOf(this.ownReceipts), box));
                this.keptAccount = kept;
            }
            catch(IOException e)
            {
                // The server still holds the account; the next change tries again
            }
        }
    }

    /**
     * Makes the next {@link #resolveOwnState()} catch up with the server, after the log may have changed (an append,
     * or an account event). It still continues from the verified state.
     */
    public void invalidateOwnState()
    {
        this.ownFetched = 0;
    }

    /**
     * Returns the key ring as it stands, without resolving the account's log first. Only for reads of what is already
     * held locally. It is empty until {@link #requireKeyRing()} first ran.
     *
     * @return The key ring.
     */
    public KeyRing peekKeyRing()
    {
        return this.keyRing;
    }

    /**
     * Returns the root secrets of every generation up to the account's newest, fetching this session's key box (or,
     * with the identity file, the account's) when the newest is missing. Every secret is verified against the account
     * log before use.
     *
     * @return The key ring.
     * @throws SocialboxException If this session was left out of the newest generation.
     * @throws SocialboxException If the account has no generation yet or a box does not verify.
     */
    public synchronized KeyRing requireKeyRing()
    {
        AccountState state = this.resolveOwnState();
        Generation current = state.getCurrentGeneration();
        if(current == null)
        {
            throw new CryptographyException("The account has no root secret yet; its first session starts one when it is added");
        }

        boolean held = this.keyRing.getGeneration() >= current.number();
        if(held && (this.keyRing.hasVault(current.number()) || !this.isConnected()))
        {
            SyncCryptography.verifySecrets(state, this.keyRing.getSecrets());
            this.keepAccount();
            return this.keyRing;
        }

        SyncCryptography.OpenedBox opened = null;
        CryptographyException broken = null;
        if(!this.boxKeys.isEmpty() && current.includes(this.identityKeyPair.publicKey()))
        {
            KeyBox box = this.getKeyBox(false);
            List<KeyExchangeKeyPair> keys = this.boxKeys;
            for(int i = keys.size() - 1; box != null && opened == null && i >= 0; i--)
            {
                try
                {
                    opened = SyncCryptography.openKeyBox(state, box, keys.get(i));
                    // The older ones open only boxes this session is done with
                    this.boxKeys = List.copyOf(keys.subList(i, keys.size()));
                }
                catch(CryptographyException e)
                {
                    // Sealed to an older key of this session, or made up by another one; the account's own box may still open
                    broken = e;
                }
            }
        }

        if(opened == null && this.identity != null)
        {
            KeyBox box = this.getKeyBox(true);
            if(box != null)
            {
                opened = SyncCryptography.openKeyBox(state, box, this.identity.accountKexKeyPair());
            }
        }

        if(opened == null && held)
        {
            SyncCryptography.verifySecrets(state, this.keyRing.getSecrets());
            return this.keyRing;
        }

        if(opened == null && broken != null)
        {
            throw new CryptographyException(String.format("Generation %d (started by %s) does not open: %s", current.number(), current.signer(),
                    broken.getMessage()), broken);
        }

        if(opened == null || opened.roots().size() < current.number())
        {
            throw new VerificationException(VerificationException.Reason.SESSION_EXCLUDED, String.format("This session was left out of generation %d (started by %s); re-include it from " +
                    "another session or with the identity file", current.number(), current.signer()));
        }

        this.keyRing.update(opened.roots(), opened.vault());
        this.sync.expect(opened.heads());
        this.keepAccount();
        return this.keyRing;
    }

    /**
     * Returns the key ring for reading what this device holds. While the server cannot be reached that is the one it has, even if
     * the account's log already names a newer generation. Nothing is ever sealed with it.
     *
     * @return The key ring.
     */
    public KeyRing readingKeyRing()
    {
        try
        {
            return this.requireKeyRing();
        }
        catch(TransportException e)
        {
            if(this.keyRing.getGeneration() == 0)
            {
                throw e;
            }

            return this.keyRing;
        }
    }

    /**
     * Returns the account's encryption key pair of a generation, which is the key others seal mail to. That of an older
     * generation is kept in the sync store for as long as something sealed to it may still have to be opened.
     *
     * @param generation The generation.
     * @return The key pair.
     * @throws CryptographyException If the account deleted it, or this session never held it.
     */
    public KeyExchangeKeyPair encryptionKeyPair(long generation)
    {
        KeyRing ring = this.keyRing;
        byte[] secret = ring.hasVault(generation) ? null : this.sync.get(SyncMethods.KEYS, String.valueOf(generation));
        secret = secret == null ? ring.deliverySecret(generation) : secret;
        if(secret == null)
        {
            throw new CryptographyException(String.format("This session does not hold the delivery key of generation %d", generation));
        }

        return Cryptography.keyExchangeKeyPairFromSeed(secret);
    }

    /**
     * Returns the account's encryption key pairs this session holds, by generation, newest first. Older ones open what was sealed
     * before the account made a new one.
     *
     * @return The key pairs, at most 64.
     */
    public Map<Long, KeyExchangeKeyPair> encryptionKeyPairs()
    {
        Map<Long, KeyExchangeKeyPair> pairs = new LinkedHashMap<>();
        for(long generation = this.requireKeyRing().getGeneration(); generation > 0 && pairs.size() < CoreMethods.SpacesGetKeys.MAX_TAGS; generation--)
        {
            try
            {
                pairs.put(generation, this.encryptionKeyPair(generation));
            }
            catch(CryptographyException ignored)
            {
                // Deleted once nothing sealed to it was left
            }
        }

        return pairs;
    }

    /**
     * Returns the key a file locked by one of the account's archive keys needs. The keys this
     * session already knows (from its root secrets or kept in its session file) are used without asking the server;
     * only a generation it does not know yet is fetched, through {@link #requireKeyRing()}.
     *
     * @param ids The ids of the secret keys locking the file.
     * @return The key, or null if none of the ids is one of the account's archive keys.
     * @throws SocialboxException If the key has to be fetched and the server cannot be reached.
     * @throws VerificationException With SESSION_EXCLUDED if this session was left out of the generation it needs.
     */
    public FileKey archiveKeyFor(List<String> ids)
    {
        FileKey known = this.keyRing.archiveKeyFor(ids);
        if(known != null || this.address == null || ids.stream().noneMatch(id -> id.startsWith("archive:")))
        {
            return known;
        }

        FileKey found = this.requireKeyRing().archiveKeyFor(ids);
        if(found == null && this.isOffline())
        {
            throw new TransportException(StandardError.SERVER_UNAVAILABLE, "The key has to be fetched and the server cannot be reached");
        }

        return found;
    }

    /**
     * Returns the lock new local archives get, which is the account's archive key of the newest generation this session
     * knows, without asking the server once one is known. A generation started elsewhere is picked up as soon as
     * anything fetches the key ring.
     *
     * @return The key.
     * @throws SocialboxException If no key is known yet and the server cannot be reached.
     * @throws VerificationException With SESSION_EXCLUDED if no key is known and this session was left out.
     */
    public FileKey archiveLock()
    {
        FileKey known = this.keyRing.newestArchiveKey();
        if(known != null)
        {
            return known;
        }

        FileKey fetched = this.requireKeyRing().newestArchiveKey();
        if(fetched == null)
        {
            throw new CryptographyException("The account has no archive key yet");
        }

        return fetched;
    }

    /**
     * Gives a client continued from a session file the account's identity file, so it can recover the root secrets
     * from the account's key box when its own session is not in the newest generation (for example a session added
     * after it was started), and sign what needs the account key.
     *
     * @param identity The identity file of this client's account.
     * @throws IllegalArgumentException If the identity file is of another account.
     */
    public void useIdentity(IdentityFile identity)
    {
        if(identity == null || this.address == null || !this.address.equals(identity.address()))
        {
            throw new IllegalArgumentException("The identity file is not of this client's account");
        }

        this.identity = identity;
    }

    /**
     * Returns the newest key box sealed to this session, or to the account kex key.
     *
     * @param account Whether to return the account's box.
     * @return The box, null if there is none.
     */
    public KeyBox getKeyBox(boolean account)
    {
        return this.call(StandardMethod.SYNC_GET_KEY_BOX, AbstractMethods.parameters("account", account), KeyBox.class);
    }

    /**
     * Revokes one of the account's sessions and starts a new generation without it, in one append, so the revoked
     * session can read nothing written or received afterwards. Needs the identity file.
     *
     * @param identity The account's identity.
     * @param sessionKey The signing key of the session to revoke.
     * @return The new head.
     */
    public AccountLogHead revokeSession(IdentityFile identity, TypedKey sessionKey)
    {
        return this.revokeSession(identity, sessionKey, false);
    }

    /**
     * Revokes one of the account's sessions as retired or compromised and starts a new generation without
     * it, in one append. Needs the identity file. Revoking a compromised one vouches for the logs of the boards and chats it
     * signed in, as they are now, so they keep working. {@link BoardsMethods#entriesSignedBy} and
     * {@link ChatsMethods#entriesSignedBy} show what it signed there, for the user to check.
     *
     * @param identity The account's identity.
     * @param sessionKey The signing key of the session to revoke.
     * @param compromised Whether the user believes the session was taken.
     * @return The new head.
     */
    public AccountLogHead revokeSession(IdentityFile identity, TypedKey sessionKey, boolean compromised)
    {
        List<byte[]> spaceHeads = compromised ? this.spaceHeads(sessionKey) : List.of();
        AccountLogHead head = this.startGeneration(identity, state -> List.of(identity.revokeSession(state, sessionKey, this.contacts.verifiedHead(true),
                this.contacts.verifiedHead(false), compromised, spaceHeads)), Set.of(), null);
        this.contacts.reissueGrantsOf(sessionKey);
        return head;
    }

    /**
     * Adds the session of another install to the account log, with a new generation that includes it. Needs the identity file.
     *
     * @param identity The account's identity.
     * @param sessionKey The new session's signing key.
     * @param kexKey The new session's key exchange key.
     * @return The new head.
     */
    public AccountLogHead addSession(IdentityFile identity, TypedKey sessionKey, TypedKey kexKey)
    {
        return this.startGeneration(identity, state -> List.of(identity.addSession(state, sessionKey, kexKey)), Set.of(),
                state -> state.getSession(sessionKey) == null);
    }

    /**
     * Names the log heads of the spaces a session signed in, the account's own first, as many as a revocation holds.
     *
     * @param sessionKey The signing key of the session to revoke.
     * @return The heads, newest first.
     */
    private List<byte[]> spaceHeads(TypedKey sessionKey)
    {
        long deadline = System.currentTimeMillis() + SPACE_HEADS_TIMEOUT;
        return Stream.concat(this.boards().headsSignedBy(sessionKey, deadline).stream(), this.chats().headsSignedBy(sessionKey, deadline).stream())
                .sorted(Comparator.comparing(AbstractSpaceMethods.NamedHead::owned).reversed()).limit(AccountLogEntry.MAX_SPACE_HEADS)
                .map(AbstractSpaceMethods.NamedHead::name).toList();
    }

    /**
     * Replaces the account key. It signs, with the current key, an entry naming a fresh key, and starts a new
     * generation (signed by the new key) whose root secrets are sealed to the new account kex key, in one append. Every
     * copy of the old account key file stops working; the returned file is the account's key from now on and should be
     * exported again to the devices and backups that need one. Sessions and peers follow the change through the account
     * log.
     * <p>
     * A password goes with the account key it was set with, so an account that has one sets it again right after with
     * {@link net.nosial.socialbox.client.methods.SettingsMethods#renewPassword(String, IdentityFile)}.
     *
     * @param current The current account key file.
     * @return The new account key file.
     */
    public IdentityFile rotateAccountKey(IdentityFile current)
    {
        IdentityFile next = current.next();
        this.startGeneration(next, state -> List.of(current.rotateAccountKey(state, next)), Set.of(), null);
        this.identity = next;
        return next;
    }

    /**
     * Returns an account key file ready to export. It holds the key with the home domain's algorithms and host keys and
     * the account log head as this client verified them, so the device that imports it can check its first contact.
     *
     * @param identity The account key file.
     * @return The copy to export.
     */
    public IdentityFile exportIdentity(IdentityFile identity)
    {
        ResolvedServer server = this.getServer();
        return identity.withVerification(server.record().crypto(), server.information().keys(), this.resolveOwnState().getHead());
    }

    /**
     * Starts a new generation that includes every active session except the given ones, so they can read nothing
     * sealed afterwards. Signed by the identity file if this client has it, otherwise by this session.
     *
     * @param exclude The signing keys of the sessions to leave out.
     * @return The new head.
     */
    public AccountLogHead rotateRootSecret(Collection<TypedKey> exclude)
    {
        return this.startGeneration(this.identity, state -> List.of(), Set.copyOf(exclude), null);
    }

    /**
     * Initiates the generation process for an AccountLogHead by resolving the current account state,
     * drafting new log entries, and appending them to the account log.
     *
     * @param identity An optional IdentityFile providing the account key pair for signing the generation draft. If null,
     *                 the default identity key pair is used.
     * @param preceding A function that generates preceding AccountLogEntry objects based on the current AccountState.
     * @param exclude A set of TypedKey instances that should be excluded from this generation.
     * @param due Whether a generation is still wanted once another device changed the log, null if it always is.
     * @return The newly generated AccountLogHead after successfully appending the drafted log entries to the account log.
     * @throws SocialboxException If the account log operation fails due to errors other than ACCOUNT_LOG_INVALID or
     *                            CONFLICT on the first attempt, or if the maximum allowable retry attempts are exceeded.
     */
    private AccountLogHead startGeneration(IdentityFile identity, Function<AccountState, List<AccountLogEntry>> preceding, Set<TypedKey> exclude,
                                           Predicate<AccountState> due)
    {
        List<byte[]> secrets;
        long chainFrom = 0;
        try
        {
            secrets = this.requireKeyRing().getSecrets();
        }
        catch(CryptographyException e)
        {
            secrets = this.keyRing.getSecrets();
            chainFrom = secrets.size();
            if(identity == null || chainFrom == 0)
            {
                throw e;
            }
        }

        boolean readable = chainFrom == 0;
        Map<TypedKey, TypedKey> published;
        try
        {
            published = this.publishedBoxKeys(readable);
        }
        catch(VerificationException e)
        {
            readable = false;
            published = this.publishedBoxKeys(false);
        }

        for(int attempt = 1; ; attempt++)
        {
            AccountState state = this.resolveOwnState();
            if(due != null && !due.test(state))
            {
                return state.getHead();
            }

            SigningKeyPair signer = identity != null ? identity.accountKeyPair() : this.identityKeyPair;
            SyncCryptography.GenerationDraft draft = SyncCryptography.draftGeneration(this.origin, state, preceding.apply(state), exclude,
                    secrets.isEmpty() ? null : secrets.getLast(), chainFrom, signer, published, this.address.isBot(), Map.copyOf(this.syncHeads));
            List<byte[]> all = new ArrayList<>(secrets);
            while(all.size() < state.getGenerations().size())
            {
                all.add(null);
            }

            all.add(draft.secrets().root());
            try
            {
                if(readable)
                {
                    this.sync.stage(draft);
                }

                AccountLogHead head = this.settings.appendAccountLog(draft.entries(), draft.boxes(), draft.link());
                this.pinOwn(head);
                this.keyRing.update(all, draft.secrets().vault());
                this.sync.reseal();
                if(due == null)
                {
                    this.chats.rekeyDirectChats();
                }

                return head;
            }
            catch(SocialboxException e)
            {
                if((e.getError() != StandardError.ACCOUNT_LOG_INVALID && e.getError() != StandardError.CONFLICT) || attempt >= LOG_ATTEMPTS)
                {
                    throw e;
                }

                backOff(attempt);
            }
        }
    }

    /**
     * Returns the newest box key every session of the account published, by signing key. A new generation is sealed to them, so
     * a copied session file opens nothing sealed after its session replaced its key.
     *
     * @param fresh Whether to read the heartbeats again, which needs readable keys.
     * @return The keys. A session without one is sealed to by the key its log entry names.
     */
    public Map<TypedKey, TypedKey> publishedBoxKeys(boolean fresh)
    {
        Map<TypedKey, TypedKey> keys = new HashMap<>(this.publishedBoxKeys);
        if(fresh)
        {
            // A session may have replaced its key a moment ago
            this.sync.invalidate();
            this.heartbeats(this.resolveOwnState(), true).forEach((session, heartbeat) ->
            {
                if(heartbeat.kexKey() != null)
                {
                    keys.put(session, heartbeat.kexKey());
                }
            });
            this.publishedBoxKeys = Map.copyOf(keys);
        }

        // This session is sealed to by a key it still holds, whatever its heartbeat says
        List<KeyExchangeKeyPair> own = this.boxKeys;
        if(!own.isEmpty() && own.stream().noneMatch(key -> key.publicKey().equals(keys.get(this.identityKeyPair.publicKey()))))
        {
            keys.put(this.identityKeyPair.publicKey(), own.getLast().publicKey());
        }

        return keys;
    }

    /**
     * Returns the key pairs this session's key boxes may be sealed to, oldest first.
     *
     * @return The key pairs, empty for anonymous and host clients.
     */
    public List<KeyExchangeKeyPair> getBoxKeys()
    {
        return this.boxKeys;
    }

    /**
     * Reads the newest genuine heartbeat of each session of the account.
     *
     * @param state The account's state.
     * @param moved Whether those written at an address the account moved away from count too.
     * @return The heartbeats by signing key.
     */
    private Map<TypedKey, Heartbeat> heartbeats(AccountState state, boolean moved)
    {
        return this.heartbeats(this.sync.getAll(SyncMethods.SESSIONS).values(), state, moved);
    }

    /**
     * Reads the newest genuine heartbeat of each session of the account.
     *
     * @param values The heartbeats as stored.
     * @param state The account's state.
     * @param moved Whether those written at an address the account moved away from count too.
     * @return The heartbeats by signing key.
     */
    private Map<TypedKey, Heartbeat> heartbeats(Collection<byte[]> values, AccountState state, boolean moved)
    {
        Map<TypedKey, Heartbeat> heartbeats = new HashMap<>();
        for(byte[] value : values)
        {
            Heartbeat heartbeat;
            try
            {
                heartbeat = Codec.decode(Encoding.MSGPACK, value, Heartbeat.class);
            }
            catch(RuntimeException e)
            {
                continue;
            }

            // Only a session itself can sign its heartbeat, and a revoked one has no say; anything else in the collection is ignored
            if(heartbeat != null && (moved || this.address.equals(heartbeat.address())) && state.getSession(heartbeat.signingKey()) != null &&
                    state.getSession(heartbeat.signingKey()).isActive() && heartbeat.verifySignature())
            {
                heartbeats.merge(heartbeat.signingKey(), heartbeat, (a, b) -> a.lastActive() >= b.lastActive() ? a : b);
            }
        }

        return heartbeats;
    }

    /**
     * Returns whether one of the account's devices in use says it holds a copy of every file the account owns. Without one, those
     * files are lost with the server, which an application tells the user.
     *
     * @return True if there is one.
     */
    public boolean hasKeeper()
    {
        long since = System.currentTimeMillis() - this.getSessionLifetime();
        return this.heartbeats(this.resolveOwnState(), false).values().stream().anyMatch(heartbeat -> heartbeat.keeper() && heartbeat.lastActive() > since);
    }

    /**
     * Checks the store a session pulled for the first time against what the account's other sessions say they saw of it.
     *
     * @param values The heartbeats as stored.
     * @throws VerificationException With LOG_FORKED if another session saw a collection further than this one is shown.
     */
    public void checkFirstPull(Collection<byte[]> values)
    {
        this.checkSeenHeads(this.heartbeats(values, this.resolveOwnState(), false).values());
    }

    /**
     * Compares the heads other sessions saw with those this one verified. One that saw a collection further means the server
     * keeps the two on different branches, or rolled the store back.
     *
     * @param heartbeats The heartbeats of the other sessions.
     * @throws VerificationException With LOG_FORKED if another session saw a collection further than
     */
    private void checkSeenHeads(Collection<Heartbeat> heartbeats)
    {
        Map<String, Heartbeat.CollectionHead> mine = new HashMap<>();
        this.sync.verifiedHeads().forEach(head -> mine.put(head.collection(), head));
        for(Heartbeat heartbeat : heartbeats)
        {
            for(Heartbeat.CollectionHead theirs : heartbeat.sync())
            {
                Heartbeat.CollectionHead seen = mine.get(theirs.collection());
                long head = seen == null ? 0 : seen.head();
                if(theirs.head() > head || (seen != null && theirs.head() == head && !Arrays.equals(theirs.digest(), seen.digest())))
                {
                    throw new VerificationException(VerificationException.Reason.LOG_FORKED, String.format("Session %s saw the sync collection %s further than this session is shown", heartbeat.signingKey(), theirs.collection()));
                }
            }
        }
    }

    /**
     * Waits a short random time before retrying an append the log moved under, so racing devices spread out.
     *
     * @param attempt The attempt that failed.
     */
    private static void backOff(int attempt)
    {
        try
        {
            Thread.sleep(ThreadLocalRandom.current().nextLong(10, 101) * attempt);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new SocialboxException(StandardError.CONFLICT, "Interrupted while retrying the account log");
        }
    }

    /**
     * Compares two lists of {@code Heartbeat.CollectionHead} objects to determine if they are equivalent.
     * Two lists are considered equivalent if they have the same size, and each corresponding
     * element in the lists has the same collection, head, and digest values.
     *
     * @param a the first list of {@code Heartbeat.CollectionHead} objects to be compared
     * @param b the second list of {@code Heartbeat.CollectionHead} objects to be compared
     * @return {@code true} if the two lists are equivalent, {@code false} otherwise
     */
    private static boolean sameHeads(List<Heartbeat.CollectionHead> a, List<Heartbeat.CollectionHead> b)
    {
        if(a.size() != b.size())
        {
            return false;
        }

        for(int i = 0; i < a.size(); i++)
        {
            if(!a.get(i).collection().equals(b.get(i).collection()) || a.get(i).head() != b.get(i).head() || !Arrays.equals(a.get(i).digest(), b.get(i).digest()))
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Keeps the account's sessions honest with each other, whatever the server does. Call it when the client starts and
     * then periodically (for example daily). Each call does the following.
     *
     * @return The signing keys of the sessions that were left out of the new generation; empty if none was started.
     * @throws SocialboxException If this session itself was left out of the newest generation.
     * @throws SocialboxException If another session saw a log this session is not shown.
     */
    public List<TypedKey> maintainSessions()
    {
        KeyRing ring = this.requireKeyRing();
        // Never from this device's own copy, whose old heartbeats would make sessions look unused that are not
        AccountState state = this.fetchOwnState();
        this.sync.pull();
        long now = System.currentTimeMillis();
        Map<TypedKey, Heartbeat> heartbeats = this.heartbeats(state, false);
        Heartbeat own = heartbeats.get(this.identityKeyPair.publicKey());
        if(own != null && own.kexKey() != null && this.boxKeys.stream().noneMatch(key -> key.publicKey().equals(own.kexKey())))
        {
            throw new VerificationException(VerificationException.Reason.SESSION_COPIED, "This session published a key this device never made, so a copy of its " +
                    "session file is in use elsewhere");
        }

        for(Heartbeat heartbeat : heartbeats.values())
        {
            if(heartbeat.logSeq() > state.getSeq() || (heartbeat.logSeq() >= 0 && !state.extendsHead(heartbeat.logSeq(), heartbeat.logHash())))
            {
                throw new VerificationException(VerificationException.Reason.LOG_FORKED, String.format("Session %s saw an account log this session is not shown", heartbeat.signingKey()));
            }
        }

        this.checkSeenHeads(heartbeats.values());
        List<Heartbeat.CollectionHead> heads = this.sync.verifiedHeads();
        if(own == null || now - own.lastActive() > 86_400_000L || own.logSeq() < state.getSeq() || own.keeper() != this.files.isKeeper() || (now - own.lastActive() > 3_600_000L && !sameHeads(own.sync(), heads)))
        {
            this.writeHeartbeat(state, heads, own == null ? null : own.kexKey());
        }

        long lifetime = this.getSessionLifetime();
        Generation current = state.getCurrentGeneration();
        Set<TypedKey> stale = new HashSet<>();
        for(TypedKey member : current.members())
        {
            if(member.equals(this.identityKeyPair.publicKey()) || state.getSession(member) == null || !state.getSession(member).isActive())
            {
                continue;
            }

            Heartbeat heartbeat = heartbeats.get(member);
            long lastActive = heartbeat != null ? heartbeat.lastActive() : state.getSession(member).added();
            if(now - lastActive > lifetime)
            {
                stale.add(member);
            }
        }

        // A generation that leaves out a session still active by its own signed heartbeat was started by a session that
        // should not have (a stolen one). An included session undoes it with a new generation that includes it again.
        boolean wronged = false;
        for(AccountSession session : state.getSessions())
        {
            Heartbeat heartbeat = heartbeats.get(session.signingKey());
            if(session.isActive() && !current.members().contains(session.signingKey()) && heartbeat != null && now - heartbeat.lastActive() <= lifetime)
            {
                wronged = true;
            }
        }

        this.sync.reseal();
        this.inbox.expireDeliveryKeys();
        this.chats.expireDirectKeys();
        this.boards.rekeyOldSpaces();
        this.chats.rekeyOldSpaces();
        if(ring.getGeneration() < current.number())
        {
            return List.of();
        }

        if(stale.isEmpty() && !wronged)
        {
            Predicate<AccountState> old = latest -> now - latest.getCurrentGeneration().time() > GENERATION_LIFETIME;
            // A bot's server makes its generations
            if(!this.address.isBot() && old.test(state))
            {
                this.startGeneration(this.identity, latest -> List.of(), Set.of(), old);
            }

            return List.of();
        }

        this.rotateRootSecret(stale);
        return List.copyOf(stale);
    }

    /**
     * Writes this session's heartbeat, with a new box key once an exported session file holds one, so a crash never leaves the
     * session without the key its next box is sealed to.
     *
     * @param state The account's state.
     * @param heads The verified heads of the sync collections.
     * @param published The key this session's last heartbeat published, or null if none.
     */
    private void writeHeartbeat(AccountState state, List<Heartbeat.CollectionHead> heads, TypedKey published)
    {
        KeyExchangeKeyPair pending;
        synchronized(this)
        {
            pending = this.pendingExported ? this.pendingBoxKey : null;
            if(pending != null)
            {
                List<KeyExchangeKeyPair> keys = new ArrayList<>(this.boxKeys);
                keys.add(pending);
                while(keys.size() > MAX_BOX_KEYS)
                {
                    // The oldest one opens the current box and the newest ones the next
                    keys.remove(1);
                }

                this.boxKeys = List.copyOf(keys);
                this.pendingBoxKey = null;
                this.pendingExported = false;
            }
        }

        this.sync.put(SyncMethods.SESSIONS, this.identityKeyPair.publicKey().toString(), Codec.encode(Encoding.MSGPACK, Heartbeat.create(this.address,
                this.identityKeyPair, this.clientName, state.getHead(), heads, pending == null ? published : pending.publicKey(), this.files.isKeeper())));
    }

    /**
     * Returns the account's session lifetime, which is how long a session may go without a heartbeat before the others
     * leave it out of the next generation. The account's own setting within the protocol's bounds, otherwise the
     * protocol's default; never a server's value, so a misbehaving server cannot lengthen it.
     *
     * @return The lifetime in milliseconds.
     */
    public long getSessionLifetime()
    {
        byte[] value = this.sync.get(SyncMethods.SETTINGS, "session_lifetime");
        if(value == null)
        {
            return ServerProperty.SESSION_LIFETIME.getDefault();
        }

        try
        {
            return clampLifetime(Long.parseLong(new String(value, StandardCharsets.UTF_8).trim()));
        }
        catch(NumberFormatException e)
        {
            return ServerProperty.SESSION_LIFETIME.getDefault();
        }
    }

    /**
     * Sets the account's session lifetime for all of its devices, held to the protocol's bounds.
     *
     * @param lifetime The lifetime in milliseconds.
     */
    public void setSessionLifetime(long lifetime)
    {
        this.sync.put(SyncMethods.SETTINGS, "session_lifetime", Long.toString(clampLifetime(lifetime)).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Holds a lifetime the user chose to the protocol's bounds. It may be shorter than what a server may choose for everyone.
     *
     * @param lifetime The lifetime in milliseconds.
     * @return The lifetime within the bounds.
     */
    private static long clampLifetime(long lifetime)
    {
        return Math.clamp(lifetime, MIN_SESSION_LIFETIME, ServerProperty.SESSION_LIFETIME.getMaximum());
    }

    /**
     * Returns how long calls wait for their answer unless a call says otherwise.
     *
     * @return The timeout, in milliseconds.
     */
    public long getTimeout()
    {
        return this.timeout;
    }

    /**
     * Returns how many inbox entries this client keeps in memory, counting the newest ones; older mail stays reachable
     * through the device's history and the server.
     *
     * @return The window.
     */
    public int getInboxWindow()
    {
        return this.inboxWindow;
    }

    /**
     * Returns the tunnel this client reaches its server through (proxy), null when it connects directly.
     *
     * @return The tunnel.
     */
    public ProxyTunnel getTunnel()
    {
        return this.tunnel;
    }

    /**
     * Chooses whether this client (of the account's home server) reaches other servers through its proxy (proxy
     * function set), so they see the home server's network address instead of this device's. Applies to connections
     * opened afterwards; ignored when the home server does not run the proxy.
     *
     * @param proxyRemote True to tunnel.
     */
    public void setProxyRemote(boolean proxyRemote)
    {
        this.proxyRemote = proxyRemote;
    }

    /**
     * Returns whether a connection to another domain goes through this client's proxy.
     *
     * @param otherDomain The other domain.
     * @return True if it does.
     */
    public boolean proxies(String otherDomain)
    {
        return this.proxyRemote && !otherDomain.equals(this.domain) && this.server != null && this.server.information().supports(FunctionSet.PROXY);
    }

    /**
     * Returns a client of another server signed in as this session. This is a remote peer session the other server
     * accepts once this account's home server vouches for the account and its log lists the session. It is opened on
     * first use and kept until this client closes.
     *
     * @param otherDomain The other server's domain; this client's own domain returns this client.
     * @return The client.
     * @throws SocialboxException If this client is not a user session or the other server refuses it.
     */
    public SocialboxClient forDomain(String otherDomain)
    {
        if(otherDomain.equals(this.domain))
        {
            return this;
        }

        SessionIdentity identity = this.getSessionIdentity();
        if(identity == null)
        {
            throw new SocialboxException(StandardError.UNAUTHORIZED, "Only user sessions can sign in to other servers");
        }

        synchronized(this.remoteLocks.computeIfAbsent(otherDomain, key -> new Object()))
        {
            SocialboxClient existing = this.remoteClients.get(otherDomain);
            if(existing != null && existing.isConnected())
            {
                return existing;
            }

            // A dropped connection keeps its session, and reopening the transport is far cheaper than a handshake
            if(existing != null && existing.resumeConnection())
            {
                return existing;
            }

            if(existing != null)
            {
                existing.close();
            }

            // The other server may not offer this client's transport, so the others are tried after it
            SocialboxClient client = SocialboxClient.builder().session(identity).server(otherDomain).resolver(this.resolver)
                    .client(this.clientName, this.clientVersion).transports(preferenceStartingWith(this.transportType))
                    .via(this.proxies(otherDomain) ? this : null).connect();
            this.remoteClients.put(otherDomain, client);
            return client;
        }
    }

    /**
     * Returns the clients of other servers this session is signed in to right now.
     *
     * @return The clients.
     */
    public List<SocialboxClient> connectedRemotes()
    {
        return this.remoteClients.values().stream().filter(client -> client.isConnected() && client.getSessionIdentity() != null).toList();
    }

    /**
     * Returns an anonymous client of another server, through the proxy when the home server runs it. Public things
     * that content names, such as hotlink cards, are resolved with it, so a sender cannot use them to learn who read
     * its content and when. This client's own domain returns this client, since the home server
     * knows its user anyway.
     *
     * @param otherDomain The other server's domain.
     * @return The client.
     */
    public SocialboxClient anonymousOf(String otherDomain)
    {
        if(otherDomain.equals(this.domain))
        {
            return this;
        }

        String key = "anonymous:" + otherDomain;
        synchronized(this.remoteLocks.computeIfAbsent(key, ignored -> new Object()))
        {
            SocialboxClient existing = this.remoteClients.get(key);
            if(existing != null && existing.isConnected())
            {
                return existing;
            }

            if(existing != null)
            {
                existing.close();
            }

            SocialboxClient client = SocialboxClient.builder().server(otherDomain).resolver(this.resolver)
                    .via(this.proxies(otherDomain) ? this : null).connect();
            this.remoteClients.put(key, client);
            return client;
        }
    }

    /**
     * Accepts the new host keys of a domain whose server started over, on every device of the account (core section 4.4).
     * Boards and chats the account followed there are gone, see {@link AbstractSpaceMethods#listGoneSubscriptions()}. Before
     * a client is connected, for example when its own domain started over, use {@link ServerResolver#acceptHostKeys}.
     *
     * @param otherDomain The domain.
     * @param keys The fingerprints the user was shown ({@link VerificationException#getPresentedKeys()}).
     * @throws VerificationException With DNS_MISMATCH if the domain publishes other keys by now.
     */
    public void acceptHostKeys(String otherDomain, List<HostKeyFingerprint> keys)
    {
        this.resolver.acceptHostKeys(otherDomain, keys);
        if(otherDomain.equals(this.domain) || this.address == null)
        {
            return;
        }

        AcceptedHostKeys decision = new AcceptedHostKeys(keys, System.currentTimeMillis());
        this.sync().put(SyncMethods.HOST_KEYS, otherDomain, Codec.encode(Encoding.MSGPACK, decision));
        this.startOver(otherDomain, decision);
        for(String key : List.of(otherDomain, "anonymous:" + otherDomain))
        {
            SocialboxClient remote = this.remoteClients.remove(key);
            if(remote != null)
            {
                remote.close();
            }
        }
    }

    /**
     * Takes in what the user accepted on any of the account's devices. Called by the sync store with the
     * {@link SyncMethods#HOST_KEYS} records it holds.
     *
     * @param values The records by domain.
     */
    public void onAcceptedHostKeys(Map<String, byte[]> values)
    {
        values.forEach((otherDomain, value) ->
        {
            AcceptedHostKeys decision = Codec.decode(Encoding.MSGPACK, value, AcceptedHostKeys.class);
            if(!otherDomain.equals(this.domain) && this.startedOver(otherDomain) < decision.accepted())
            {
                this.startOver(otherDomain, decision);
            }
        });
    }

    /**
     * Starts over with a domain whose server started over, on this device. Boards and chats the account followed there are gone,
     * see {@link AbstractSpaceMethods#listGoneSubscriptions()}.
     *
     * @param otherDomain The domain.
     * @param decision The accepted host keys and when the user accepted them.
     */
    private void startOver(String otherDomain, AcceptedHostKeys decision)
    {
        this.startedOver.put(otherDomain, decision.accepted());
        this.resolver.addAccepted(otherDomain, decision.keys());
        this.transparency().startOver(otherDomain);
        this.boards().startOver(otherDomain);
        this.chats().startOver(otherDomain);
    }

    /**
     * Returns when the user accepted that a domain's server started over. What the account followed there before is gone.
     *
     * @param otherDomain The domain.
     * @return The time in milliseconds, 0 if it never did.
     */
    public long startedOver(String otherDomain)
    {
        return this.startedOver.getOrDefault(otherDomain, 0L);
    }

    /**
     * Exports the session so it can be continued later with {@link #restore(SessionFile, ServerResolver)}. The client
     * must not be used after the export unless the file is discarded.
     *
     * @param includeRootSecrets Whether to include the root secrets. Without them the restored client fetches its own
     *                           key box, which works while the session is included in the newest generation.
     * @return The session file.
     * @throws TransportException If the client is not connected.
     */
    public synchronized SessionFile exportSession(boolean includeRootSecrets)
    {
        UUID sessionUuid = this.getSessionUuid();
        if(sessionUuid == null)
        {
            throw new TransportException("The client is not connected");
        }

        List<KeyExchangeKeyPair> keys = new ArrayList<>(this.boxKeys);
        if(!keys.isEmpty() && this.address != null && !this.address.isBot())
        {
            if(this.pendingBoxKey == null)
            {
                this.pendingBoxKey = KeyExchangeKeyPair.generate();
            }

            keys.add(this.pendingBoxKey);
            this.pendingExported = true;
        }

        return new SessionFile(this.address, this.domain, this.transportType, sessionUuid,
                this.identityKeyPair == null ? null : this.identityKeyPair.toPrivateString(),
                keys.isEmpty() ? null : keys.getFirst().toPrivateString(),
                includeRootSecrets ? this.keyRing.getSecrets() : null, Map.copyOf(this.syncHeads), this.logPins, this.clientName,
                this.clientVersion, this.address == null ? null : this.keyRing.getArchiveKeys(), this.origin,
                keys.size() < 2 ? null : keys.subList(1, keys.size()).stream().map(KeyExchangeKeyPair::toPrivateString).toList(),
                includeRootSecrets ? this.keyRing.getVaults() : null);
    }

    /**
     * Returns the address the session acts as.
     *
     * @return The address, null when anonymous.
     */
    public PeerAddress getAddress()
    {
        return this.address;
    }

    /**
     * Returns the address the account was created with, which its key derivations bind; the address when
     * it never moved.
     *
     * @return The origin.
     * @throws SocialboxException With UNAUTHORIZED when anonymous.
     */
    public PeerAddress requireOrigin()
    {
        this.requireAddress();
        return this.origin;
    }

    /**
     * Returns the address the session acts as, or throws for anonymous sessions.
     *
     * @return The address.
     * @throws SocialboxException With UNAUTHORIZED when anonymous.
     */
    public PeerAddress requireAddress()
    {
        if(this.address == null)
        {
            throw new SocialboxException(StandardError.UNAUTHORIZED, "Anonymous sessions have no address");
        }

        return this.address;
    }

    /**
     * Returns the server domain.
     *
     * @return The domain.
     */
    public String getDomain()
    {
        return this.domain;
    }

    /**
     * Returns the resolved and verified server, connecting first if this client was opened without it.
     *
     * @return The server.
     * @throws TransportException If it was never reached and cannot be reached now.
     */
    public ResolvedServer getServer()
    {
        if(this.server == null && this.address != null)
        {
            this.requireConnected();
        }

        return this.server;
    }

    /**
     * Returns whether the server was reached and verified since this client was made, so what it runs is known.
     *
     * @return True if {@link #getServer()} answers without connecting.
     */
    public boolean isServerKnown()
    {
        return this.server != null;
    }

    /**
     * Returns the resolver this client verifies servers with.
     *
     * @return The resolver.
     */
    public ServerResolver getResolver()
    {
        return this.resolver;
    }

    /**
     * Returns the last known session state.
     *
     * @return The session state, null before the handshake of a restored session.
     */
    public SessionInfo getSessionInfo()
    {
        return this.sessionInformation;
    }

    /**
     * Returns the transport type in use.
     *
     * @return The transport type.
     */
    public TransportType getTransportType()
    {
        return this.transportType;
    }

    /**
     * Returns this session's keys, for example to sign in to another server as the same session.
     *
     * @return The session keys, null for anonymous and host clients.
     */
    public SessionIdentity getSessionIdentity()
    {
        List<KeyExchangeKeyPair> keys = this.boxKeys;
        return keys.isEmpty() || this.address == null ? null : new SessionIdentity(this.address, this.identityKeyPair, keys.getFirst());
    }

    /**
     * Returns the identity key pair that proves this session's handshakes.
     *
     * @return The identity key pair, null when anonymous.
     */
    public SigningKeyPair getIdentityKeyPair()
    {
        return this.identityKeyPair;
    }

    /**
     * Returns the account key's approval of a change to a second factor by this session, which the server requires
     * after registration. Only a client holding the identity file can make one; without it the call goes without and
     * the server refuses it, unless the session is still registering.
     *
     * @param method The settings method.
     * @return The approval, or null without an identity file or session.
     */
    public FactorAuthorization authorizeFactorChange(StandardMethod method)
    {
        return this.authorizeFactorChange(method, null);
    }

    /**
     * Returns the account key's approval of a change to a second factor that sets a new value. The approval binds the
     * value, so nobody can replay it with another.
     *
     * @param method The settings method.
     * @param password The public key of the new password, null for none.
     * @return The approval, or null without an identity file or session.
     */
    public FactorAuthorization authorizeFactorChange(StandardMethod method, TypedKey password)
    {
        UUID session = this.provingSession();
        return this.identity == null || session == null ? null : FactorAuthorization.create(this.requireAddress(), method, session,
                password == null ? null : PasswordAuthenticator.value(password), this.identity.accountKeyPair());
    }

    /**
     * Derives the signing key a password stands for at this server. It takes the identity file, so a session alone cannot
     * test guesses of the password.
     *
     * @param password The password.
     * @return The key pair, whose public key the server keeps.
     * @throws SocialboxException With UNAUTHORIZED without the identity file.
     */
    public SigningKeyPair passwordKeyPair(String password)
    {
        byte[] linked = this.linkedPasswordKey;
        return this.identity == null && linked != null ? PasswordAuthenticator.derive(this.origin, linked, this.domain, password) :
                this.passwordKeyPair(this.identity, password);
    }

    private SigningKeyPair passwordKeyPair(IdentityFile identity, String password)
    {
        if(identity == null)
        {
            throw new SocialboxException(StandardError.UNAUTHORIZED, "A password is used together with the identity file");
        }

        return PasswordAuthenticator.derive(identity.origin(), PasswordAuthenticator.passwordKey(identity.origin(), identity.accountKeyPair()), this.domain, password);
    }

    /**
     * Answers for the account's password in a call of this session.
     *
     * @param method The method called.
     * @param password The password.
     * @return The password's signature over the session.
     */
    public byte[] provePassword(String method, String password)
    {
        return this.provePassword(this.passwordKeyPair(password), method);
    }

    /**
     * Answers for a password that was set with an earlier account key.
     *
     * @param identity The identity file it was set with.
     * @param method The method called.
     * @param password The password.
     * @return The password's signature over the session.
     */
    public byte[] provePassword(IdentityFile identity, String method, String password)
    {
        return this.provePassword(this.passwordKeyPair(identity, password), method);
    }

    private byte[] provePassword(SigningKeyPair passwordKeyPair, String method)
    {
        return passwordKeyPair.sign(PasswordAuthenticator.tbs(this.domain, method, this.provingSession(), this.identityKeyPair.publicKey()));
    }

    /**
     * Returns whether the transport is open.
     *
     * @return True if connected.
     */
    public boolean isConnected()
    {
        TransportInterface carrier = this.transport;
        return carrier != null && carrier.isConnected();
    }

    /**
     * Returns whether the server could not be reached when it was last tried, so reads are answered from this device
     * and changes fail.
     *
     * @return True while it is out of reach.
     */
    public boolean isOffline()
    {
        return System.currentTimeMillis() < this.offlineUntil || (!this.isConnected() && (this.session == null || this.server == null || this.reconnectFailures > 0));
    }

    /**
     * Reads something of the account from its server, or from what this device holds while the server cannot be reached. Only
     * silence counts as out of reach. Whatever the server refuses or gets wrong fails, so it cannot make a device settle for
     * an older copy unnoticed.
     *
     * @param fetch Reads it from the server.
     * @param held Returns what this device holds, null for nothing.
     * @param <T> What is read.
     * @return The value.
     * @throws TransportException If the server cannot be reached and this device holds nothing.
     */
    public <T> T readOr(Supplier<T> fetch, Supplier<T> held)
    {
        if(this.isOffline())
        {
            T kept = held.get();
            if(kept != null)
            {
                this.reconnectSoon();
                return kept;
            }
        }

        try
        {
            T fetched = fetch.get();
            this.offlineUntil = 0;
            return fetched;
        }
        catch(TransportException e)
        {
            this.offlineUntil = System.currentTimeMillis() + OFFLINE_RETRY;
            T kept = held.get();
            if(kept == null)
            {
                throw e;
            }

            return kept;
        }
    }

    /**
     * Opens the connection again in the background, unless that failed a moment ago.
     */
    private void reconnectSoon()
    {
        if(this.getSessionUuid() != null && !this.closed && !this.isConnected() && System.currentTimeMillis() >= this.reconnectNotBefore &&
                this.reconnecting.compareAndSet(false, true))
        {
            Thread.ofVirtual().name("socialbox-reconnect").start(() ->
            {
                try
                {
                    this.reconnect();
                }
                finally
                {
                    this.reconnecting.set(false);
                }
            });
        }
    }

    /**
     * Reconnects a dropped connection and confirms that the server still serves the session, so a caller holding a
     * disconnected client can keep it instead of signing in again with a new handshake.
     *
     * @return True if the client is connected and its session is live.
     */
    public boolean resumeConnection()
    {
        if(!this.reconnect())
        {
            return false;
        }

        try
        {
            this.getSessionState();
            return true;
        }
        catch(SocialboxException e)
        {
            return false;
        }
    }

    /**
     * Opens the transport again after the connection was lost, keeping the session. The server still serves it, so
     * nothing is signed in again and sequence numbers continue. Failed attempts back off (1 s doubling to a minute), so
     * a client that keeps calling while the server is away does not hammer it. Calls that were in flight when the
     * connection broke fail and are not sent again, because their outcome is unknown and only their caller can resend
     * them under the same identifiers.
     *
     * @return True if the client is connected afterwards.
     */
    public boolean reconnect()
    {
        if(this.closed || this.getSessionUuid() == null)
        {
            return false;
        }

        synchronized(this.reconnectLock)
        {
            if(this.session != null && this.isConnected())
            {
                return true;
            }

            if(System.currentTimeMillis() < this.reconnectNotBefore)
            {
                return false;
            }

            TransportInterface old = this.transport;
            try
            {
                if(old != null)
                {
                    old.close();
                }

                this.openTransport();
                Session kept = this.session;
                if(kept == null || kept.getAge() >= ProtocolConstant.TRANSPORT_KEY_LIFETIME.getValue())
                {
                    this.resumes = this.getSessionUuid();
                    this.session = null;
                    this.renew();
                }

                this.refusal = null;
                this.reconnectFailures = 0;
                this.reconnectNotBefore = 0;
                this.offlineUntil = 0;
                this.connectionGeneration.incrementAndGet();
                if(this.history != null && !this.outbox.entries().isEmpty())
                {
                    Thread.ofVirtual().start(this.outbox::resend);
                }

                return true;
            }
            catch(RuntimeException e)
            {
                if(this.session == null)
                {
                    this.refusal = e instanceof SocialboxException error && (error.getError() == StandardError.SESSION_EXPIRED ||
                            error.getError().retry() == StandardError.Retry.NEVER) ? error : null;
                    TransportInterface opened = this.transport;
                    this.transport = null;
                    if(opened != null)
                    {
                        opened.close();
                    }
                }

                int failures = ++this.reconnectFailures;
                long wait = Math.min(60_000L, 1_000L << Math.min(6, failures - 1));
                this.reconnectNotBefore = System.currentTimeMillis() + (long) (wait * (0.8 + 0.4 * Math.random()));
                return false;
            }
        }
    }

    /**
     * Returns a number that changes every time the transport was opened again ({@link #reconnect()}) or the session's
     * RPC started over, so followers of pushes know to subscribe again.
     *
     * @return The generation.
     */
    public long getConnectionGeneration()
    {
        return this.connectionGeneration.get();
    }

    /**
     * Pings streaming connections that were silent for a while, so a connection that silently died (a NAT dropped it,
     * the network changed) is noticed within a minute and opened again, instead of waiting for pushes that never come.
     * A call that waits on a silent connection asks for a ping at once.
     */
    private void startKeepalive()
    {
        if(this.keepalive != null || !this.transportType.isStreaming())
        {
            return;
        }

        this.keepalive = Thread.ofVirtual().name("socialbox-keepalive").start(() ->
        {
            while(!this.closed)
            {
                boolean asked;
                try
                {
                    asked = this.pingNow.tryAcquire(Math.max(1_000L, KEEPALIVE_INTERVAL - this.silence()), TimeUnit.MILLISECONDS);
                    this.pingNow.drainPermits();
                }
                catch(InterruptedException e)
                {
                    return;
                }

                this.renewSoon();
                TransportInterface carrier = this.transport;
                if(!asked && carrier instanceof AbstractStreamingTransport && carrier.isConnected() && this.silence() < KEEPALIVE_INTERVAL)
                {
                    continue;
                }

                boolean alive;
                try
                {
                    alive = carrier != null && carrier.isConnected() && carrier.ping();
                }
                catch(RuntimeException e)
                {
                    alive = false;
                }

                if(!alive && !this.closed)
                {
                    if(carrier != null)
                    {
                        carrier.close();
                    }

                    this.reconnect();
                }
            }
        });
    }

    /**
     * Returns how long nothing arrived on an open streaming connection, in milliseconds, 0 without one.
     */
    private long silence()
    {
        return this.transport instanceof AbstractStreamingTransport carrier && carrier.isConnected() ? carrier.getSilence() : 0;
    }

    @Override
    public void close()
    {
        this.closed = true;
        Thread pinger = this.keepalive;
        if(pinger != null)
        {
            pinger.interrupt();
        }

        this.remoteClients.values().forEach(SocialboxClient::close);
        this.remoteClients.clear();
        this.pages.shutdown();
        this.files.closeData();
        this.boards.close();
        this.chats.close();
        TransportInterface carrier = this.transport;
        if(carrier != null)
        {
            carrier.close();
        }
    }

    public static final class Builder
    {
        private ServerResolver resolver;
        private String domain;
        private PeerAddress address;
        private List<TransportType> transports = preferenceStartingWith(TransportType.TCP);
        private IdentityFile identity;
        private SessionIdentity session;
        private SigningKeyPair hostKeyPair;
        private String clientName = DEFAULT_CLIENT_NAME;
        private String clientVersion = DEFAULT_CLIENT_VERSION;
        private ChallengeHandlerInterface challengeHandler;
        private long timeout = DEFAULT_TIMEOUT;
        private int inboxWindow = DEFAULT_INBOX_WINDOW;
        private HostKeyStoreInterface hostKeyStore;
        private SocialboxClient proxy;
        private BotKey botKey;
        private List<AccountLogEntry> importLog;
        private List<TransparencyProof> importReceipts = List.of();
        private TypedKey recoveryKey;
        private List<byte[]> rootSecrets;
        private Map<String, Long> syncHeads;
        private KeyRing keyRing;
        private List<KeyExchangeKeyPair> boxKeys;
        private LinkedAccount linked;

        /**
         * Reaches the server through the account's home server's proxy (proxy function set). The server sees the home
         * server's network address instead of this device's, and the home server relays only sealed, signed traffic it
         * cannot read or alter. The session then travels over HTTP.
         *
         * @param home The account's connected client of its home server, null to connect directly.
         * @return This builder.
         */
        public Builder via(SocialboxClient home)
        {
            this.proxy = home;
            return this;
        }

        /**
         * Acts as the identity's account with a new session (unless {@link #session(SessionIdentity)} is given), which
         * the client adds to the account log with the account key once the session's challenges are done. A new account
         * is registered on the way. Connects to the identity's home domain unless {@link #server(String)} is given.
         *
         * @param identity The identity.
         * @return This builder.
         */
        public Builder identity(IdentityFile identity)
        {
            this.identity = identity;
            this.address = identity.address();
            return this;
        }

        /**
         * Sets the recovery key a new account is registered with. Every account has one from its first moment. The client shows the
         * {@link net.nosial.socialbox.client.objects.RecoveryCode} and has the user type one of its groups back before it connects.
         *
         * @param key The public key of the code.
         * @return This builder.
         */
        public Builder recoveryKey(TypedKey key)
        {
            this.recoveryKey = key;
            return this;
        }

        /**
         * Takes the account in at a server it moves to; the log is sent with {@code accountsImportLog}
         * when the server asks for it ({@link SessionFlag#LOG_IMPORT}), and the session keeps the root secrets and sync
         * pins it already held, since the new server holds no key boxes yet.
         *
         * @param log The account's whole log, ending in the move to the address signed in as.
         * @param receipts The override receipts of the log.
         * @param rootSecrets The root secrets of every generation, oldest first.
         * @param syncHeads The sync heads the session pinned.
         * @return This builder.
         */
        public Builder importing(List<AccountLogEntry> log, List<TransparencyProof> receipts, List<byte[]> rootSecrets, Map<String, Long> syncHeads)
        {
            this.importLog = List.copyOf(log);
            this.importReceipts = List.copyOf(receipts);
            this.rootSecrets = rootSecrets;
            this.syncHeads = syncHeads;
            return this;
        }

        /**
         * Continues a session elsewhere with the keys it held, for an account that moves or is recovered.
         *
         * @param ring The root and vault secrets, which must be of the generations the account's log lists.
         * @param boxKeys The key pairs its key boxes may be sealed to.
         * @return This builder.
         */
        public Builder keeping(KeyRing ring, List<KeyExchangeKeyPair> boxKeys)
        {
            this.keyRing = ring;
            this.boxKeys = boxKeys;
            return this;
        }

        /**
         * Signs in with the keys of an existing session of the account instead of creating a new one.
         *
         * @param session The session keys.
         * @return This builder.
         */
        public Builder session(SessionIdentity session)
        {
            this.session = session;
            this.address = session.address();
            return this;
        }

        /**
         * Signs in as an account this install was linked to by another device ({@link DeviceLink}). Second factors still apply.
         *
         * @param account The account, confirmed by the user.
         * @return This builder.
         */
        public Builder linked(LinkedAccount account)
        {
            this.linked = account;
            return this.session(account.session());
        }

        /**
         * Signs in as a bot with one of its key files, using the key file's session and pinning its server's host keys
         * when none are yet.
         *
         * @param key The key file.
         * @return This builder.
         */
        public Builder bot(BotKey key)
        {
            this.botKey = key;
            return this.session(BotsMethods.identity(key));
        }

        /**
         * Acts as {@code host@ownDomain}, signing with a host key published in the own domain's DNS record; used by
         * servers talking to other servers.
         *
         * @param ownDomain The own domain.
         * @param hostKeyPair The host key pair.
         * @return This builder.
         */
        public Builder host(String ownDomain, SigningKeyPair hostKeyPair)
        {
            this.address = PeerAddress.host(ownDomain);
            this.hostKeyPair = hostKeyPair;
            return this;
        }

        /**
         * Sets the domain of the server to connect to (defaults to the address's domain; required when anonymous).
         *
         * @param domain The server domain.
         * @return This builder.
         */
        public Builder server(String domain)
        {
            this.domain = domain;
            return this;
        }

        /**
         * Sets the one transport to use. By default, the first one the server offers is used, starting with TCP.
         *
         * @param transportType The transport.
         * @return This builder.
         */
        public Builder transport(TransportType transportType)
        {
            this.transports = List.of(transportType);
            return this;
        }

        /**
         * Sets the transports to try in order; the first one the server offers is used.
         *
         * @param transportTypes The transports, most preferred first.
         * @return This builder.
         */
        public Builder transports(List<TransportType> transportTypes)
        {
            if(transportTypes.isEmpty())
            {
                throw new IllegalArgumentException("At least one transport is required");
            }

            this.transports = List.copyOf(transportTypes);
            return this;
        }

        /**
         * Sets the resolver (defaults to {@link ServerResolver#getDefault()}).
         *
         * @param resolver The resolver.
         * @return This builder.
         */
        public Builder resolver(ServerResolver resolver)
        {
            this.resolver = resolver;
            return this;
        }

        /**
         * Sets the client name and version sent in the hello.
         *
         * @param name The client name.
         * @param version The client version.
         * @return This builder.
         */
        public Builder client(String name, String version)
        {
            this.clientName = name;
            this.clientVersion = version;
            return this;
        }

        /**
         * Sets how long calls wait for their answer unless a call says otherwise. It is at least one second.
         *
         * @param timeout The timeout.
         * @return This builder.
         */
        public Builder timeout(Duration timeout)
        {
            this.timeout = Math.max(1_000L, timeout.toMillis());
            return this;
        }

        /**
         * Sets how many inbox entries the client keeps in memory, the newest ones. Older mail stays reachable through the
         * device's history and by listing again. At least 1.
         *
         * @param entries The window.
         * @return This builder.
         */
        public Builder inboxWindow(int entries)
        {
            this.inboxWindow = Math.max(1, entries);
            return this;
        }

        /**
         * Pins and checks host keys in a store of this client's own instead of the resolver's shared one (by
         * default every client of a resolver shares its pins).
         *
         * @param store The store.
         * @return This builder.
         */
        public Builder hostKeyStore(HostKeyStoreInterface store)
        {
            this.hostKeyStore = store;
            return this;
        }

        /**
         * Completes the session's challenges right after the handshake.
         *
         * @param handler The challenge handler.
         * @return This builder.
         */
        public Builder challengeHandler(ChallengeHandlerInterface handler)
        {
            this.challengeHandler = handler;
            return this;
        }

        /**
         * Connects and performs the handshake.
         *
         * @return The connected client.
         * @throws SocialboxException If the server cannot be resolved, verified or reached, or refuses the session.
         */
        public SocialboxClient connect()
        {
            String serverDomain = this.domain != null ? this.domain : this.address != null ? this.address.domain() : null;
            if(serverDomain == null)
            {
                throw new IllegalStateException("Anonymous clients must name the server domain");
            }

            SigningKeyPair identityKeyPair = null;
            List<KeyExchangeKeyPair> boxKeys = List.of();
            if(this.hostKeyPair != null)
            {
                identityKeyPair = this.hostKeyPair;
            }
            else if(this.session != null || this.identity != null)
            {
                SessionIdentity keys = this.session != null ? this.session : SessionIdentity.generate(this.address);
                identityKeyPair = keys.signingKeyPair();
                boxKeys = this.boxKeys == null ? List.of(keys.kexKeyPair()) : this.boxKeys;
            }

            ServerResolver resolver = this.resolver == null ? ServerResolver.getDefault() : this.resolver;
            if(this.hostKeyStore != null)
            {
                resolver = resolver.withHostKeyStore(this.hostKeyStore);
            }

            AccountLogHead head = null;
            if(this.botKey != null && this.botKey.address().domain().equals(serverDomain))
            {
                List<HostKeyFingerprint> pinned = resolver.getHostKeyStore().getPinnedKeys(serverDomain);
                if((pinned == null || pinned.isEmpty()) && this.botKey.hostKeys() != null && !this.botKey.hostKeys().isEmpty())
                {
                    resolver.getHostKeyStore().setPinnedKeys(serverDomain, this.botKey.hostKeys().stream().map(HostKeyFingerprint::of).toList());
                }

                head = this.botKey.logHead();
            }
            if(this.identity != null && this.identity.address().domain().equals(serverDomain))
            {
                List<HostKeyFingerprint> pinned = resolver.getHostKeyStore().getPinnedKeys(serverDomain);
                if((pinned == null || pinned.isEmpty()) && !this.identity.hostKeys().isEmpty())
                {
                    resolver.getHostKeyStore().setPinnedKeys(serverDomain, this.identity.hostKeys().stream().map(HostKeyFingerprint::of).toList());
                }

                head = this.identity.logHead();
            }

            if(this.linked != null)
            {
                head = this.linked.head();
            }

            SocialboxClient client = new SocialboxClient(resolver, serverDomain, this.address, this.transports, identityKeyPair, boxKeys,
                    this.identity, this.keyRing == null ? this.rootSecrets : this.keyRing.getSecrets(), null, this.keyRing == null ? null : this.keyRing.getVaults(),
                    this.syncHeads, AccountPins.of(head, System.currentTimeMillis()), this.clientName, this.clientVersion,
                    this.identity != null ? this.identity.origin() : this.linked != null ? this.linked.origin() : null);
            client.linkedPasswordKey = this.linked == null ? null : this.linked.passwordKey();
            client.importLog = this.importLog;
            client.importing = this.importLog != null;
            client.importReceipts = this.importReceipts;
            client.recoveryKey = this.recoveryKey;
            client.timeout = this.timeout;
            client.inboxWindow = this.inboxWindow;
            client.proxy = this.proxy;
            client.connect();
            try
            {
                if(this.challengeHandler != null)
                {
                    client.completeChallenges(this.challengeHandler);
                }
                else
                {
                    client.logSessionIfOnlyChallenge();
                }

                if(client.getSessionInfo().authenticated())
                {
                    client.linkedPasswordKey = null;
                }
            }
            catch(RuntimeException e)
            {
                client.close();
                throw e;
            }

            return client;
        }
    }
}
