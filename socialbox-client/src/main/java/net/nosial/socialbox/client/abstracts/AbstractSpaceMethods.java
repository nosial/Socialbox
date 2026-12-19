package net.nosial.socialbox.client.abstracts;

import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.classes.cryptography.FileCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.interfaces.SpaceInviteInterface;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.interfaces.SpaceSettingsInterface;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.spaces.SpaceState;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import net.nosial.socialbox.objects.spaces.SpaceInvitation;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.client.objects.inbox.SendResult;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.classes.SpaceRoles;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.PrivateSpaceSession;
import net.nosial.socialbox.client.enums.InvitationStatus;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceRecordInterface;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.interfaces.SpaceSubscriptionInterface;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileReference;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.TreeMap;
import java.util.Set;
import java.util.HashSet;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the board and group chat methods share: the subscriptions this account's devices keep, the sessions and
 * replays of private spaces, and the rules of invitations.
 *
 * @param <A> The space's address.
 * @param <R> A private space's record.
 * @param <S> The subscription.
 * @param <P> A private space's replay.
 */
public abstract class AbstractSpaceMethods<A extends SpaceAddressInterface, R extends SpaceRecordInterface, S extends SpaceSubscriptionInterface, P> extends AbstractMethods
{
    protected static final int MAX_REPLAYS = 64;

