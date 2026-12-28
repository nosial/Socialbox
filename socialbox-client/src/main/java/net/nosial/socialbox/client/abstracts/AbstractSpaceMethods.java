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

package net.nosial.socialbox.client.abstracts;

import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.contacts.SharedPass;
import net.nosial.socialbox.client.classes.SpaceVouchers;
import net.nosial.socialbox.interfaces.SpaceEntryInterface;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.classes.AccountVerifier;
import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.classes.cryptography.FileCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.interfaces.SpaceInviteInterface;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.interfaces.SpaceSettingsInterface;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.spaces.SpaceState;
import net.nosial.socialbox.objects.spaces.SpaceKeySlot;
import net.nosial.socialbox.objects.spaces.SpaceLogHead;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.classes.cryptography.Cryptography;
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
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.RecordClass;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceRecordInterface;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.interfaces.SpaceSubscriptionInterface;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.files.FileReference;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.TreeMap;
import java.util.Set;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Arrays;
import java.util.Collections;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;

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
    private static final long EPOCH_LIFETIME = 14L * 24 * 60 * 60 * 1000;
    private static final int REKEY_ATTEMPTS = 4;
    private static final int MIN_SLOTS = 16;
    protected static final int MAX_REPLAYS = 64;
    private static final int MAX_GONE = 1_024;
    private static final long GONE_TTL = 10 * 60_000;
    private static final long UNREACHABLE_TTL = 10_000;
    private static final long PIN_INTERVAL = 60 * 60_000;
    private static final long HEAD_FRESHNESS = 60_000;

    protected final Map<String, PrivateSpaceSession<R>> privateSessions = new ConcurrentHashMap<>();
    protected final Map<String, P> replays = new LinkedHashMap<>(16, 0.75f, true)
    {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, P> eldest)
        {
            return this.size() > MAX_REPLAYS;
        }
    };

    private final Map<String, GoneSigner> goneSigners = Collections.synchronizedMap(new LinkedHashMap<>()
    {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, GoneSigner> eldest)
        {
            return this.size() > MAX_GONE;
        }
    });
    private final Map<String, Long> unreachable = new ConcurrentHashMap<>();
    private final Map<String, Standing> attested = new ConcurrentHashMap<>();
    private final Map<String, Long> pinned = new ConcurrentHashMap<>();
    private final Map<String, PublicHeads> publicHeads = new ConcurrentHashMap<>();
    private final Set<String> forked = ConcurrentHashMap.newKeySet();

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
     * Refuses to create a private space on a server that hosts none, before anything is made for it.
     *
     * @param domain The server's domain.
     * @throws SocialboxException With FEATURE_DISABLED if it hosts none.
     */
    protected void requirePrivateSpaces(String domain)
    {
        if(!this.client.forDomain(domain).getServer().information().getFlag(ServerProperty.PRIVATE_SPACES))
        {
            throw new SocialboxException(StandardError.FEATURE_DISABLED, String.format("%s hosts no private spaces", domain));
        }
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
     * Returns whether a key was a session key of an account when it signed something a public space holds. It goes by the
     * account's log, and once the account is gone by the standings the space's origin kept (core section 17.1).
     *
     * @param space The space.
     * @param author The account.
     * @param signer The key.
     * @param time The signed time (ms).
     * @return True if genuine.
     * @throws TransportException If a server could not be reached, which is not a verdict.
     */
    protected boolean isGenuineIn(SpaceAddressInterface space, PeerAddress author, TypedKey signer, long time)
    {
        AuthorStatus status = this.checkAuthor(space, author, signer, time, List.of());
        return status != null && status.isProven();
    }

    /**
     * Returns what is known of the author of a message, item or vote. Content whose author cannot be shown is labelled
     * instead of dropped, and one server that does not answer takes nothing else from the reader.
     *
     * @param space The space.
     * @param author The account.
     * @param signer The key.
     * @param time The signed time (ms).
     * @param carried The standings a private space holds of the key, empty for a public one, whose origin is asked.
     * @return The status, null if the account exists and did not sign it.
     */
    protected AuthorStatus authorIn(SpaceAddressInterface space, PeerAddress author, TypedKey signer, long time, List<Standing> carried)
    {
        return this.unlessUnreachable(author, () -> this.checkAuthor(space, author, signer, time, carried));
    }

    /**
     * Runs a check that asks an author's server, unless that server did not answer a moment ago.
     *
     * @param author The author.
     * @param check The check.
     * @return Its answer, UNAVAILABLE if a server did not answer.
     */
    protected AuthorStatus unlessUnreachable(PeerAddress author, Supplier<AuthorStatus> check)
    {
        Long failed = this.unreachable.get(author.domain());
        if(failed != null && System.currentTimeMillis() - failed < UNREACHABLE_TTL)
        {
            return AuthorStatus.UNAVAILABLE;
        }

        try
        {
            AuthorStatus status = check.get();
            this.unreachable.remove(author.domain());
            return status;
        }
        catch(TransportException e)
        {
            this.unreachable.put(author.domain(), System.currentTimeMillis());
            return AuthorStatus.UNAVAILABLE;
        }
    }

    /**
     * Determines the verification status of an author for a signed entry at the specified time.
     * Checks whether the signer is currently genuine, may have been compromised, is known to have
     * belonged to a deleted or gone account session, or cannot be confirmed.
     *
     * @param space the space in which the signed entry is being evaluated
     * @param author the peer address of the claimed author
     * @param signer the typed key used to sign the entry
     * @param time the timestamp associated with the signed entry
     * @param carried the standings carried with the entry, used for private spaces
     * @return the author status indicating whether the author is verified, deleted, unconfirmed, or null if the signer is invalid or cannot be accepted
     */
    private AuthorStatus checkAuthor(SpaceAddressInterface space, PeerAddress author, TypedKey signer, long time, List<Standing> carried)
    {
        if(signer == null)
        {
            return null;
        }

        String key = space + "|" + author + "|" + signer;
        GoneSigner known = this.goneSigners.get(key);
        if(known == null || time - ProtocolConstant.MAX_CLOCK_SKEW.getValue() >= known.before() || System.currentTimeMillis() - known.asked() > GONE_TTL)
        {
            if(this.isGenuine(author, signer, time))
            {
                return AuthorStatus.VERIFIED;
            }

            AccountSession taken = this.client.contacts().compromisedSession(author, signer);
            if(taken != null)
            {
                // Whoever took the key can sign and date anything before the revocation, so nothing tells whose words these are
                boolean possible = taken.added() <= time + ProtocolConstant.MAX_CLOCK_SKEW.getValue() && time <= taken.revoked();
                return possible ? AuthorStatus.UNCONFIRMED : null;
            }

            // Up to the clock skew before the new account's start nobody can tell whose entry it is without a standing
            long before = this.client.contacts().goneBefore(author, signer);
            if(time - ProtocolConstant.MAX_CLOCK_SKEW.getValue() >= before)
            {
                return null;
            }

            known = new GoneSigner(space.isPrivate() ? List.of() : this.fetchStandings(space, signer), before, System.currentTimeMillis());
            this.goneSigners.put(key, known);
        }

        if(this.wasSession(space.isPrivate() ? carried : known.standings(), author, signer, time))
        {
            return AuthorStatus.DELETED;
        }

        return time < known.before() ? AuthorStatus.UNCONFIRMED : null;
    }

    /**
     * Fetches the standings for the specified space and signer.
     *
     * @param space the space address used to request standings
     * @param signer the typed key identifying the signer whose standings are requested
     * @return the list of standings returned by the origin, or an empty list if a socialbox error occurs
     */
    private List<Standing> fetchStandings(SpaceAddressInterface space, TypedKey signer)
    {
        try
        {
            return List.of(this.origin(space).call(StandardMethod.SPACES_GET_STANDINGS, parameters("space", space.toString(), "signers", List.of(signer)),
                    Standing[].class));
        }
        catch(TransportException e)
        {
            throw e;
        }
        catch(SocialboxException e)
        {
            return List.of();
        }
    }

    /**
     * Returns what tells genuine signers in a private space. The origin cannot see who signs there, so the records carry
     * their authors' standings for when an account is gone.
     *
     * @param space The space.
     * @return The signers.
     */
    protected AbstractSpaceReplay.Signers signers(SpaceAddressInterface space)
    {
        return new AbstractSpaceReplay.Signers()
        {
            @Override
            public boolean isGenuine(PeerAddress account, TypedKey signer, long time)
            {
                return AbstractSpaceMethods.this.isGenuine(account, signer, time);
            }

            @Override
            public boolean isGenuine(PeerAddress account, TypedKey signer, long time, Standing standing)
            {
                return this.isGenuine(account, signer, time) || (standing != null && AbstractSpaceMethods.this.client.contacts().isGone(account, signer, time) &&
                        AbstractSpaceMethods.this.wasSession(List.of(standing), account, signer, time));
            }

            @Override
            public SpaceVouchers vouchers(Supplier<List<SpaceEntryInterface>> log)
            {
                return AbstractSpaceMethods.this.vouchers(space, log);
            }

            @Override
            public AuthorStatus statusOf(PeerAddress account, TypedKey signer, long time, List<Standing> standings)
            {
                return AbstractSpaceMethods.this.authorIn(space, account, signer, time, standings);
            }
        };
    }

    /**
     * Returns what tells which entries of a space's log a compromised session signed before it was taken.
     *
     * @param space The space.
     * @param log Reads the log's entries, asked at most once.
     * @return The vouchers, for one reading of the log.
     */
    protected SpaceVouchers vouchers(SpaceAddressInterface space, Supplier<? extends List<? extends SpaceEntryInterface>> log)
    {
        return new SpaceVouchers(space, log, this.client.contacts()::compromisedSession);
    }

    /**
     * Reads a page of a public space's log, unchecked.
     *
     * @param space The space.
     * @param after The seq after which to start, -1 for the first page.
     * @return The entries, empty at the end.
     */
    protected abstract List<? extends SpaceEntryInterface> publicLog(A space, long after);

    /**
     * Returns a public space's verified state.
     *
     * @param space The space.
     * @return The state.
     */
    protected abstract SpaceState<?, ?, ?> publicState(A space);

    /**
     * Reads a public space's log from a seq to its end, unchecked.
     *
     * @param space The space.
     * @param after The seq after which to start, -1 for the whole log.
     * @return The entries.
     */
    protected List<SpaceEntryInterface> publicLogAfter(A space, long after)
    {
        List<SpaceEntryInterface> log = new ArrayList<>();
        while(true)
        {
            long from = log.isEmpty() ? after : log.getLast().seq();
            List<? extends SpaceEntryInterface> page = this.publicLog(space, from);
            if(page.isEmpty() || page.getLast().seq() <= from)
            {
                return log;
            }

            log.addAll(page);
        }
    }

    /**
     * Returns the followed spaces and those the account has without following them.
     */
    protected List<A> knownSpaces()
    {
        return this.listSubscriptions().stream().map(subscription -> (A) subscription.space()).toList();
    }

    /**
     * A space log head the revocation of a compromised session vouches for.
     *
     * @param name What names it ({@link SpaceCryptography#logHead}).
     * @param owned Whether the account owns the space.
     */
    public record NamedHead(byte[] name, boolean owned)
    {
    }

    /**
     * Names the log head of every space whose log holds an entry of one of the account's sessions, so what it signed there
     * still counts once it is revoked as compromised. A space whose origin does not answer in time is named by the head
     * this account verified last.
     *
     * @param signer The session's signing key.
     * @param deadline When to stop asking origins (ms).
     * @return The heads.
     */
    public List<NamedHead> headsSignedBy(TypedKey signer, long deadline)
    {
        List<NamedHead> heads = new ArrayList<>();
        for(A space : this.knownSpaces())
        {
            S subscription = this.getSubscription(space);
            AccountLogHead head = subscription == null ? null : subscription.logHead();
            boolean owned = subscription != null && subscription.ownerSecret() != null;
            if(System.currentTimeMillis() < deadline)
            {
                try
                {
                    SpaceState<?, ?, ?> state = this.verifiedState(space);
                    if(this.signedIn(space, state, signer).isEmpty())
                    {
                        continue;
                    }

                    head = state.getHead();
                    owned = this.self().equals(state.getOwner());
                }
                catch(RuntimeException e)
                {
                    // Revoking a stolen device waits for no origin, so the head seen last stands
                }
            }

            if(head != null)
            {
                heads.add(new NamedHead(SpaceCryptography.logHead(space, head.seq(), head.hash()), owned));
            }
        }

        return heads;
    }

    /**
     * Lists what one of the account's sessions entered in the logs of the account's spaces, so the user can check and undo
     * what a thief did with a stolen device. Spaces whose origin does not answer are left out.
     *
     * @param signer The session's signing key.
     * @param since The earliest signed time (ms).
     * @return The entries, space by space.
     */
    public List<SpaceEntryInterface> entriesSignedBy(TypedKey signer, long since)
    {
        List<SpaceEntryInterface> signed = new ArrayList<>();
        for(A space : this.knownSpaces())
        {
            try
            {
                this.signedIn(space, this.verifiedState(space), signer).stream().filter(entry -> entry.time() >= since).forEach(signed::add);
            }
            catch(RuntimeException e)
            {
                // An origin that does not answer hides only its own space
            }
        }

        return signed;
    }

    /**
     * Returns the verified state associated with the specified space, resolving to
     * the private state when the space is private and to the public state otherwise.
     *
     * @param space the space whose state is to be resolved
     * @return the verified state for the specified space
     */
    private SpaceState<?, ?, ?> verifiedState(A space)
    {
        return space.isPrivate() ? this.privateState(space) : this.publicState(space);
    }

    /**
     * Retrieves log entries for the specified space that were signed by the given signer
     * and whose sequence number is less than or equal to the sequence number of the
     * provided state.
     *
     * @param space the space whose log entries are inspected
     * @param state the state that defines the maximum sequence number to include
     * @param signer the key identifying the signer whose entries are returned
     * @return the list of matching space entries signed by the specified signer
     */
    private List<? extends SpaceEntryInterface> signedIn(A space, SpaceState<?, ?, ?> state, TypedKey signer)
    {
        List<? extends SpaceEntryInterface> log = space.isPrivate() ? this.replayOf(space).getLog() : this.publicLogAfter(space, -1);
        return log.stream().filter(entry -> entry.seq() <= state.getSeq() && signer.equals(entry.signer())).toList();
    }

    /**
     * The hashes of a public space's log as this client was served it, by seq.
     */
    private static final class PublicHeads
    {
        private final List<byte[]> hashes = new ArrayList<>();
        private long read;
    }

    /**
     * Returns the hashes of a public space's log, reading what is new of it. The chain between the entries is checked. Who signed
     * them is not, since the hashes only tell whether two readers were served the same log.
     *
     * @param space The space.
     * @param seq The seq asked for, which is read when it is not known yet.
     * @param fresh How old what is known may be, in milliseconds.
     */
    private PublicHeads headsOf(A space, long seq, long fresh)
    {
        PublicHeads heads = this.publicHeads.computeIfAbsent(space.toString(), key -> new PublicHeads());
        synchronized(heads)
        {
            long now = System.currentTimeMillis();
            if(seq >= heads.hashes.size() || now - heads.read > fresh)
            {
                for(SpaceEntryInterface entry : this.publicLogAfter(space, heads.hashes.size() - 1L))
                {
                    if(entry.seq() != heads.hashes.size() || !Arrays.equals(entry.prev(), heads.hashes.isEmpty() ? new byte[0] : heads.hashes.getLast()))
                    {
                        break;
                    }

                    heads.hashes.add(entry.hash());
                }

                heads.read = now;
            }

            return heads;
        }
    }

    /**
     * Hands content to a public space's origin, naming how far this client read the log. An origin that does not hold that head
     * was read before it lost part of its log, so the log is read again once.
     *
     * @param space The space.
     * @param send Signs and sends with the head given.
     * @return What it returned.
     */
    protected <T> T sendWithHead(A space, Function<SpaceLogHead, T> send)
    {
        try
        {
            return send.apply(this.publicHead(space));
        }
        catch(SocialboxException e)
        {
            if(e.getError() != StandardError.CONFLICT)
            {
                throw e;
            }

            this.publicHeads.remove(space.toString());
            return send.apply(this.publicHead(space));
        }
    }

    private SpaceLogHead publicHead(A space)
    {
        PublicHeads heads = this.headsOf(space, 0, HEAD_FRESHNESS);
        synchronized(heads)
        {
            return heads.hashes.isEmpty() ? SpaceLogHead.EMPTY : new SpaceLogHead(heads.hashes.size() - 1L, heads.hashes.getLast());
        }
    }

    /**
     * Weighs the log head the author of a public item named against the log this client is served. The origin takes no item whose
     * head its log does not hold, so a disagreement shows that it serves two logs.
     *
     * @param space The space.
     * @param status What is known of the author, may be null.
     * @param head The head, null if the content names none.
     * @return The status, null for content without a head.
     */
    protected AuthorStatus witnessed(A space, AuthorStatus status, SpaceLogHead head)
    {
        if(status == null || head == null || !head.isWellFormed())
        {
            return null;
        }

        if(!status.isProven() || head.position() < 0)
        {
            return status;
        }

        PublicHeads heads;
        try
        {
            heads = this.headsOf(space, head.position(), Long.MAX_VALUE);
        }
        catch(TransportException e)
        {
            return status;
        }

        synchronized(heads)
        {
            if(head.position() < heads.hashes.size() && head.is(head.position(), heads.hashes.get((int) head.position())))
            {
                return status;
            }
        }

        this.forked.add(space.toString());
        return AuthorStatus.WITNESS_INVALID;
    }

    /**
     * Returns whether what members signed shows that the space's origin serves two different logs. The app tells the user, because
     * bans, roles and settings may differ between the two.
     *
     * @param space The space.
     * @return True if it is forked, as far as this client read it.
     */
    public boolean isForked(A space)
    {
        if(!space.isPrivate())
        {
            return this.forked.contains(space.toString());
        }

        synchronized(this.privateSession(space))
        {
            AbstractSpaceReplay<?, ?, ?> replay = this.replayOf(space);
            return replay != null && replay.isForked();
        }
    }

    /**
     * Determines whether the specified signer was part of a valid session for the
     * given author at the specified time, using the provided standings and trusted
     * key resolution for the author's domain.
     *
     * @param standings the standings used to verify session membership
     * @param author the peer address of the session author
     * @param signer the typed key of the signer to verify
     * @param time the time at which the session validity is checked
     * @return true if the signer was in a valid session for the author at the specified time, otherwise false
     */
    private boolean wasSession(List<Standing> standings, PeerAddress author, TypedKey signer, long time)
    {
        return AccountVerifier.wasSession(standings, author, signer, time, standing -> this.client.getResolver().wasTrustedKey(author.domain(), standing.hostKey(), standing.issued()));
    }

    /**
     * Returns this session's standing to go beside a message, item or vote of a private space. It is due once every few
     * minutes, since a key counts as active between two of its standings.
     *
     * @param space The space.
     * @return The standing, null if none is due or the server gives none right now.
     */
    protected Standing dueStanding(SpaceAddressInterface space)
    {
        // The client holds one for a few minutes, so the space has it already while it is the same one
        Standing standing = this.client.getOwnStanding();
        return standing == null || standing == this.attested.put(space.toString(), standing) ? null : standing;
    }

    /**
     * Returns this account's scoped pass to go beside its standing in a private space, so the members can send it new keys,
     * invitations and alerts while it is hidden from them.
     *
     * @param space The private space.
     * @param standing The standing it goes beside, null for none.
     * @return The pass, null without a standing or if none can be made right now.
     */
    protected ReachPass passBeside(A space, Standing standing)
    {
        try
        {
            return standing == null ? null : this.client.contacts().spacePass(space);
        }
        catch(SocialboxException e)
        {
            // The next standing brings one
            return null;
        }
    }

    /**
     * Returns the scoped pass a member put in a private space.
     *
     * @param space The private space.
     * @param account The member.
     * @return The pass, null if the space holds none that works for it.
     */
    protected ReachPass passTo(A space, PeerAddress account)
    {
        synchronized(this.privateSession(space))
        {
            AbstractSpaceReplay<?, ?, ?> replay = this.replayOf(space);
            ReachPass pass = replay == null ? null : replay.passOf(account);
            return pass != null && pass.isForSpace() ? pass : null;
        }
    }

    /**
     * Returns the members of a private space whose accounts are gone, so an administrator can remove them. A rekey passes them
     * over either way. A space whose owner is gone keeps working and cannot be handed on, since only the owner does that.
     *
     * @param space The space.
     * @return The accounts, among those whose servers answer and which this client saw before or the space holds a standing of.
     */
    public List<PeerAddress> listGoneMembers(A space)
    {
        SpaceStateInterface state = this.privateGovernanceOf(space);
        Set<PeerAddress> members = new LinkedHashSet<>(state.getAdmins().keySet());
        members.addAll(state.getMembers());
        if(state.getOwner() != null)
        {
            members.add(state.getOwner());
        }

        members.remove(this.self());
        Map<PeerAddress, List<Standing>> standings = new HashMap<>();
        synchronized(this.privateSession(space))
        {
            AbstractSpaceReplay<?, ?, ?> replay = this.replayOf(space);
            members.forEach(member -> standings.put(member, replay.standingsAbout(member)));
        }

        return members.stream().filter(member -> this.unlessUnreachable(member, () -> this.isGoneMember(member, standings.get(member)) ? AuthorStatus.DELETED : null) ==
                AuthorStatus.DELETED).toList();
    }

    /**
     * Returns whether a member's account is gone, asking its server with what this client knows of it, or else with a key a
     * standing shows to be a session of it. Without either, a hidden account answers as one that is gone.
     */
    private boolean isGoneMember(PeerAddress member, List<Standing> standings)
    {
        if(this.client.contacts().knownHead(member) != null)
        {
            return this.client.contacts().isDeleted(member);
        }

        return standings.stream().filter(standing -> this.wasSession(List.of(standing), member, standing.sessionKey(), standing.issued())).findFirst()
                .filter(standing -> this.client.contacts().goneBefore(member, standing.sessionKey()) == Long.MAX_VALUE).isPresent();
    }

    /**
     * Pins the head of a private space's log this client just checked, on every device. Later reads then need the authors up to it no
     * more, so one of them being gone or its server being down keeps nobody out. A read writes this at most once an hour.
     *
     * @param space The space.
     * @param pin The head pinned so far, null if the space is not followed.
     * @param head The head this client checked.
     */
    protected void movePin(A space, AccountLogHead pin, AccountLogHead head)
    {
        long now = System.currentTimeMillis();
        Long moved = this.pinned.get(space.toString());
        if(pin == null || head.seq() <= pin.seq() || (moved != null && now - moved < PIN_INTERVAL))
        {
            return;
        }

        this.pinned.put(space.toString(), now);
        try
        {
            this.client.sync().update(this.subscriptions, space.toString(), current ->
            {
                // Another device may have left the space or pinned a later head meanwhile
                S stored = current == null ? null : Codec.decode(Encoding.MSGPACK, current, this.subscriptionType);
                return stored == null || (stored.logHead() != null && stored.logHead().seq() >= head.seq()) ? current :
                        Codec.encode(Encoding.MSGPACK, stored.withKeys(head, stored.secrets(), stored.ownerSecret()));
            });
        }
        catch(SocialboxException e)
        {
            // Only later reads miss it, and the next one in an hour tries again
        }
    }

    /**
     * Requires a private space's replayed log to hold the head this account pinned.
     *
     * @param replay The replay.
     * @param pin The pinned head, may be null.
     * @param seq The seq the log reaches.
     * @throws VerificationException With SPACE_LOG_INVALID if it is shorter, or differs where entries of gone authors were
     *                               taken unchecked.
     * @throws TransportException If the log holds entries of an author whose server does not answer, and the pin does not
     *                            show them to be the ones this account saw.
     */
    protected static void requirePinned(AbstractSpaceReplay<?, ?, ?> replay, AccountLogHead pin, long seq)
    {
        boolean differs = pin != null && (seq < pin.seq() || (replay.usedPinnedFallback() && !Arrays.equals(replay.getHash(pin.seq()), pin.hash())));
        TransportException unreachable = differs ? replay.takeUnreachable() : null;
        if(unreachable != null)
        {
            throw unreachable;
        }

        if(pin != null && seq < pin.seq())
        {
            throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "The space's log is shorter than the one this account saw");
        }

        if(differs)
        {
            throw new VerificationException(VerificationException.Reason.SPACE_LOG_INVALID, "The space's log differs from the one this account saw");
        }
    }

    /**
     * Returns the subscription of a space.
     *
     * @param space The space.
     * @return The subscription, null if not followed or if the space went with a domain that started over.
     */
    protected S getSubscription(A space)
    {
        S subscription = this.getStored(space);
        return subscription == null || this.isGone(subscription) ? null : subscription;
    }

    /**
     * Returns whether a followed space was at its domain before the domain's server started over. One of the same name
     * there now is another space.
     */
    private boolean isGone(S subscription)
    {
        return subscription.added() < this.client.startedOver(subscription.space().domain());
    }

    /**
     * Drops what this client holds open of a domain's spaces, since the domain's server started over.
     *
     * @param domain The domain.
     */
    public void startOver(String domain)
    {
        for(String space : List.copyOf(this.privateSessions.keySet()))
        {
            if(space.endsWith("@" + domain))
            {
                this.close(space);
            }
        }
    }

    /**
     * Closes and removes the private session associated with the specified space,
     * and clears any replay state tracked for that space.
     *
     * @param space the space whose session and replay state should be closed and removed
     */
    private void close(String space)
    {
        PrivateSpaceSession<R> session = this.privateSessions.remove(space);
        synchronized(this.replays)
        {
            this.replays.remove(space);
        }

        if(session != null)
        {
            session.close();
        }
    }

    /**
     * Retrieves the stored subscription value associated with the specified space.
     *
     * @param space the space whose stored subscription value is to be retrieved
     * @return the decoded stored subscription value, or {@code null} if no value is stored
     */
    private S getStored(A space)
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
            return Codec.encode(Encoding.MSGPACK, stored == null || this.isGone(stored) ? subscription : mergeSubscriptions(stored, subscription, dropOwner));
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
        return this.storedSubscriptions().stream().filter(subscription -> !this.isGone(subscription)).toList();
    }

    /**
     * Lists the spaces that went with a domain whose server started over. Nothing is fetched for them any more, and what
     * the account's local history holds of them stays readable with these subscriptions until a new space of the same name is
     * followed.
     *
     * @return The subscriptions.
     */
    public List<S> listGoneSubscriptions()
    {
        return this.storedSubscriptions().stream().filter(this::isGone).toList();
    }

    /**
     * Retrieves all stored subscriptions and decodes them into subscription instances.
     *
     * @return the list of decoded stored subscriptions
     */
    private List<S> storedSubscriptions()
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
        this.close(space.toString());
        if(space.isPrivate())
        {
            this.client.contacts().revokeSpacePass(space);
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

        this.client.inbox().send(new MailDraft(type, List.of(member), null, null, null, note, content, null, null, null, null, null));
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
     * Returns the replay of a private space this client read. The caller holds the space session's lock.
     *
     * @param space The private space.
     * @return The replay.
     */
    protected abstract AbstractSpaceReplay<?, ?, ?> replayOf(A space);

    /**
     * Appends a governance entry to a private space's log.
     *
     * @param space The private space.
     * @param type The entry type's constant name, such as {@code INVITE}.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param until When a ban or mute ends (ms), 0 for never.
     * @param secret A secret for the target, sealed to it beside the entry, null for none.
     * @return The state afterwards.
     */
    protected abstract SpaceState<?, ?, ?> appendGovernance(A space, String type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions,
                                                           long until, byte[] secret);

    /**
     * Appends governance information to the specified space.
     *
     * @param space The space to which governance details should be appended.
     * @param type The type of governance to append.
     * @param target The target peer address associated with the governance.
     * @param role The role to assign within the governance.
     * @param permissions The list of permissions granted within the space.
     * @param until The expiration timestamp for the governance, in milliseconds since epoch.
     * @return An updated {@code SpaceState} object reflecting the appended governance details.
     */
    private SpaceState<?, ?, ?> appendGovernance(A space, String type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long until)
    {
        return this.appendGovernance(space, type, target, role, permissions, until, null);
    }

    /**
     * Makes the record with the {@code rekey} entry of a private space, which is stored in the same step as the rekey.
     *
     * @param space The private space.
     * @param state Its state.
     * @param epochKeys The commitment to the keys of the epoch it starts.
     * @return The record.
     */
    protected abstract R rekeyRecord(A space, SpaceState<?, ?, ?> state, byte[] epochKeys);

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
     * invited the same way, or a member that asks for the keys it lacks, sends the current keys again. A new invitation needs a free place under the origin's member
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
        if((same && before.roleOf(account) == SpaceRole.VISITOR) || (!admin && before.roleOf(account) != SpaceRole.VISITOR))
        {
            requireDelivered(this.sendSecrets(space, account, before), account);
            return;
        }

        long max = ProtocolConstant.MAX_PRIVATE_MEMBERS.getValue();
        if(pending == null && before.size() + before.getInvited().size() >= max)
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, String.format("The space has %d members and %d pending invitations of the %d " +
                    "allowed; withdraw an invitation to make room", before.size(), before.getInvited().size(), max));
        }

        SpaceState<?, ?, ?> state = this.appendGovernance(space, "INVITE", account, admin ? SpaceRole.ADMIN : null, admin ? permissions : null, 0);
        SendResult sent;
        try
        {
            sent = this.sendSecrets(space, account, state);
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
     * Sends a private space's current secrets to an account with an invitation. The administrator
     * secret goes only to the owner and to those who manage members (or are invited to).
     *
     * @param space The private space.
     * @param account The recipient.
     * @param state The space's state.
     * @return The send's result.
     */
    protected SendResult sendSecrets(A space, PeerAddress account, SpaceState<?, ?, ?> state)
    {
        ReachPass pass = this.passTo(space, account);
        this.requireCurrentHolder(space, state, account);
        PrivateSpaceSession<R> session = this.privateSession(space);
        SpaceInvitation invitation = state.getInvitation(account);
        boolean invitedAdmin = invitation != null && invitation.isAdmin() && state.roleOf(account) == SpaceRole.VISITOR;
        SpaceRole role = state.roleOf(account);
        SpaceRole offered = invitedAdmin ? SpaceRole.ADMIN : role == SpaceRole.VISITOR ? SpaceRole.MEMBER : role;
        SpaceSecrets held = session.current();
        List<SpaceSecrets> secrets = List.of(managesMembers(state, account) && held.admin() != null ? held : new SpaceSecrets(held.epoch(), held.member(), null));
        Object invite = this.invite(space, session.getNonce(), secrets, session.getClient().getServer().information().keys(), state.getHead(), offered,
                null, invitedAdmin ? List.copyOf(invitation.permissions()) : null);
        String title = state.getSettings() == null ? null : state.getSettings().title();
        return this.client.inbox().send(new MailDraft(this.inviteType(), List.of(account), null, null, title, null, Codec.toMap(invite), null, null, null,
                space.alertThread(), null).withPasses(pass == null ? null : List.of(new SharedPass(account, pass))));
    }

    /**
     * Refuses to send a space's secrets to an address whose standing in the space was given to an earlier account
     * (core section 5.2). The log names addresses, and a freed address may belong to a stranger now. When the
     * account cannot be checked, nothing is sent, because a secret once sent cannot be taken back.
     *
     * @param space The space.
     * @param state The space's state.
     * @param account The recipient.
     * @throws SocialboxException With FORBIDDEN if the address belongs to another account now, or cannot be checked.
     */
    private void requireCurrentHolder(A space, SpaceState<?, ?, ?> state, PeerAddress account)
    {
        this.client.contacts().lend(account, this.passTo(space, account));
        Long since = state.getSince(account);
        if(since == null)
        {
            return;
        }

        long genesis;
        try
        {
            genesis = this.client.contacts().resolve(account).getGenesisTime();
        }
        catch(RuntimeException e)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Could not check that " + account + " is the account the space names", e);
        }

        if(genesis > since + ProtocolConstant.MAX_CLOCK_SKEW.getValue())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, account + " belongs to another account than the one the space names");
        }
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
        boolean gains = !held && role == SpaceRole.ADMIN && permissions != null && permissions.contains(SpacePermission.MEMBERS);
        SpaceState<?, ?, ?> state = this.appendGovernance(space, "ROLE", account, role, permissions, 0, gains ? this.privateSession(space).current().admin() : null);
        if(held && !SpaceRoles.has(state, account, SpacePermission.MEMBERS))
        {
            this.rekeyPrivate(space, null);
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

        SpaceState<?, ?, ?> state = this.appendGovernance(space, "TRANSFER", account, null, null, 0, ownerSecret);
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
     * Moves a private space to new keys. Every remaining member, every account still invited and this account's other devices
     * find the secrets of the next epoch in a key slot at the origin, which cannot tell whose is whose.
     *
     * @param space The private space.
     * @param removed The account that must not get the new keys, null if none.
     * @return The accounts that got no slot, because they are gone or could not be checked. They ask for the keys with a request,
     *         which {@link #invitePrivate} answers.
     */
    @SuppressWarnings("unchecked")
    public List<PeerAddress> rekeyPrivate(A space, PeerAddress removed)
    {
        PrivateSpaceSession<R> session = this.privateSession(space);
        for(int attempt = 1; ; attempt++)
        {
            this.privateState(space);
            // Read again after the position, so nothing the state lacks lies before it
            long seen = session.getPosition();
            SpaceState<?, ?, ?> state = this.privateState(space);
            SpaceSecrets held = session.current();
            SpaceSecrets next = new SpaceSecrets(held.epoch() + 1, SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret());
            List<PeerAddress> missed = new ArrayList<>();
            List<SpaceKeySlot> slots = this.slotsOf(space, session.getNonce(), state, held, next, removed, missed);
            try
            {
                session.rekey(next, slots, this.rekeyRecord(space, state, SpaceCryptography.epochKeys(space.spaceType(), session.getNonce(), next)),
                        this.keepsHistory(state), seen);
            }
            catch(SocialboxException e)
            {
                if(e.getError() == StandardError.CONFLICT && attempt < REKEY_ATTEMPTS)
                {
                    continue;
                }

                throw e;
            }

            this.putSubscription((S) this.getSubscription(space).withKeys(this.privateState(space).getHead(), session.getSecrets(), session.getOwnerSecret()));
            return missed;
        }
    }

    /**
     * Makes the key slots of a rekey, one for each account that is to have the secrets, and enough others that nobody can open to
     * hide how many are real. An account that is gone or cannot be checked is passed over and keeps the keys from nobody else.
     *
     * @param space The private space.
     * @param nonce Its nonce.
     * @param state Its state.
     * @param held The secrets of the epoch it moves on from.
     * @param next The secrets of the next epoch.
     * @param removed The account that gets no slot, null if none.
     * @param missed Collects the accounts passed over.
     * @return The slots, in random order.
     */
    private List<SpaceKeySlot> slotsOf(A space, byte[] nonce, SpaceState<?, ?, ?> state, SpaceSecrets held, SpaceSecrets next, PeerAddress removed, List<PeerAddress> missed)
    {
        Set<PeerAddress> accounts = new HashSet<>();
        accounts.add(state.getOwner());
        accounts.addAll(state.getAdmins().keySet());
        accounts.addAll(state.getMembers());
        accounts.addAll(state.getInvited());
        accounts.remove(removed);
        accounts.remove(null);
        List<SpaceKeySlot> slots = new ArrayList<>();
        for(PeerAddress account : accounts)
        {
            try
            {
                if(!account.equals(this.self()))
                {
                    this.requireCurrentHolder(space, state, account);
                }

                Generation generation = this.newestGeneration(account);
                byte[] tag = SpaceCryptography.slotTag(space.spaceType(), nonce, next.epoch(), held.member(), account, generation.number());
                slots.add(SpaceCryptography.sealSlot(space, tag, account, generation.encryptionKey(), managesMembers(state, account) ? next :
                        new SpaceSecrets(next.epoch(), next.member(), null)));
            }
            catch(SocialboxException | CryptographyException | VerificationException e)
            {
                missed.add(account);
            }
        }

        int size = MIN_SLOTS;
        while(size < slots.size())
        {
            size *= 2;
        }

        TypedKey nobody = Cryptography.generateKeyExchangeKeyPair().publicKey();
        while(slots.size() < size)
        {
            slots.add(SpaceCryptography.sealSlot(space, Cryptography.randomBytes(SpaceKeySlot.TAG_LENGTH), this.self(), nobody, new SpaceSecrets(next.epoch(),
                    SpaceCryptography.generateSecret(), null)));
        }

        Collections.shuffle(slots, new SecureRandom());
        return slots;
    }

    /**
     * Returns whether an account holds the administrator secret, as the owner, as an administrator who manages members or as
     * one invited to.
     */
    private static boolean managesMembers(SpaceState<?, ?, ?> state, PeerAddress account)
    {
        SpaceInvitation invitation = state.getInvitation(account);
        return account.equals(state.getOwner()) || SpaceRoles.has(state, account, SpacePermission.MEMBERS) || (invitation != null && invitation.isAdmin() &&
                state.roleOf(account) == SpaceRole.VISITOR && invitation.permissions().contains(SpacePermission.MEMBERS));
    }

    /**
     * Returns the newest generation of an account's encryption key.
     */
    private Generation newestGeneration(PeerAddress account)
    {
        return account.equals(this.self()) ? this.client.resolveOwnState().getCurrentGeneration() : this.client.contacts().resolve(account).getCurrentGeneration();
    }

    /**
     * Seals a secret to the account a log entry gives a role or the space to, to be put beside the entry.
     *
     * @param space The private space.
     * @param state Its state.
     * @param epoch The epoch of the record.
     * @param recordUuid The record.
     * @param account The account.
     * @param secret The secret, null for none.
     * @return The sealed secret, null for none.
     */
    protected SealedKey sealBeside(A space, SpaceState<?, ?, ?> state, long epoch, UUID recordUuid, PeerAddress account, byte[] secret)
    {
        if(secret == null)
        {
            return null;
        }

        this.requireCurrentHolder(space, state, account);
        return SpaceCryptography.sealBeside(space, epoch, recordUuid, account, this.newestGeneration(account).encryptionKey(), secret);
    }

    /**
     * Keeps what this account was given in the space once its log was replayed. Secrets of key slots stay only when the log names
     * their keys. A new administrator who manages members takes the administrator secret beside its entry, and a new
     * owner takes the owner secret and replaces the owner key, so the previous owner's secret stops working.
     *
     * @param space The private space.
     * @param session Its session.
     * @param state The state just replayed.
     */
    @SuppressWarnings("unchecked")
    protected void settle(A space, PrivateSpaceSession<R> session, SpaceState<?, ?, ?> state)
    {
        boolean changed = session.prove(state::getEpochKeys);
        S subscription = this.getSubscription(space);
        if(session.getOwnerSecret() == null && subscription != null && subscription.ownerSecret() != null && this.self().equals(state.getOwner()))
        {
            // Another device of this account took the space over
            session.adoptOwnerSecret(subscription.ownerSecret());
        }

        if(!session.getGiven().isEmpty())
        {
            SpaceSecrets held = session.current();
            if(held.admin() == null && managesMembers(state, this.self()))
            {
                for(PrivateSpaceSession.Given given : session.getGiven())
                {
                    SpaceSecrets full = new SpaceSecrets(held.epoch(), held.member(), given.secret());
                    if(given.epoch() == held.epoch() && SpaceCryptography.matches(space.spaceType(), session.getNonce(), full, state.getEpochKeys(held.epoch())))
                    {
                        session.addSecrets(full);
                        changed = true;
                        break;
                    }
                }
            }

            if(session.getOwnerSecret() == null && this.self().equals(state.getOwner()) && !session.isOffline())
            {
                try
                {
                    session.setOwnerKey(session.getGiven().getLast().secret(), SpaceCryptography.generateSecret());
                    changed = true;
                }
                catch(SocialboxException e)
                {
                    // Another device of this account replaced it already, or the origin is out of reach. The next read tries again
                }
            }
        }

        if(changed && subscription != null)
        {
            this.putSubscription((S) subscription.withKeys(subscription.logHead(), session.getSecrets(), session.getOwnerSecret()));
        }
    }

    /**
     * Appends content to a private space. When the space moved to new keys since it was last read, it is read again, so the content
     * is only ever sealed under keys its log names.
     *
     * @param space The private space.
     * @param record The record.
     */
    protected void putContent(A space, R record)
    {
        PrivateSpaceSession<R> session = this.privateSession(space);
        try
        {
            session.put(List.of(record));
        }
        catch(SocialboxException e)
        {
            if(e.getError() != StandardError.ACCESS_INVALID && e.getError() != StandardError.CONFLICT)
            {
                throw e;
            }

            this.privateState(space);
            session.put(List.of(record));
        }
    }

    /**
     * Moves the private spaces this account manages the members of to new keys once their keys are 14 days old, so a copied
     * key does not follow a space whose members never change. A new owner who was a plain member does it at once, as it holds no
     * administrator secret to give on. If two administrators do it at once, the origin takes one and the other gets its keys.
     * {@link SocialboxClient#maintainSessions()} calls it.
     */
    public void rekeyOldSpaces()
    {
        for(S subscription : this.listSubscriptions())
        {
            A space = (A) subscription.space();
            if(!space.isPrivate())
            {
                continue;
            }

            try
            {
                SpaceState<?, ?, ?> state = this.privateState(space);
                PrivateSpaceSession<R> session = this.privateSession(space);
                if(SpaceRoles.has(state, this.self(), SpacePermission.MEMBERS) && (System.currentTimeMillis() - state.getRekeyed() > EPOCH_LIFETIME ||
                        (session.getOwnerSecret() != null && session.current().admin() == null)))
                {
                    this.rekeyPrivate(space, null);
                }
            }
            catch(SocialboxException | CryptographyException | VerificationException e)
            {
                // Out of reach, or another administrator was first; the next maintenance tries again
            }
        }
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
     * @param invite The invitation.
     * @param answer The answer this account's devices recorded, may be null.
     * @return The status.
     */
    protected InvitationStatus privateInvitationStatus(A space, SpaceInviteInterface invite, String answer)
    {
        S subscription = this.getSubscription(space);
        if(subscription != null)
        {
            if(answer == null && subscription.secrets() != null && invite.secrets() != null && invite.secrets().stream().anyMatch(offered ->
                    subscription.secrets().stream().allMatch(held -> held.epoch() < offered.epoch())))
            {
                // A member without a key slot asked for the keys, and cannot read the space before it takes them
                return InvitationStatus.PENDING;
            }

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

    private record GoneSigner(List<Standing> standings, long before, long asked)
    {
    }
}