    protected final Map<String, PrivateSpaceSession<R>> privateSessions = new ConcurrentHashMap<>();
    protected final Map<String, P> replays = new LinkedHashMap<>(16, 0.75f, true)
    {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, P> eldest)
        {
            return this.size() > MAX_REPLAYS;
        }
    };

    private final String subscriptions;
    private final Class<S> subscriptionType;
    private final Class<R> recordType;

    /**
     * Creates the method group.
     *
     * @param client The client.
     * @param subscriptions The sync collection of the subscriptions.
     * @param subscriptionType The subscription's class.
     * @param recordType A private space record's class.
     */
    protected AbstractSpaceMethods(SocialboxClient client, String subscriptions, Class<S> subscriptionType, Class<R> recordType)
    {
        super(client);
        this.subscriptions = subscriptions;
        this.subscriptionType = subscriptionType;
        this.recordType = recordType;
    }

    /**
     * Returns the client of a space's origin, which is this one for local spaces and otherwise this session signed in
     * there.
     *
     * @param space The space.
     * @return The client.
     */
    protected SocialboxClient origin(SpaceAddressInterface space)
    {
        return this.client.forDomain(space.domain());
    }

    /**
     * Returns the client of the server a new space is created on, refusing before anything is signed when that is
     * another domain's server that does not create spaces for other domains.
     *
     * @param space The space.
     * @param remoteCreate The property that allows it ({@code boards_remote_create} or {@code chats_remote_create}).
     * @return The client.
     * @throws SocialboxException With FORBIDDEN if the server does not create spaces for this account's domain.
     */
    protected SocialboxClient originForCreate(SpaceAddressInterface space, ServerProperty remoteCreate)
    {
        SocialboxClient origin = this.origin(space);
        if(!space.domain().equals(this.client.getDomain()) && !origin.getServer().information().getFlag(remoteCreate))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, String.format("%s creates spaces for its own accounts only", space.domain()));
        }

        return origin;
    }

    /**
     * Returns this account.
     *
     * @return The address.
     */
    protected PeerAddress self()
    {
        return this.client.requireAddress();
    }

    /**
     * Returns the key this session signs with.
     *
     * @return The key pair.
     */
    protected SigningKeyPair session()
    {
        return this.client.getIdentityKeyPair();
    }

    /**
     * Refuses to create a space as a bot. Bots create no spaces, and the origin of a
     * private one cannot tell who created it, so the client refuses for it.
     */
    protected void requireNotBot()
    {
        if(this.self().isBot())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Bots never create spaces");
        }
    }

    /**
     * Returns whether a key was a session key of an account at a time, by the account's log.
     *
     * @param author The account.
     * @param signer The key.
     * @param time The time.
     * @return True if genuine.
     */
    protected boolean isGenuine(PeerAddress author, TypedKey signer, long time)
    {
        return this.isGenuine(author, signer, time, true);
    }

    /**
     * Returns whether a key was a session key of an account at a time, by the account's log.
     *
     * @param author The account.
     * @param signer The key.
     * @param time The time.
     * @param recheck Whether to read the account's log again when the cached one does not show the key.
     * @return True if genuine.
     */
    protected boolean isGenuine(PeerAddress author, TypedKey signer, long time, boolean recheck)
    {
        return this.client.contacts().signedBySession(author, signer, time, recheck);
    }

    /**
     * Returns the subscription of a space.
     *
     * @param space The space.
     * @return The subscription, null if not followed.
     */
    protected S getSubscription(A space)
    {
        byte[] value = this.client.sync().get(this.subscriptions, space.toString());
        return value == null ? null : Codec.decode(Encoding.MSGPACK, value, this.subscriptionType);
    }

    /**
     * Stores a subscription on every device of this account, merged into the copy another device may have written
     * meanwhile (refetch, merge and retry), so no device drops another's secrets or moves the pinned head back. Secrets
     * are joined by epoch (an epoch gains a missing administrator secret, never another member secret), the head with
     * the higher position wins, and an owner secret is kept unless this write drops it.
     *
     * @param subscription The subscription.
     */
    protected void putSubscription(S subscription)
    {
        this.putSubscription(subscription, false);
    }

    /**
     * Stores a subscription, merged as {@link #putSubscription(SpaceSubscriptionInterface)} does.
     *
     * @param subscription The subscription.
     * @param dropOwner Whether this write drops the owner secret (the space was handed on).
     */
    protected void putSubscription(S subscription, boolean dropOwner)
    {
        this.client.sync().update(this.subscriptions, subscription.space().toString(), current ->
        {
            S stored = current == null ? null : Codec.decode(Encoding.MSGPACK, current, this.subscriptionType);
            return Codec.encode(Encoding.MSGPACK, stored == null ? subscription : mergeSubscriptions(stored, subscription, dropOwner));
        });
    }

    /**
     * Merges a written subscription into the stored one.
     *
     * @param stored The stored copy.
     * @param written The copy written.
     * @param dropOwner Whether the write drops the owner secret.
     * @return The merged subscription.
     */
    @SuppressWarnings("unchecked")
    protected static <S extends SpaceSubscriptionInterface> S mergeSubscriptions(S stored, S written, boolean dropOwner)
    {
        AccountLogHead head = stored.logHead() != null && (written.logHead() == null || stored.logHead().seq() > written.logHead().seq()) ?
                stored.logHead() : written.logHead();
        if(written.nonce() == null || stored.nonce() == null || !Arrays.equals(written.nonce(), stored.nonce()))
        {
            return (S) written.withKeys(head, written.secrets(), written.ownerSecret());
        }

        Map<Long, SpaceSecrets> secrets = new TreeMap<>();
        (stored.secrets() == null ? List.<SpaceSecrets>of() : stored.secrets()).forEach(secret -> secrets.put(secret.epoch(), secret));
        for(SpaceSecrets secret : written.secrets() == null ? List.<SpaceSecrets>of() : written.secrets())
        {
            SpaceSecrets held = secrets.get(secret.epoch());
            if(held == null || (held.admin() == null && secret.admin() != null && Arrays.equals(held.member(), secret.member())))
            {
                secrets.put(secret.epoch(), secret);
            }
        }

        byte[] owner = dropOwner ? null : written.ownerSecret() != null ? written.ownerSecret() : stored.ownerSecret();
        return (S) written.withKeys(head, List.copyOf(secrets.values()), owner);
    }

    /**
     * Lists the followed spaces.
     *
     * @return The subscriptions.
     */
    public List<S> listSubscriptions()
    {
        return this.client.sync().getAll(this.subscriptions).values().stream().map(value -> Codec.decode(Encoding.MSGPACK, value,
                this.subscriptionType)).toList();
    }

    /**
     * Returns the session of a private space this account follows, opened on first use.
     *
     * @param space The private space.
     * @return The session.
     * @throws SocialboxException With NOT_FOUND if the account does not follow the space as a member.
     */
    protected PrivateSpaceSession<R> privateSession(A space)
    {
        PrivateSpaceSession<R> session = this.privateSessions.computeIfAbsent(space.toString(), key ->
        {
            S subscription = this.getSubscription(space);
            if(subscription == null || subscription.nonce() == null)
            {
                throw new SocialboxException(StandardError.NOT_FOUND, "This account does not follow the private space " + space);
            }

            return new PrivateSpaceSession<>(this.client, space, subscription.nonce(), subscription.secrets(), subscription.ownerSecret(), this.recordType,
                    AbstractSpaceMethods::classOf);
        });

        // Another device of this account may have taken newer secrets since this session opened
        S stored = this.getSubscription(space);
        if(stored != null && stored.secrets() != null && Arrays.equals(stored.nonce(), session.getNonce()))
        {
            List<SpaceSecrets> held = session.getSecrets();
            for(SpaceSecrets secret : stored.secrets())
            {
                if(held.stream().noneMatch(known -> known.epoch() == secret.epoch()))
                {
                    session.addSecrets(secret);
                }
            }
        }

        return session;
    }

    /**
     * Returns the session of a private space this account follows, for the function sets that reach the space's origin
     * with its proofs and keys too (p2p calls).
     *
     * @param space The private space.
     * @return The session.
     * @throws SocialboxException With NOT_FOUND if the account does not follow the space as a member.
     */
    public PrivateSpaceSession<R> privateSessionOf(A space)
    {
        return this.privateSession(space);
    }

    /**
     * Returns a private space's governance, replayed from its sealed records and checked, for the function sets that
     * decide with it (p2p calls).
     *
     * @param space The private space.
     * @return The state.
     */
    public SpaceStateInterface privateGovernanceOf(A space)
    {
        return this.privateState(space);
    }

    /**
     * Forgets a space this account no longer follows, its subscription, session and replay.
     *
     * @param space The space.
     * @return True if it was followed.
     */
    protected boolean forget(A space)
    {
        PrivateSpaceSession<R> session = this.privateSessions.remove(space.toString());
        synchronized(this.replays)
        {
            this.replays.remove(space.toString());
        }

        if(session != null)
        {
            session.close();
        }

        return this.client.sync().delete(this.subscriptions, space.toString());
    }

    /**
     * Closes the private spaces' sessions.
     */
    protected void closeSessions()
    {
        this.privateSessions.values().forEach(PrivateSpaceSession::close);
        this.privateSessions.clear();
    }

    /**
     * Asks a member of a private space (typically whoever shared it) to be invited, with a request message, since its
     * origin knows no members.
     *
     * @param space The private space.
     * @param note A note, may be null.
     * @param member The member to ask.
     * @param type The request's message type.
     * @param field The content field that names the space.
     */
    protected void requestPrivateJoin(A space, String note, PeerAddress member, InboxMessageType type, String field)
    {
        if(!space.isPrivate() || member == null)
        {
            throw new IllegalArgumentException("A private space is asked to join of one of its members");
        }

        Map<String, Object> content = new LinkedHashMap<>();
        content.put(field, space.toString());
        if(note != null)
        {
            content.put("note", note);
        }

        this.client.inbox().send(new MailDraft(type, List.of(member), null, null, "Request to join " + space, note, content, null, null, null,
                null, null));
    }

    /**
     * Uploads a file into a space's container, with a member's access proof for a private space.
     *
     * @param space The space.
     * @param source The file.
     * @param name Its name.
     * @param contentType Its media type.
     * @return The file's reference (with its key).
     */
    public FileReference uploadFile(A space, Path source, String name, String contentType)
    {
        if(!space.isPrivate())
        {
            return this.origin(space).files().uploadToContainer(source, name, contentType, space.container(), null);
        }

        PrivateSpaceSession<R> session = this.privateSession(space);
        return session.getClient().files().uploadToContainer(source, name, contentType, space.container(),
                () -> session.containerProof(StandardMethod.FILES_CREATE.getName()));
    }

    /**
     * Returns a space's display picture. A private space's is fetched anonymously, as everything of it is.
     *
     * @param space The space.
     * @param picture The picture its settings name, null for none.
     * @return The image, null for none.
     * @throws SocialboxException With PICTURE_INVALID if the picture breaks a rule.
     */
    public byte[] downloadPicture(A space, Picture picture)
    {
        return picture == null ? null : this.client.pictures().download(picture, () -> space.isPrivate() ? this.privateSession(space).getClient() :
                this.origin(space));
    }

    /**
     * Refuses to create a private space whose settings name a picture. It is set once the space exists.
     *
     * @param settings The settings.
     * @throws IllegalArgumentException If they name one.
     */
    protected static void requireNoPicture(SpaceSettingsInterface settings)
    {
        if(settings.picture() != null)
        {
            throw new IllegalArgumentException("A space's picture is set after it is created");
        }
    }

    /**
     * Sets a private space's picture at its origin, ahead of the sealed settings that name it.
     *
     * @param space The space.
     * @param cleanup The space's Auto Cleanup.
     * @param image The image.
     * @return The picture for the settings.
     */
    protected Picture putPrivatePicture(A space, long cleanup, byte[] image)
    {
        if(!SpaceRoles.has(this.privateState(space), this.self(), SpacePermission.SETTINGS))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Not allowed to change the settings");
        }

        Picture picture = Pictures.describe(image, FileCryptography.generateKey());
        this.privateSession(space).setPolicy(cleanup, picture, image);
        return picture;
    }

    /**
     * Downloads a file of a space.
     *
     * @param space The space the file belongs to, null for a direct chat's.
     * @param reference The file.
     * @return Its bytes.
     */
    public byte[] downloadFile(A space, FileReference reference)
    {
        if(space == null || !space.isPrivate())
        {
            return this.client.files().downloadBytes(reference);
        }

        PrivateSpaceSession<R> session = this.privateSession(space);
        return session.getClient().files().downloadBytesHere(reference, () -> session.containerProof(StandardMethod.FILES_OPEN.getName()));
    }

    /**
     * Downloads a file of a space to a path.
     *
     * @param space The space the file belongs to, null for a direct chat's.
     * @param reference The file.
     * @param target Where to write it.
     */
    public void downloadFile(A space, FileReference reference, Path target)
    {
        if(space == null || !space.isPrivate())
        {
            this.client.files().download(reference, target);
            return;
        }

        PrivateSpaceSession<R> session = this.privateSession(space);
        session.getClient().files().downloadHere(reference, target, () -> session.containerProof(StandardMethod.FILES_OPEN.getName()));
    }

    /**
     * Saves a copy of a space's file among this account's own files.
     *
     * @param space The space the file belongs to, null for a direct chat's.
     * @param reference The file.
     * @param folderUuid The folder among the account's files, null for the top.
     * @return The account's copy.
     */
    public FileEntry saveFile(A space, FileReference reference, UUID folderUuid)
    {
        if(space == null || !space.isPrivate())
        {
            return this.client.files().saveCopy(reference, folderUuid);
        }

        return this.client.files().saveCopy(reference, folderUuid, target -> this.downloadFile(space, reference, target));
    }

    /**
     * Returns the public space a host's notification links to, for its actions (join, decline).
     *
     * @param entry The notification.
     * @param type The space's address class.
     * @return The space.
     * @throws IllegalArgumentException If the notification names no public space of its sender.
     */
    protected A linked(NotificationEntry entry, Class<A> type)
    {
        Hotlink link = entry.content().link();
        A space = link != null && type.isInstance(link.target()) ? type.cast(link.target()) : null;
        if(space == null || space.isPrivate() || !entry.sender().isHost() || !space.domain().equals(entry.sender().domain()))
        {
            throw new IllegalArgumentException("The notification names no space of its sender");
        }

        return space;
    }

    /**
     * Returns what a private space's record is to its origin's cleanup. Governance is kept, and anything else is
     * content.
     *
     * @param record The record.
     * @return The class.
     */
    protected static RecordClass classOf(SpaceRecordInterface record)
    {
        return record.entry() != null ? RecordClass.LOG : RecordClass.CONTENT;
    }

    /**
     * Determines an account's invitation status in a space.
     *
     * @param state The space.
     * @param self The account.
     * @param answer The answer this account's devices recorded, may be null.
     * @return The status.
     */
    public static InvitationStatus status(SpaceStateInterface state, PeerAddress self, String answer)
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
     * Refuses to act on an invitation that is no longer open.
     *
     * @param status The invitation's status.
     * @throws SocialboxException With CONFLICT if it is not open.
     */
    protected static void requireOpen(InvitationStatus status)
    {
        if(!status.isOpen())
        {
            throw new SocialboxException(StandardError.CONFLICT, "The invitation was already " + status.name().toLowerCase(Locale.ROOT));
        }
    }

    /**
     * Returns a private space's replayed state.
     *
     * @param space The private space.
     * @return The state.
     */
    protected abstract SpaceState<?, ?, ?> privateState(A space);

    /**
     * Appends a governance entry to a private space's log.
     *
     * @param space The private space.
     * @param type The entry type's constant name, such as {@code INVITE}.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @return The state afterwards.
     */
    protected abstract SpaceState<?, ?, ?> appendGovernance(A space, String type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions,
                                                           long until);

    /**
     * Appends an entry to a public space's log at its origin.
     *
     * @param space The public space.
     * @param type The entry type's constant name, such as {@code BAN}.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param until When a ban or mute ends (ms), 0 for never.
     */
    protected abstract void appendPublic(A space, String type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long until);

    /**
     * Returns the message type of a private space's new keys.
     *
     * @return The type.
     */
    protected abstract InboxMessageType rekeyType();

    /**
     * Opens an invitation, or new keys, of the space's kind, refusing anything that is not genuine.
     *
     * @param message The message.
     * @param type The expected message type.
     * @return What it carries.
     */
    protected abstract SpaceInviteInterface openInvite(OpenedMessage message, InboxMessageType type);

    /**
     * Returns whether a private space's members keep reading earlier epochs after a rekey.
     *
     * @param state The space before the rekey.
     * @return True if the earlier secrets stay with the new ones.
     */
    protected abstract boolean keepsHistory(SpaceState<?, ?, ?> state);

    /**
     * Returns the message type of the space's invitations.
     *
     * @return The type.
     */
    protected abstract InboxMessageType inviteType();

    /**
     * Builds the invitation (or new keys) a private space's member sends.
     *
     * @return The invitation, as the message carries it.
     */
    protected abstract Object invite(A space, byte[] nonce, List<SpaceSecrets> secrets, List<HostKey> hostKeys, AccountLogHead head, SpaceRole offered, byte[] ownerSecret, List<SpacePermission> permissions);

    /**
     * Builds the subscription of a private space this account joins.
     *
     * @return The subscription.
     */
    protected abstract S joinedSubscription(A space, AccountLogHead head, byte[] nonce, List<SpaceSecrets> secrets);

    /**
     * Returns the secrets an opened message carries for a private space, when it is a genuine invitation to it.
     *
     * @param opened The message.
     * @param space The space.
     * @param nonce The space's nonce.
     * @return The secrets, null if the message is no such invitation.
     */
    protected abstract List<SpaceSecrets> invitedSecrets(OpenedMessage opened, A space, byte[] nonce);

    /**
     * Invites an account to a private space as a member.
     *
     * @param space The private space.
     * @param account The account.
     */
    public void invitePrivate(A space, PeerAddress account)
    {
        this.invitePrivate(space, account, null, null);
    }

    /**
     * Invites an account to a private space, as a member or as an administrator with permissions; an invitee whose
     * permissions let it manage members gets the administrator secret with the invitation. Inviting someone already
     * invited the same way sends the invitation again. A new invitation needs a free place under the origin's member
     * limit, and one that is not delivered is withdrawn, so it holds no place.
     *
     * @param space The private space.
     * @param account The account.
     * @param role {@link SpaceRole#ADMIN} for an administrator, null for a member.
     * @param permissions The administrator permissions.
     * @throws SocialboxException With LIMIT_EXCEEDED when the space is full, or the delivery's error.
     */
    public void invitePrivate(A space, PeerAddress account, SpaceRole role, List<SpacePermission> permissions)
    {
        boolean admin = role == SpaceRole.ADMIN;
        SpaceState<?, ?, ?> before = this.privateState(space);
        SpaceInvitation pending = before.getInvitation(account);
        boolean same = pending != null && pending.isAdmin() == admin && (!admin || pending.permissions().equals(permissions == null ? Set.of() : Set.copyOf(permissions)));
        if(same && before.roleOf(account) == SpaceRole.VISITOR)
        {
            requireDelivered(this.sendSecrets(space, account, SpaceRole.MEMBER, before, this.inviteType(), null), account);
            return;
        }

        long max = this.privateSession(space).getClient().getServer().information().getProperty(ServerProperty.MAX_PRIVATE_MEMBERS);
        if(pending == null && before.size() + before.getInvited().size() >= max)
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, String.format("The space has %d members and %d pending invitations of the %d " +
                    "its server allows; withdraw an invitation to make room", before.size(), before.getInvited().size(), max));
        }

        SpaceState<?, ?, ?> state = this.appendGovernance(space, "INVITE", account, admin ? SpaceRole.ADMIN : null, admin ? permissions : null, 0);
        SendResult sent;
        try
        {
            sent = this.sendSecrets(space, account, SpaceRole.MEMBER, state, this.inviteType(), null);
        }
        catch(RuntimeException e)
        {
            this.appendGovernance(space, "WITHDRAW", account, null, null, 0);
            throw e;
        }

        if(failure(sent, account) != null)
        {
            this.appendGovernance(space, "WITHDRAW", account, null, null, 0);
            requireDelivered(sent, account);
        }
    }

    /**
     * Sends a private space's current secrets to an account, with an invitation or as new keys. The administrator
     * secret goes only to the owner and to those who manage members (or are invited to).
     *
     * @param space The private space.
     * @param account The recipient.
     * @param role The role offered or held.
     * @param state The space's state.
     * @param type The message type, the invitation's or the new keys'.
     * @param ownerSecret The owner secret, null unless handing the space over.
     * @return The send's result.
     */
    protected SendResult sendSecrets(A space, PeerAddress account, SpaceRole role, SpaceState<?, ?, ?> state, InboxMessageType type, byte[] ownerSecret)
    {
        PrivateSpaceSession<R> session = this.privateSession(space);
        SpaceInvitation invitation = state.getInvitation(account);
        boolean invitedAdmin = invitation != null && invitation.isAdmin() && state.roleOf(account) == SpaceRole.VISITOR;
        boolean admin = role == SpaceRole.OWNER || SpaceRoles.has(state, account, SpacePermission.MEMBERS) ||
                (invitedAdmin && invitation.permissions().contains(SpacePermission.MEMBERS));
        SpaceRole offered = invitedAdmin && type == this.inviteType() ? SpaceRole.ADMIN : role;
        SpaceSecrets held = session.current();
        List<SpaceSecrets> secrets = List.of(admin && held.admin() != null ? held : new SpaceSecrets(held.epoch(), held.member(), null));
        Object invite = this.invite(space, session.getNonce(), secrets, session.getClient().getServer().information().keys(), state.getHead(), offered,
                ownerSecret, invitedAdmin ? List.copyOf(invitation.permissions()) : null);
        String title = state.getSettings() == null ? space.toString() : state.getSettings().title();
        return this.client.inbox().send(new MailDraft(type, List.of(account), null, null, (type == this.inviteType() ? "Invitation to " : "New keys of ")
                + title, null, Codec.toMap(invite), null, null, null, null, null));
    }

    /**
     * Joins a private space this account was invited to. The secrets of every genuine invitation to it are merged, each
     * account that sent keys must have the right to invite, the log must hold the invitation, and every secret kept must
     * derive to the keys the log names for its epoch. A space this account still follows keeps its subscription and
     * only gains the verified secrets of the invitation.
     *
     * @param message The invitation accepted.
     * @param space The private space.
     * @param nonce Its nonce.
     * @param offered The secrets the invitation carries.
     * @param head The log head the invitation names.
     * @throws SocialboxException With FORBIDDEN if the keys or the log do not show a genuine invitation.
     */
    @SuppressWarnings("unchecked")
    protected void joinPrivate(OpenedMessage message, A space, byte[] nonce, List<SpaceSecrets> offered, AccountLogHead head)
    {
        // Accepting an invitation is a direct interaction with whoever sent it
        this.client.contacts().remember(message.message().from());
        S existing = this.getSubscription(space);
        if(existing != null && existing.nonce() != null)
        {
            PrivateSpaceSession<R> session = this.privateSession(space);
            offered.forEach(secret -> this.takeSecrets(space, session, secret));
            this.putSubscription((S) existing.withKeys(existing.logHead(), session.getSecrets(), session.getOwnerSecret()));
            SpaceState<?, ?, ?> state = this.privateState(space);
            if(!SpaceRoles.has(state, message.message().from(), SpacePermission.MEMBERS))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, message.message().from() + " sent keys for the space without the right to invite");
            }

            this.requireInvited(space, state, false);
            return;
        }

        Map<Long, SpaceSecrets> secrets = new TreeMap<>();
        offered.forEach(secret -> secrets.put(secret.epoch(), secret));
        Set<PeerAddress> contributors = new HashSet<>();
        contributors.add(message.message().from());
        for(MailboxEntry entry : this.client.inbox().listEntries())
        {
            if(entry.summary() == null || entry.summary().type() != this.inviteType() || !entry.verification().isVerified())
            {
                continue;
            }

            try
            {
                OpenedMessage opened = this.client.inbox().open(entry);
                List<SpaceSecrets> other = this.invitedSecrets(opened, space, nonce);
                for(SpaceSecrets secret : other == null ? List.<SpaceSecrets>of() : other)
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

        this.putSubscription(this.joinedSubscription(space, head, nonce, List.copyOf(secrets.values())));
        SpaceState<?, ?, ?> state = this.privateState(space);
        for(PeerAddress contributor : contributors)
        {
            if(!SpaceRoles.has(state, contributor, SpacePermission.MEMBERS))
            {
                this.forget(space);
                throw new SocialboxException(StandardError.FORBIDDEN, contributor + " sent keys for the space without the right to invite");
            }
        }

        // Only secrets that derive to the keys the log names are kept; the accepted invitation's own must be among them
        PrivateSpaceSession<R> session = this.privateSession(space);
        boolean dropped = false;
        for(SpaceSecrets held : session.getSecrets())
        {
            if(!SpaceCryptography.matches(space.spaceType(), nonce, held, state.getEpochKeys(held.epoch())))
            {
                if(offered.stream().anyMatch(secret -> secret.epoch() == held.epoch()))
                {
                    this.forget(space);
                    throw new SocialboxException(StandardError.FORBIDDEN, "The invitation's keys are not the ones the space's log names");
                }

                session.removeSecrets(held.epoch());
                dropped = true;
            }
        }

        if(dropped)
        {
            S joined = this.joinedSubscription(space, head, nonce, session.getSecrets());
            this.client.sync().put(this.subscriptions, space.toString(), Codec.encode(Encoding.MSGPACK, joined));
            state = this.privateState(space);
        }

        this.requireInvited(space, state, true);
    }

    /**
     * Writes this account's JOIN when the space's log holds an invitation for it and it is not a member yet.
     *
     * @param space The private space.
     * @param state The space as replayed.
     * @param forgetOnFailure Whether to forget the space when the log holds no invitation (a space just followed).
     */
    private void requireInvited(A space, SpaceState<?, ?, ?> state, boolean forgetOnFailure)
    {
        if(state.roleOf(this.self()) == SpaceRole.VISITOR)
        {
            if(!state.getInvited().contains(this.self()))
            {
                if(forgetOnFailure)
                {
                    this.forget(space);
                }

                throw new SocialboxException(StandardError.FORBIDDEN, "The space's log holds no invitation for this account");
            }

            this.appendGovernance(space, "JOIN", null, null, null, 0);
        }
    }

    /**
     * Appends an entry for the specified space by delegating to the appropriate
     * private or public space append operation.
     *
     * @param space the space for which the entry is appended
     * @param type the entry type to append
     * @param target the peer address*/
    private void appendEntry(A space, String type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long until)
    {
        if(space.isPrivate())
        {
            this.appendGovernance(space, type, target, role, permissions, until);
        }
        else
        {
            this.appendPublic(space, type, target, role, permissions, until);
        }
    }

    /**
     * Bans an account, for good or until a time. Banning a member of a private space moves it to new keys the account
     * never gets.
     *
     * @param space The space.
     * @param account The account.
     * @param until When the ban ends (ms), 0 for never.
     */
    public void ban(A space, PeerAddress account, long until)
    {
        boolean member = space.isPrivate() && this.privateState(space).roleOf(account) != SpaceRole.VISITOR;
        this.appendEntry(space, "BAN", account, null, null, until);
        if(member)
        {
            this.rekeyPrivate(space, account);
        }
    }

    /**
     * Lifts a ban.
     *
     * @param space The space.
     * @param account The account.
     */
    public void unban(A space, PeerAddress account)
    {
        this.appendEntry(space, "UNBAN", account, null, null, 0);
    }

    /**
     * Mutes an account, for good or until a time.
     *
     * @param space The space.
     * @param account The account.
     * @param until When the mute ends (ms), 0 for never.
     */
    public void mute(A space, PeerAddress account, long until)
    {
        this.appendEntry(space, "MUTE", account, null, null, until);
    }

    /**
     * Lifts a mute.
     *
     * @param space The space.
     * @param account The account.
     */
    public void unmute(A space, PeerAddress account)
    {
        this.appendEntry(space, "UNMUTE", account, null, null, 0);
    }

    /**
     * Changes an account's role. On a private space, making a member a visitor removes it, whoever gains the right to
     * manage members gets the administrator secret, and whoever loses it leaves the space on keys it no longer holds.
     *
     * @param space The space.
     * @param account The account.
     * @param role The role.
     * @param permissions The administrator permissions, for an administrator.
     */
    public void setRole(A space, PeerAddress account, SpaceRole role, List<SpacePermission> permissions)
    {
        if(!space.isPrivate())
        {
            this.appendPublic(space, "ROLE", account, role, permissions, 0);
            return;
        }

        if(role == SpaceRole.VISITOR)
        {
            this.removeMember(space, account, false);
            return;
        }

        boolean held = SpaceRoles.has(this.privateState(space), account, SpacePermission.MEMBERS);
        SpaceState<?, ?, ?> state = this.appendGovernance(space, "ROLE", account, role, permissions, 0);
        boolean holds = SpaceRoles.has(state, account, SpacePermission.MEMBERS);
        if(held && !holds)
        {
            this.rekeyPrivate(space, null);
        }
        else if(holds && !held)
        {
            this.sendSecrets(space, account, role, state, this.rekeyType(), null);
        }
    }

    /**
     * Hands the space to another account. A private space's owner secret goes to the new owner, who replaces the owner
     * key, and this account forgets it.
     *
     * @param space The space.
     * @param account The new owner.
     * @throws SocialboxException With FORBIDDEN if this account does not own the private space.
     */
    @SuppressWarnings("unchecked")
    public void transfer(A space, PeerAddress account)
    {
        if(!space.isPrivate())
        {
            this.appendPublic(space, "TRANSFER", account, null, null, 0);
            return;
        }

        PrivateSpaceSession<R> session = this.privateSession(space);
        byte[] ownerSecret = session.getOwnerSecret();
        if(ownerSecret == null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Only the owner hands a space on");
        }

        SpaceState<?, ?, ?> state = this.appendGovernance(space, "TRANSFER", account, null, null, 0);
        this.sendSecrets(space, account, SpaceRole.OWNER, state, this.rekeyType(), ownerSecret);
        session.dropOwnerSecret();
        this.putSubscription((S) this.getSubscription(space).withKeys(state.getHead(), session.getSecrets(), null), true);
    }

    /**
     * Removes (or bans) a member. On a private space it moves the space to new keys the member never gets and sends
     * them to everyone remaining.
     *
     * @param space The space.
     * @param account The member.
     * @param ban Whether to ban rather than only remove.
     */
    public void removeMember(A space, PeerAddress account, boolean ban)
    {
        this.appendEntry(space, ban ? "BAN" : "ROLE", account, ban ? null : SpaceRole.VISITOR, null, 0);
        if(space.isPrivate())
        {
            this.rekeyPrivate(space, account);
        }
    }

    /**
     * Withdraws a pending invitation, freeing its place.
     *
     * @param space The space.
     * @param account The invited account.
     */
    public void withdrawInvite(A space, PeerAddress account)
    {
        this.appendEntry(space, "WITHDRAW", account, null, null, 0);
    }

    /**
     * Moves a private space to new keys. The secrets of the next epoch are sent to every remaining member, and the
     * invitations still pending are sent again with them, so the invitees read what is written from now on.
     *
     * @param space The private space.
     * @param removed The account that must not get the new keys, null if none.
     */
    @SuppressWarnings("unchecked")
    public void rekeyPrivate(A space, PeerAddress removed)
    {
        PrivateSpaceSession<R> session = this.privateSession(space);
        session.rekey(new SpaceSecrets(session.current().epoch() + 1, SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret()),
                this.keepsHistory(this.privateState(space)));
        SpaceState<?, ?, ?> state = this.appendGovernance(space, "REKEY", null, null, null, 0);
        this.putSubscription((S) this.getSubscription(space).withKeys(state.getHead(), session.getSecrets(), session.getOwnerSecret()));

        List<PeerAddress> remaining = new ArrayList<>();
        remaining.add(state.getOwner());
        remaining.addAll(state.getAdmins().keySet());
        remaining.addAll(state.getMembers());
        for(PeerAddress member : remaining)
        {
            if(member != null && !member.equals(this.self()) && !member.equals(removed))
            {
                this.sendSecrets(space, member, state.roleOf(member), state, this.rekeyType(), null);
            }
        }

        for(PeerAddress invited : state.getInvited())
        {
            if(!invited.equals(removed) && state.roleOf(invited) == SpaceRole.VISITOR)
            {
                this.sendSecrets(space, invited, SpaceRole.MEMBER, state, this.inviteType(), null);
            }
        }
    }

    /**
     * Applies the new keys of a private space, which a member sent after a rekey, a role change or a handover.
     *
     * @param message The opened message with the new keys.
     * @return The space.
     * @throws SocialboxException With NOT_FOUND if this account does not follow the space, FORBIDDEN if the keys hand
     *                            over a space the log does not give this account.
     */
    @SuppressWarnings("unchecked")
    public A acceptRekey(OpenedMessage message)
    {
        SpaceInviteInterface invite = this.openInvite(message, this.rekeyType());
        A space = (A) invite.space();
        S current = space == null ? null : this.getSubscription(space);
        if(current == null)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "This account does not follow the space");
        }

        PrivateSpaceSession<R> session = this.privateSession(space);
        boolean taken = false;
        for(SpaceSecrets next : invite.secrets())
        {
            taken |= this.takeSecrets(space, session, next);
        }

        // An owner secret is taken once, from the handover; a later one could only replace the owner key with junk
        boolean handover = invite.ownerSecret() != null && session.getOwnerSecret() == null;
        if(!taken && !handover)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The space's log names none of these keys");
        }

        if(!SpaceRoles.has(this.privateState(space), message.message().from(), SpacePermission.MEMBERS))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The sender does not manage this space's members");
        }

        if(handover)
        {
            // The space was handed to this account. Replace the owner key so the previous owner's secret stops working
            if(!this.self().equals(this.privateState(space).getOwner()))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, "The space's log does not hand the space to this account");
            }

            session.setOwnerKey(invite.ownerSecret(), SpaceCryptography.generateSecret());
        }

        this.putSubscription((S) current.withKeys(current.logHead(), session.getSecrets(), session.getOwnerSecret()));
        return space;
    }

    /**
     * Takes one epoch's secrets only if they derive to the keys the space's signed log names for that epoch, whoever
     * sent them. A rekey's entry is sealed under the epoch it starts, so the secrets are tried, the log replayed with
     * them, and dropped again unless its entry opens and names their keys. An epoch already held keeps its member secret
     * and only gains a missing administrator secret.
     *
     * @param space The private space.
     * @param session Its session.
     * @param next The secrets.
     * @return True if this account now holds them.
     */
    protected boolean takeSecrets(A space, PrivateSpaceSession<R> session, SpaceSecrets next)
    {
        if(next == null || next.member() == null)
        {
            return false;
        }

        SpaceSecrets held = session.getSecrets().stream().filter(secrets -> secrets.epoch() == next.epoch()).findFirst().orElse(null);
        if(held != null && (!Arrays.equals(held.member(), next.member()) || held.admin() != null || next.admin() == null))
        {
            return Arrays.equals(held.member(), next.member()) && (next.admin() == null || Arrays.equals(held.admin(), next.admin()));
        }

        session.addSecrets(next);
        if(SpaceCryptography.matches(space.spaceType(), session.getNonce(), next, this.privateState(space).getEpochKeys(next.epoch())))
        {
            return true;
        }

        if(held == null)
        {
            session.removeSecrets(next.epoch());
        }
        else
        {
            session.addSecrets(held);
        }

        return false;
    }

    /**
     * Declines an invitation to a private space. The log takes a decline only while the invitation is pending, so the
     * space is followed just long enough to write it.
     *
     * @param space The private space.
     * @param invite The invitation.
     */
    protected void declinePrivate(A space, SpaceInviteInterface invite)
    {
        boolean followed = this.getSubscription(space) != null;
        if(!followed)
        {
            this.putSubscription(this.joinedSubscription(space, invite.logHead(), invite.nonce(), invite.secrets()));
        }

        try
        {
            this.appendGovernance(space, "DECLINE", null, null, null, 0);
        }
        finally
        {
            if(!followed)
            {
                this.forget(space);
            }
        }
    }

    /**
     * Returns the status of an invitation to a private space that was not declined.
     *
     * @param space The private space.
     * @param answer The answer this account's devices recorded, may be null.
     * @return The status.
     */
    protected InvitationStatus privateInvitationStatus(A space, String answer)
    {
        if(this.getSubscription(space) != null)
        {
            return status(this.privateState(space), this.self(), answer);
        }

        return answer != null ? InvitationStatus.ACCEPTED : InvitationStatus.PENDING;
    }

    /**
     * Returns the failed delivery of a send to an account.
     *
     * @param sent The send's result, may be null.
     * @param account The account.
     * @return The failed delivery, null if it did not fail.
     */
    protected static DeliveryResult failure(SendResult sent, PeerAddress account)
    {
        if(sent == null || sent.results() == null)
        {
            return null;
        }

        return sent.results().stream().filter(result -> account.equals(result.recipient()) && result.status() == DeliveryStatus.FAILED).findFirst()
                .orElse(null);
    }

    /**
     * Refuses an invitation that was not delivered, with the delivery's error.
     *
     * @param sent The send's result.
     * @param account The invited account.
     * @throws SocialboxException With the delivery's error.
     */
    protected static void requireDelivered(SendResult sent, PeerAddress account)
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
}
