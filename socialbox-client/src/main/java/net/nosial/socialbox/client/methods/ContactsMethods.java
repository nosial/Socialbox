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

import net.nosial.socialbox.files.archive.ArchiveRecord;
import net.nosial.socialbox.objects.portable.AuthorProof;
import net.nosial.socialbox.client.classes.LocalHistory;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.classes.RelationshipLog;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.classes.PeerCache;
import net.nosial.socialbox.client.objects.contacts.BlockedPeer;
import net.nosial.socialbox.client.objects.contacts.ContactGroup;
import net.nosial.socialbox.client.objects.contacts.Relationship;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.contacts.ContactTrust;
import net.nosial.socialbox.enums.contacts.GrantStatus;
import net.nosial.socialbox.enums.contacts.RelationshipEntryType;
import net.nosial.socialbox.enums.contacts.ReachPassType;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.files.SocialboxFileFormat;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.classes.AccountVerifier;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.accounts.AccountPins;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.objects.contacts.Contact;
import net.nosial.socialbox.objects.contacts.ContactRequest;
import net.nosial.socialbox.objects.contacts.GrantCheck;
import net.nosial.socialbox.objects.contacts.RelationshipEntry;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.objects.contacts.RelationshipPage;
import net.nosial.socialbox.objects.contacts.ContactLink;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.shareables.ContactCard;

import java.util.Comparator;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.ArrayList;
import java.util.Objects;
import java.util.UUID;
import java.util.Arrays;
import java.util.stream.Stream;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ContactsMethods extends AbstractMethods
{
    private static final long SIGNERS_TTL = 5_000;
    private static final int MAX_CACHED_SIGNERS = 1_024;
    private static final long PASS_REISSUE_INTERVAL = 24L * 3600 * 1000;
    private final Map<PeerAddress, CachedSigners> signers = new ConcurrentHashMap<>();
    private final Map<PeerAddress, ReachPass> lent = new ConcurrentHashMap<>();
    public static final String COLLECTION = FunctionSet.CORE.collection("contacts");
    public static final String BLOCKS = FunctionSet.CORE.collection("blocks");
    public static final String GRANTS = FunctionSet.CORE.collection("grants");
    public static final String ISSUED = FunctionSet.CORE.collection("issued");
    // Link passes this account was given, by the address they reach, and the contact links it made, by pass
    public static final String PASSES = FunctionSet.CORE.collection("passes");
    public static final String LINKS = FunctionSet.CORE.collection("links");
    public static final String SPACE_PASSES = FunctionSet.CORE.collection("space_passes");
    private static final int MAX_LENT = 10_000;
    public static final String RELATIONSHIPS = FunctionSet.CORE.collection("relationships");
    public static final String GROUPS = FunctionSet.CORE.collection("contact_groups");
    public static final String PIN_BLOCKS = "blocks";
    public static final String PIN_REVOCATIONS = "revocations";
    public static final String BLOCK_SALT = "block_salt";
    public static final String REACH_KEY = "reach_key";
    private static final long UNREACHABLE_RETRY = 30_000L;
    private static final long STATE_TTL = 60_000L;
    public static final long CHECK_INTERVAL = 600_000L;
    private static final int CACHE_SIZE = 25_000;

    private final PeerCache peers;
    private final Object relationshipLock = new Object();
    private volatile RelationshipLog blockLog;
    private volatile RelationshipLog revocationLog;
    private volatile byte[] blockSalt;
    private final RelationshipLog[] tips = new RelationshipLog[2];
    private final long[] checked = new long[2];
    private volatile VerificationException relationshipsProblem;
    private final AtomicBoolean checking = new AtomicBoolean();
    private final Object keptLock = new Object();
    private final Map<String, Long> unreachable = new ConcurrentHashMap<>();

    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public ContactsMethods(SocialboxClient client)
    {
        super(client);
        this.peers = new PeerCache(CACHE_SIZE, STATE_TTL);
    }

    /**
     * Returns a contact.
     *
     * @param address The peer.
     * @return The contact, null if none.
     */
    public Contact get(PeerAddress address)
    {
        if(this.client.getAddress() == null || this.client.getAddress().isHost())
        {
            return null;
        }

        byte[] value = this.client.sync().get(COLLECTION, address.toString());
        return value == null ? null : Codec.decode(Encoding.MSGPACK, value, Contact.class);
    }

    /**
     * Lists every contact.
     *
     * @return The contacts, by address.
     */
    public List<Contact> list()
    {
        List<Contact> contacts = new ArrayList<>();
        this.client.sync().getAll(COLLECTION).values().forEach(value -> contacts.add(Codec.decode(Encoding.MSGPACK, value, Contact.class)));
        return contacts;
    }

    /**
     * Writes a contact.
     *
     * @param contact The contact.
     */
    public void put(Contact contact)
    {
        this.client.sync().put(COLLECTION, contact.address().toString(), Codec.encode(Encoding.MSGPACK, contact));
    }

    /**
     * Changes a contact from its current value, so a change another device made meanwhile (a trust, a name, a newer
     * pin) is kept (refetch, merge and retry).
     *
     * @param address The contact's address.
     * @param change Computes the new contact from the current one (null if none), returning null to leave it absent.
     * @return The contact written, null if none.
     */
    private Contact change(PeerAddress address, UnaryOperator<Contact> change)
    {
        byte[] written = this.client.sync().update(COLLECTION, address.toString(), current ->
        {
            Contact next = change.apply(current == null ? null : Codec.decode(Encoding.MSGPACK, current, Contact.class));
            return next == null ? null : Codec.encode(Encoding.MSGPACK, next);
        });
        return written == null ? null : Codec.decode(Encoding.MSGPACK, written, Contact.class);
    }

    /**
     * Blocks an account, contact or stranger, on every device. The account's server is handed only a tag of the
     * address, signed and chained in the block list, and from then on silently drops what that account sends where it
     * knows the sender (mail from its own accounts, direct chats); every device also drops it on arrival, and keeps the
     * address in the sealed {@code core.blocks} collection. A stranger is not added to the address book; a contact is
     * marked blocked and loses any trust grant. The blocked account is never told, and what it sends is answered as
     * usual.
     *
     * @param address The account.
     */
    public void block(PeerAddress address)
    {
        if(address.equals(this.client.requireAddress()) || address.isHost())
        {
            throw new IllegalArgumentException("Only other accounts can be blocked");
        }

        synchronized(this.relationshipLock)
        {
            this.appendBlock(address, RelationshipEntryType.BLOCK);
            // Written after the list holds the tag, so a device that sees the record always finds the tag
            this.client.sync().put(BLOCKS, address.toString(), Codec.encode(Encoding.MSGPACK, new BlockedPeer(address,
                    RelationshipLog.tag(this.blockSalt, address), System.currentTimeMillis())));
        }

        if(this.get(address) != null)
        {
            this.setTrust(address, ContactTrust.BLOCKED);
        }
        else
        {
            this.revoke(address);
        }
    }

    /**
     * Unblocks an account. Its messages arrive again, and a blocked contact is known again.
     *
     * @param address The account.
     */
    public void unblock(PeerAddress address)
    {
        synchronized(this.relationshipLock)
        {
            // Deleted before the list lifts the tag, so a record never outlives its block
            this.client.sync().delete(BLOCKS, address.toString());
            this.appendBlock(address, RelationshipEntryType.UNBLOCK);
        }

        Contact contact = this.get(address);
        if(contact != null && contact.trust() == ContactTrust.BLOCKED)
        {
            this.setTrust(address, ContactTrust.KNOWN);
        }
    }

    /**
     * Returns whether an account is blocked, either in the sealed block records, as a blocked contact, or by its tag in
     * the verified block list last loaded. Works offline; nothing is asked of the server.
     *
     * @param address The account.
     * @return True if blocked.
     */
    public boolean isBlocked(PeerAddress address)
    {
        if(address == null)
        {
            return false;
        }

        if(this.client.sync().get(BLOCKS, address.toString()) != null)
        {
            return true;
        }

        Contact contact = this.get(address);
        if(contact != null && contact.trust() == ContactTrust.BLOCKED)
        {
            return true;
        }

        RelationshipLog log = this.blockLog;
        byte[] salt = this.blockSalt;
        return log != null && salt != null && log.isBlocked(RelationshipLog.tag(salt, address));
    }

    /**
     * Returns the accounts the user blocked, contacts or not.
     *
     * @return The addresses.
     */
    public List<PeerAddress> blocked()
    {
        Set<PeerAddress> blocked = new LinkedHashSet<>();
        this.client.sync().getAll(BLOCKS).values().forEach(value -> blocked.add(Codec.decode(Encoding.MSGPACK, value, BlockedPeer.class).address()));
        this.list().stream().filter(contact -> contact.trust() == ContactTrust.BLOCKED).forEach(contact -> blocked.add(contact.address()));
        return List.copyOf(blocked);
    }

    /**
     * Loads the account's block list from its server and verifies it. Every entry must follow the one before and be
     * signed by a session of the account's log, the list must reach the head this account's devices pinned (so nothing
     * was cut off), and every sealed block record's tag must be blocked in it (so no block was dropped). The verified
     * head is pinned.
     *
     * @return The verified list.
     * @throws VerificationException With INTEGRITY if the server dropped, changed, reordered or forged an entry.
     */
    public RelationshipLog verifyBlocks()
    {
        synchronized(this.relationshipLock)
        {
            RelationshipLog log = this.loadList(true);
            for(byte[] value : this.client.sync().getAll(BLOCKS).values())
            {
                BlockedPeer peer = Codec.decode(Encoding.MSGPACK, value, BlockedPeer.class);
                if(!log.isBlocked(RelationshipLog.tag(this.blockSalt, peer.address())))
                {
                    throw new VerificationException(VerificationException.Reason.INTEGRITY, "The server's block list lost the block of " + peer.address());
                }
            }

            return log;
        }
    }

    /**
     * Returns the verified head of one of the account's lists, which revoking a session names so that nothing the
     * revoked session signs counts afterwards.
     *
     * @param blockList The block list, or else the grant revocation list.
     * @return The head, null for an empty list.
     * @throws VerificationException With INTEGRITY if the server dropped, changed, reordered or forged an entry.
     */
    public RelationshipHead verifiedHead(boolean blockList)
    {
        synchronized(this.relationshipLock)
        {
            return this.loadList(blockList).getHead();
        }
    }

    /**
     * Loads the account's grant revocation list from its server and verifies it like {@link #verifyBlocks()}. Every
     * grant this account revoked must still be revoked in it.
     *
     * @return The verified list.
     * @throws VerificationException With INTEGRITY if the server dropped, changed, reordered or forged an entry.
     */
    public RelationshipLog verifyRevocations()
    {
        synchronized(this.relationshipLock)
        {
            return this.loadList(false);
        }
    }

    /**
     * Checks both lists the way sync does, from the newest head this account's devices pinned rather than from the
     * start. The server must still serve the pinned entry at its place, and whatever follows must extend it, signed by
     * the account's sessions; the newer head is pinned. A list is checked when its pin moved since the last check
     * (another device appended), when it was never checked by this client, and otherwise at most every
     * {@value #CHECK_INTERVAL} ms, unless forced. A failure is kept for {@link #relationshipsProblem()} and thrown.
     * {@link #verifyBlocks()} still replays the whole block list, which also checks the sealed block records.
     *
     * @param force Whether to check even when nothing is due.
     * @throws VerificationException With INTEGRITY if the server dropped, changed or forged an entry.
     */
    public void checkRelationships(boolean force)
    {
        if(this.client.getAddress() == null || this.client.getIdentityKeyPair() == null || !this.checking.compareAndSet(false, true))
        {
            return;
        }

        try
        {
            for(boolean blockList : new boolean[]{true, false})
            {
                this.checkList(blockList, force);
                this.keepList(blockList);
            }

            this.relationshipsProblem = null;
        }
        catch(VerificationException e)
        {
            this.relationshipsProblem = e;
            throw e;
        }
        finally
        {
            this.checking.set(false);
        }
    }

    /**
     * Returns why the last automatic check of the relationship lists failed ({@link #checkRelationships(boolean)}).
     *
     * @return The failure, null if the last check passed.
     */
    public VerificationException relationshipsProblem()
    {
        return this.relationshipsProblem;
    }

    /**
     * Called by sync after it caught up. It starts {@link #checkRelationships(boolean)} in the background when a check
     * is due, so reads never wait on it. Cheap otherwise, since it compares the pins just pulled with the heads last
     * checked, with no call to the server.
     *
     * @param blocksPin The block list's pin as just pulled, null if none.
     * @param revocationsPin The revocation list's pin as just pulled, null if none.
     */
    public void onSynced(byte[] blocksPin, byte[] revocationsPin)
    {
        if(this.client.getAddress() == null || this.client.getIdentityKeyPair() == null || this.checking.get())
        {
            return;
        }

        boolean due = false;
        byte[][] pins = {blocksPin, revocationsPin};
        for(int index = 0; index < 2 && !due; index++)
        {
            try
            {
                due = this.isDue(index, pins[index] == null ? null : Codec.decode(Encoding.MSGPACK, pins[index], RelationshipHead.class));
            }
            catch(RuntimeException e)
            {
                // A pin that does not decode is checked (and fails) on demand
            }
        }

        if(due)
        {
            Thread.ofVirtual().name("socialbox-relationships").start(() ->
            {
                try
                {
                    this.checkRelationships(false);
                }
                catch(RuntimeException e)
                {
                    // Kept for relationshipsProblem(); a failed call (offline, closed) is tried again on a later sync
                }
            });
        }
    }

    /**
     * Determines whether the specified relationship head is due for processing.
     *
     * @param index the index of the tip and last checked timestamp to evaluate
     * @param pin the relationship head to compare against the current tip
     * @return true if the relationship head is not null and either has a newer sequence than the current tip or the check interval has elapsed; false otherwise
     */
    private boolean isDue(int index, RelationshipHead pin)
    {
        synchronized(this.tips)
        {
            RelationshipLog tip = this.tips[index];
            if(pin != null && (tip == null || pin.seq() > tip.getSeq()))
            {
                return true;
            }

            return pin != null && System.currentTimeMillis() - this.checked[index] >= CHECK_INTERVAL;
        }
    }

    /**
     * Checks and synchronizes the local relationship list state for either blocks or revocations.
     * Uses the pinned relationship head and any cached tip to determine whether an update is due,
     * fetches relationship pages from the current anchor, applies entries to a resumed log, verifies
     * continuity with the existing pin, persists the new head, and updates the cached tip and checked
     * timestamp.
     *
     * @param blockList true to check the block list, false to check the revocation or grant list
     * @param force true to perform the check even if the list is not currently due for refresh
     */
    private void checkList(boolean blockList, boolean force)
    {
        int index = blockList ? 0 : 1;
        byte[] value = this.client.sync().get(RELATIONSHIPS, blockList ? PIN_BLOCKS : PIN_REVOCATIONS);
        RelationshipHead pin = value == null ? null : Codec.decode(Encoding.MSGPACK, value, RelationshipHead.class);
        if(!force && !this.isDue(index, pin))
        {
            return;
        }

        RelationshipLog tip;
        synchronized(this.tips)
        {
            tip = this.tips[index];
        }

        RelationshipHead anchor = tip != null && (pin == null || tip.getSeq() >= pin.seq()) ? tip.getHead() : pin;
        if(anchor == null)
        {
            synchronized(this.tips)
            {
                this.checked[index] = System.currentTimeMillis();
            }

            return;
        }

        AccountState state = this.client.resolveOwnState();
        RelationshipLog log = null;
        long after = anchor.seq() - 1;
        while(true)
        {
            RelationshipPage page = blockList ? this.listBlocks(after, null) : this.listGrants(after, null);
            List<RelationshipEntry> entries = page.entries();
            if(log == null)
            {
                log = RelationshipLog.resume(this.client.requireOrigin(), blockList, state, anchor, entries.isEmpty() ? null : entries.getFirst());
                entries = entries.subList(1, entries.size());
            }

            log.apply(state, entries);
            after = log.getSeq();
            if(!page.more() || page.entries().isEmpty())
            {
                break;
            }
        }

        log.requireExtends(pin != null && pin.seq() >= anchor.seq() ? pin : null);
        this.pinHead(blockList, log.getHead());
        synchronized(this.tips)
        {
            this.tips[index] = log;
            this.checked[index] = System.currentTimeMillis();
        }
    }

    /**
     * Keeps the account's block list or grant revocation list in the local history, so a device that sees a record can
     * verify it against the list. The server is asked for the whole list, which is checked against the pinned head and
     * applied to the local history. The history is used to check a record's signature and time, and to keep the list
     * available offline.
     *
     * @param blockList Whether to keep the block list; the grant revocation list otherwise.
     */
    private void keepList(boolean blockList)
    {
        LocalHistory history = this.client.getHistory();
        if(history == null || !history.isUnlocked())
        {
            return;
        }

        String name = archiveOf(blockList);
        synchronized(this.keptLock)
        {
            List<RelationshipEntry> held = this.keptEntries(blockList);
            RelationshipEntry last = held.isEmpty() ? null : held.getLast();
            AccountState state = this.client.resolveOwnState();
            PeerAddress self = this.client.requireOrigin();
            RelationshipLog log = last != null ? null : blockList ? RelationshipLog.blocks(self) : RelationshipLog.revocations(self);
            long after = last == null ? -1 : last.seq() - 1;

            while(true)
            {
                RelationshipPage page = blockList ? this.listBlocks(after, null) : this.listGrants(after, null);
                List<RelationshipEntry> entries = page.entries();
                if(log == null)
                {
                    if(entries.isEmpty() || entries.getFirst().seq() != last.seq() || !Arrays.equals(entries.getFirst().hash(), last.hash()))
                    {
                        held.forEach(entry -> history.forget(name, String.valueOf(entry.seq())));
                        log = blockList ? RelationshipLog.blocks(self) : RelationshipLog.revocations(self);
                        after = -1;
                        continue;
                    }

                    log = RelationshipLog.resume(self, blockList, state, new RelationshipHead(last.seq(), last.hash(), last.time()), entries.getFirst());
                    entries = entries.subList(1, entries.size());
                }

                for(RelationshipEntry entry : entries)
                {
                    log.apply(state, entry);
                    history.keep(name, String.valueOf(entry.seq()), entry.time(), entry);
                }

                after = log.getSeq();
                if(blockList && page.salt() != null && !Arrays.equals(page.salt(), this.client.sync().get(RELATIONSHIPS, BLOCK_SALT)))
                {
                    this.client.sync().put(RELATIONSHIPS, BLOCK_SALT, page.salt());
                }

                if(!page.more() || page.entries().isEmpty())
                {
                    return;
                }
            }
        }
    }

    /**
     * Returns the entries of one of the account's lists this device kept, from the first one on.
     *
     * @param blockList Whether to return the block list; the grant revocation list otherwise.
     * @return The entries, empty without a local history.
     */
    public List<RelationshipEntry> keptEntries(boolean blockList)
    {
        LocalHistory history = this.client.getHistory();
        String name = archiveOf(blockList);
        List<RelationshipEntry> entries = new ArrayList<>();
        if(history != null && history.isUnlocked() && history.has(name))
        {
            for(ArchiveRecord record : history.archive(name).latest())
            {
                if(!record.deleted())
                {
                    entries.add(record.object(RelationshipEntry.class));
                }
            }

            entries.sort(Comparator.comparingLong(RelationshipEntry::seq));
        }

        return entries;
    }

    private static String archiveOf(boolean blockList)
    {
        return RELATIONSHIPS + (blockList ? ".blocks" : ".revocations");
    }

    /**
     * Hands the server an account just moved to entries of its lists, which take effect as they were signed.
     *
     * @param entries The entries, each list in order, at most 128.
     * @param salt The key the block list's tags are made under, null to leave it.
     */
    public void importRelationships(List<RelationshipEntry> entries, byte[] salt)
    {
        this.call(StandardMethod.RELATIONSHIPS_IMPORT, parameters("entries", entries, "salt", salt), Boolean.class);
    }

    /**
     * Puts every account in the sealed block records on the block list again, for a server that could not be given the list itself.
     */
    public void restoreBlocks()
    {
        RelationshipLog log;
        synchronized(this.relationshipLock)
        {
            log = this.loadList(true);
        }

        for(byte[] value : this.client.sync().getAll(BLOCKS).values())
        {
            PeerAddress address = Codec.decode(Encoding.MSGPACK, value, BlockedPeer.class).address();
            if(!log.isBlocked(RelationshipLog.tag(this.blockSalt, address)))
            {
                this.block(address);
            }
        }
    }

    /**
     * Keeps the account's block salt with what its devices bring to another server. The uuids of the account's files are made
     * under it, so the files are only hosted again where the salt arrived first.
     */
    void keepSalt()
    {
        if(this.client.sync().get(RELATIONSHIPS, BLOCK_SALT) == null)
        {
            this.client.sync().put(RELATIONSHIPS, BLOCK_SALT, this.listBlocks(-1, 1).salt());
        }
    }

    /**
     * Returns the account's own block list after a position, as its server holds it (unverified).
     *
     * @param after The position of the last entry held, -1 for the whole list.
     * @param limit The page size, null for the server's.
     * @return The page.
     */
    public RelationshipPage listBlocks(long after, Integer limit)
    {
        return this.call(StandardMethod.BLOCKS_LIST, parameters("after", after, "limit", limit), RelationshipPage.class);
    }

    /**
     * Appends a signed entry to the account's block list.
     *
     * @param entry The entry.
     * @return The new head.
     */
    public RelationshipHead putBlock(RelationshipEntry entry)
    {
        return this.call(StandardMethod.BLOCKS_PUT, parameters("entry", entry), RelationshipHead.class);
    }

    /**
     * Returns the account's own grant revocation list after a position, as its server holds it (unverified).
     *
     * @param after The position of the last entry held, -1 for the whole list.
     * @param limit The page size, null for the server's.
     * @return The page.
     */
    public RelationshipPage listGrants(long after, Integer limit)
    {
        return this.call(StandardMethod.GRANTS_LIST, parameters("after", after, "limit", limit), RelationshipPage.class);
    }

    /**
     * Appends a signed revocation to the account's grant revocation list.
     *
     * @param entry The revocation.
     * @return The new head.
     */
    public RelationshipHead revokeGrant(RelationshipEntry entry)
    {
        return this.call(StandardMethod.GRANTS_REVOKE, parameters("entry", entry), RelationshipHead.class);
    }

    /**
     * Asks a grantor's server whether a grant still holds, without checking anything locally.
     *
     * @param grant The grant.
     * @return The server's answer.
     */
    public GrantCheck checkRelationship(TrustGrant grant)
    {
        return this.client.forDomain(grant.grantor().domain()).call(StandardMethod.RELATIONSHIPS_CHECK, parameters("grant", grant), GrantCheck.class);
    }

    /**
     * Appends a relationship log entry that updates the blocked state for the specified peer address.
     * If the current log already reflects the requested blocked state, no entry is appended.
     * The operation retries until the entry is successfully appended or the requested state is already present.
     *
     * @param address the peer address whose blocked state is to be updated
     * @param type the relationship entry type to append, indicating whether the address should be blocked or unblocked
     */
    private void appendBlock(PeerAddress address, RelationshipEntryType type)
    {
        for(int attempt = 1; ; attempt++)
        {
            RelationshipLog log = this.loadList(true);
            byte[] tag = RelationshipLog.tag(this.blockSalt, address);
            if(log.isBlocked(tag) == (type == RelationshipEntryType.BLOCK))
            {
                return;
            }

            if(this.append(log, true, RelationshipEntry.create(this.client.requireOrigin(), log.getHead(), type, tag, null, this.signingKeyPair()),
                    attempt))
            {
                return;
            }
        }
    }

    /**
     * Appends the specified relationship entry to the relationship log by applying either a block operation
     * or a grant revocation, then updates the pinned log head when the operation succeeds.
     *
     * If a conflict occurs, the append is reported as unsuccessful so the caller may retry, unless the
     * maximum retry attempt has been reached or the exception is not a conflict.
     *
     * @param log the relationship log to update after the entry operation succeeds
     * @param blockList true to add the entry to the block list, false to revoke the grant for the entry
     * @param entry the relationship entry to append
     * @param attempt the current append attempt count used to limit conflict retries
     * @return true if the entry was appended and the log head was pinned, false if a retryable conflict occurred
     * @throws SocialboxException if the operation fails with a non-conflict error, or if the retry limit is reached
     */
    private boolean append(RelationshipLog log, boolean blockList, RelationshipEntry entry, int attempt)
    {
        try
        {
            if(blockList)
            {
                this.putBlock(entry);
            }
            else
            {
                this.revokeGrant(entry);
            }
        }
        catch(SocialboxException e)
        {
            if(!e.is(StandardError.CONFLICT) || attempt >= 5)
            {
                throw e;
            }

            return false;
        }

        log.apply(this.client.resolveOwnState(), entry);
        this.pinHead(blockList, log.getHead());
        try
        {
            this.keepList(blockList);
        }
        catch(SocialboxException | VerificationException e)
        {
            // The entry is in force; the next check of the lists keeps it
        }

        return true;
    }

    /**
     * Loads and verifies the local relationship log for either blocks or revocations.
     * If no cached log exists, a new log is initialized for the current client address.
     * The method then fetches relationship pages from the server, applies them to the
     * log, verifies integrity constraints, checks that the resulting log extends the
     * pinned local head, updates the cached log and tip state, and pins the new head.
     *
     * @param blockList true to load the block relationship log; false to load the revocation relationship log
     * @return the loaded, verified, and cached relationship log
     * @throws VerificationException if the server provides inconsistent relationship data or changes the block salt
     */
    private RelationshipLog loadList(boolean blockList)
    {
        RelationshipLog log = blockList ? this.blockLog : this.revocationLog;
        if(log == null)
        {
            PeerAddress self = this.client.requireOrigin();
            log = blockList ? RelationshipLog.blocks(self) : RelationshipLog.revocations(self);
        }

        AccountState state = this.client.resolveOwnState();
        while(true)
        {
            RelationshipPage page = blockList ? this.listBlocks(log.getSeq(), null) : this.listGrants(log.getSeq(), null);
            if(blockList)
            {
                if(page.salt() == null || page.salt().length != Cryptography.KEY_LENGTH ||
                        (this.blockSalt != null && !Arrays.equals(this.blockSalt, page.salt())))
                {
                    throw new VerificationException(VerificationException.Reason.INTEGRITY, "The server changed the account's block salt");
                }

                this.blockSalt = page.salt();
            }

            log.apply(state, page.entries());
            if(!page.more() || page.entries().isEmpty())
            {
                break;
            }
        }

        byte[] pinned = this.client.sync().get(RELATIONSHIPS, blockList ? PIN_BLOCKS : PIN_REVOCATIONS);
        log.requireExtends(pinned == null ? null : Codec.decode(Encoding.MSGPACK, pinned, RelationshipHead.class));
        if(blockList)
        {
            this.blockLog = log;
        }
        else
        {
            this.revocationLog = log;
        }

        this.pinHead(blockList, log.getHead());
        synchronized(this.tips)
        {
            // A full replay is a check too
            this.tips[blockList ? 0 : 1] = log;
            this.checked[blockList ? 0 : 1] = System.currentTimeMillis();
        }

        return log;
    }

    /**
     * Pins the specified relationship head if it is newer than the currently pinned head.
     *
     * If the supplied head is null, this method performs no action. The existing pinned*/
    private void pinHead(boolean blockList, RelationshipHead head)
    {
        if(head == null)
        {
            return;
        }

        this.client.sync().update(RELATIONSHIPS, blockList ? PIN_BLOCKS : PIN_REVOCATIONS, current ->
        {
            RelationshipHead pinned = current == null ? null : Codec.decode(Encoding.MSGPACK, current, RelationshipHead.class);
            return pinned != null && pinned.seq() >= head.seq() ? current : Codec.encode(Encoding.MSGPACK, head);
        });
    }

    private SigningKeyPair signingKeyPair()
    {
        SigningKeyPair keyPair = this.client.getIdentityKeyPair();
        if(keyPair == null)
        {
            throw new SocialboxException(StandardError.UNAUTHORIZED, "Only a session of the account can sign its relationships");
        }

        return keyPair;
    }

    /**
     * Changes a contact's trust. {@link ContactTrust#TRUSTED} records that the user verified the key now and hands
     * the peer a {@link TrustGrant} (scope {@code contact}); leaving it revokes the grant. Blocking goes through
     * {@link #block(PeerAddress)}.
     *
     * @param address The peer.
     * @param trust The trust.
     * @return The updated contact.
     * @throws IllegalArgumentException If the peer is not a contact.
     */
    public Contact setTrust(PeerAddress address, ContactTrust trust)
    {
        Contact contact = this.get(address);
        if(contact == null)
        {
            throw new IllegalArgumentException(address + " is not a contact (block strangers with block())");
        }

        long now = System.currentTimeMillis();
        Contact updated = this.change(address, current -> current == null ? null : new Contact(current.address(), current.accountKey(), current.pins(), trust, current.displayName(), current.notes(), current.added(), now,
                trust == ContactTrust.TRUSTED ? now : current.verified(), current.accountId(), current.addresses(), current.replaced(), current.gone()));
        if(updated == null)
        {
            throw new IllegalArgumentException(address + " is not a contact (block strangers with block())");
        }
        TrustGrant issued = this.issued(address);
        if(trust == ContactTrust.BLOCKED)
        {
            this.revoke(address);
        }
        else if(issued == null || issued.has(TrustScope.CONTACT) != (trust == ContactTrust.TRUSTED))
        {
            this.grant(address, trust == ContactTrust.TRUSTED ? List.of(TrustScope.CONTACT) : List.of(), 0);
        }

        return updated;
    }

    /**
     * Hands a peer a trust grant with a contact reach pass. It is signed by this session, kept in the
     * sealed {@code core.issued} collection so any device can revoke it, and sent to the peer with its pass, sealed in a
     * {@code core.grant} message. No server records it. A grant the peer held before is revoked first.
     *
     * @param peer The peer.
     * @param scopes What the grant lets the peer do besides finding and writing to this account, which every grant lets it.
     * @param expires When it lapses (ms), 0 for never.
     * @return The grant.
     */
    public TrustGrant grant(PeerAddress peer, List<TrustScope> scopes, long expires)
    {
        Issued issued = this.issue(peer, scopes, expires);
        if(issued.fresh())
        {
            this.client.inbox().send(new MailDraft(InboxMessageType.CONTACT_GRANT, List.of(peer), null, null, null, null, Codec.toMap(this.passOf(issued.grant())),
                    null, null, null, null, null));
        }

        return issued.grant();
    }

    /**
     * Returns the contact pass to hand a peer on the first message this account writes to it, issuing its grant, unless
     * the peer holds one already. Nothing is sent; the pass travels in the message's sealed summary, so it arrives with
     * the message and a reply always gets through. Nothing is issued for this account itself, a server or a peer this
     * account blocked.
     *
     * @param peer The peer.
     * @return The pass, null if the peer needs none.
     */
    public ReachPass passFor(PeerAddress peer)
    {
        PeerAddress self = this.client.getAddress();
        if(self == null || self.isHost() || peer.equals(self) || peer.isHost() || this.issued(peer) != null || this.isBlocked(peer))
        {
            return null;
        }

        // Another device that issued one meanwhile hands it with its own message
        Issued issued = this.issue(peer, List.of(), 0);
        return issued.fresh() ? this.passOf(issued.grant()) : null;
    }

    /**
     * A grant written to {@code core.issued}, and whether this call wrote it (false when another device's newer grant was
     * kept).
     */
    private record Issued(TrustGrant grant, boolean fresh)
    {
    }

    /**
     * Issues a trust grant and keeps it in the sealed {@code core.issued} collection, revoking the one the peer held.
     */
    private Issued issue(PeerAddress peer, List<TrustScope> scopes, long expires)
    {
        PeerAddress self = this.client.requireAddress();
        if(peer.equals(self) || peer.isHost())
        {
            throw new IllegalArgumentException("Trust is granted to another account");
        }

        this.revoke(peer);
        List<TrustScope> all = new ArrayList<>(scopes);
        if(!all.contains(TrustScope.REACH))
        {
            all.add(TrustScope.REACH);
        }

        TrustGrant grant = TrustGrant.create(self, peer, all, expires, this.signingKeyPair());
        TrustGrant[] replaced = new TrustGrant[1];
        byte[] encoded = Codec.encode(Encoding.MSGPACK, grant);
        byte[] written = this.client.sync().update(ISSUED, peer.toString(), current ->
        {
            TrustGrant stored = current == null ? null : Codec.decode(Encoding.MSGPACK, current, TrustGrant.class);
            replaced[0] = stored != null && stored.issued() <= grant.issued() ? stored : null;
            return replaced[0] == null && stored != null ? current : encoded;
        });
        if(replaced[0] != null)
        {
            this.addRevocation(replaced[0].grantUuid());
        }

        if(!Arrays.equals(written, encoded))
        {
            return new Issued(Codec.decode(Encoding.MSGPACK, written, TrustGrant.class), false);
        }

        return new Issued(grant, true);
    }

    /**
     * Hands a new grant, with the same scopes and lapse, to every peer holding one that a revoked session signed, since
     * peers stop taking a grant once its signer is revoked. Nothing happens when the revoked session is this one.
     *
     * @param sessionKey The signing key of the revoked session.
     */
    public void reissueGrantsOf(TypedKey sessionKey)
    {
        if(sessionKey.equals(this.signingKeyPair().publicKey()))
        {
            return;
        }

        for(byte[] value : this.client.sync().getAll(ISSUED).values())
        {
            TrustGrant issued = Codec.decode(Encoding.MSGPACK, value, TrustGrant.class);
            if(issued != null && sessionKey.equals(issued.signer()) && (issued.expires() == 0 || issued.expires() > System.currentTimeMillis()))
            {
                this.grant(issued.grantee(), issued.scopes().stream().map(scope -> NamedEnumInterface.fromName(TrustScope.class, scope))
                        .filter(Objects::nonNull).toList(), issued.expires());
            }
        }
    }

    /**
     * Returns the contact reach pass of a grant this account issued.
     */
    private ReachPass passOf(TrustGrant grant)
    {
        return ReachPass.create(this.client.settings().getReach().key(), ReachPassType.CONTACT, grant.grantUuid(), grant);
    }

    /**
     * Checks the reach pass a delivery came with against its sealed sender. A contact pass this account handed another
     * peer was leaked or stolen, so it is revoked at once and the peer handed a new one; link passes may be used by
     * anyone.
     *
     * @param passUuid The pass.
     * @param sender The sealed sender.
     * @return True if the pass was another peer's.
     */
    public boolean takeMisusedPass(UUID passUuid, PeerAddress sender)
    {
        for(byte[] value : this.client.sync().getAll(ISSUED).values())
        {
            TrustGrant issued = Codec.decode(Encoding.MSGPACK, value, TrustGrant.class);
            if(issued != null && passUuid.equals(issued.grantUuid()))
            {
                if(issued.grantee().equals(sender))
                {
                    return false;
                }

                // A grantee that keeps leaking its pass gets a new one at most once a day, so a leak cannot grow the
                // revocation list or the outbox at the rate of deliveries. Until then the user's next interaction hands one
                if(System.currentTimeMillis() - issued.issued() < PASS_REISSUE_INTERVAL)
                {
                    this.revoke(issued.grantee());
                    return true;
                }

                this.grant(issued.grantee(), issued.scopes().stream().map(scope -> NamedEnumInterface.fromName(TrustScope.class, scope)).filter(Objects::nonNull).toList(), issued.expires());
                return true;
            }
        }

        return false;
    }

    /**
     * Returns the reach pass this account holds of a peer: the contact pass of the grant the peer handed it, or else
     * a link pass from a contact link it opened.
     *
     * @param peer The peer.
     * @return The pass, null if none.
     */
    public ReachPass reachPass(PeerAddress peer)
    {
        ReachPass held = this.heldPass(peer);
        if(held != null)
        {
            return held;
        }

        byte[] link = this.client.sync().get(PASSES, peer.toString());
        return link == null ? null : Codec.decode(Encoding.MSGPACK, link, ReachPass.class);
    }

    /**
     * Takes the scoped pass of a thread or a space, which shows this client the keys of an account it is about to write to.
     * It is held in memory only, since the message or space it came from keeps it.
     *
     * @param peer The account.
     * @param pass The scoped pass, null for none.
     */
    public void lend(PeerAddress peer, ReachPass pass)
    {
        if(pass == null || peer.equals(this.client.getAddress()))
        {
            return;
        }

        if(this.lent.size() >= MAX_LENT)
        {
            this.lent.clear();
        }

        this.lent.put(peer, pass);
    }

    /**
     * Returns the pass that shows this client a peer's keys, its own or else a scoped one it was lent.
     *
     * @param peer The peer.
     * @return The pass, null if none.
     */
    public ReachPass shownPass(PeerAddress peer)
    {
        ReachPass own = this.reachPass(peer);
        return own != null ? own : this.lent.get(peer);
    }

    /**
     * Returns the pass this account hands the other members of a private space, for invitations, new keys and device alerts
     * of that space only. The whole pass it is made from stays in the sealed {@code core.space_passes} collection.
     *
     * @param space The private space.
     * @return The scoped pass.
     */
    public ReachPass spacePass(SpaceAddressInterface space)
    {
        byte[] reachKey = this.client.settings().getReach().key();
        byte[] held = this.client.sync().get(SPACE_PASSES, space.toString());
        if(held == null)
        {
            byte[] made = Codec.encode(Encoding.MSGPACK, ReachPass.create(reachKey, ReachPassType.LINK, Uuids.generate(), null));
            held = this.client.sync().update(SPACE_PASSES, space.toString(), current -> current == null ? made : current);
        }

        // Made again each time, since the reach key is another one after a move
        return ReachPass.create(reachKey, ReachPassType.LINK, Codec.decode(Encoding.MSGPACK, held, ReachPass.class).passUuid(), null).forSpace();
    }

    /**
     * Revokes the pass this account handed the members of a private space, once it left.
     *
     * @param space The private space.
     */
    public void revokeSpacePass(SpaceAddressInterface space)
    {
        byte[] held = this.client.sync().get(SPACE_PASSES, space.toString());
        if(held != null)
        {
            this.addRevocation(Codec.decode(Encoding.MSGPACK, held, ReachPass.class).passUuid());
            this.client.sync().delete(SPACE_PASSES, space.toString());
        }
    }

    /**
     * Returns whether a scoped pass was used for something else than it was made for. It works in its own thread only. A pass
     * the members of a space hold brings the space's invitations, new keys and alerts, and one the recipients of a mail
     * hold brings mail and read receipts.
     *
     * @param item The item it came with.
     * @param summary The item's opened summary.
     * @return True if the item must be dropped.
     */
    public boolean isOutOfScope(InboxItem item, MessageSummary summary)
    {
        if(item.passScope() == null)
        {
            return false;
        }

        for(Map.Entry<String, byte[]> held : this.client.sync().getAll(SPACE_PASSES).entrySet())
        {
            if(Codec.decode(Encoding.MSGPACK, held.getValue(), ReachPass.class).passUuid().equals(item.passUuid()))
            {
                SpaceAddressInterface space = held.getKey().startsWith("#") ? ChatAddress.parse(held.getKey()) : BoardAddress.parse(held.getKey());
                boolean allowed = switch(summary.type())
                {
                    case BOARD_INVITE, CHAT_INVITE, ALERT -> true;
                    default -> false;
                };
                return !allowed || !item.passScope().equals(ReachPass.scopeOf(item.passUuid())) || !space.alertThread().equals(summary.threadUuid());
            }
        }

        boolean mail = summary.type() == InboxMessageType.MAIL || summary.type() == InboxMessageType.RECEIPT;
        return !mail || summary.threadUuid() == null || !item.passScope().equals(ReachPass.scopeOf(summary.threadUuid()));
    }

    /**
     * Returns what shows a peer's server that this account knew the peer already. That is the peer's account id in place of
     * the genesis entry's hash (core section 5.9), since a recovery replaces later entries and the id never changes.
     *
     * @param peer The peer, a contact or one this client cached.
     * @return The proof, null if this account never saw the peer.
     */
    public AccountLogHead knownHead(PeerAddress peer)
    {
        Contact contact = this.get(peer);
        if(contact != null && contact.accountId() != null)
        {
            return new AccountLogHead(0, contact.accountId());
        }

        PeerCache.Entry entry = this.peers.get(peer);
        return entry == null || entry.state().isEmpty() ? null : new AccountLogHead(0, entry.state().getAccountId());
    }

    /**
     * Makes a contact link: this account's address with a new link pass, which lets whoever holds it find and write to
     * this account until it is revoked. It is kept in the sealed {@code core.links} collection, so any
     * device can list and revoke it.
     *
     * @return The link.
     */
    public ContactLink createLink()
    {
        ReachPass pass = ReachPass.create(this.client.settings().getReach().key(), ReachPassType.LINK, Uuids.generate(), null);
        this.client.sync().put(LINKS, pass.passUuid().toString(), Codec.encode(Encoding.MSGPACK, pass));
        return new ContactLink(this.client.requireAddress(), pass);
    }

    /**
     * Returns the contact links this account made and did not revoke.
     *
     * @return The links.
     */
    public List<ContactLink> links()
    {
        PeerAddress self = this.client.requireAddress();
        return this.client.sync().getAll(LINKS).values().stream().map(value -> new ContactLink(self, Codec.decode(Encoding.MSGPACK, value, ReachPass.class)))
                .toList();
    }

    /**
     * Revokes a contact link: its pass joins the account's revocation list, and nobody finds or writes to the account
     * with it any more.
     *
     * @param passUuid The link's pass.
     * @return True if this account had made it.
     */
    public boolean revokeLink(UUID passUuid)
    {
        if(this.client.sync().get(LINKS, passUuid.toString()) == null)
        {
            return false;
        }

        this.addRevocation(passUuid);
        this.client.sync().delete(LINKS, passUuid.toString());
        return true;
    }

    /**
     * Opens a contact link someone shared: keeps its pass, resolves the account with it and adds it to the address
     * book, since following a link is choosing to know someone.
     *
     * @param link The link.
     * @return The account's verified state.
     */
    public AccountState openLink(ContactLink link)
    {
        if(link.address().equals(this.client.getAddress()))
        {
            throw new IllegalArgumentException("The link is this account's own");
        }

        this.client.sync().put(PASSES, link.address().toString(), Codec.encode(Encoding.MSGPACK, link.pass()));
        return this.remember(link.address());
    }

    /**
     * Revokes the grant this account handed a peer, if any. Its id joins the account's revocation list, signed and
     * chained, and the peer's checks answer {@code revoked} from then on.
     *
     * @param peer The peer.
     * @return True if a grant was revoked.
     */
    public boolean revoke(PeerAddress peer)
    {
        TrustGrant issued = this.issued(peer);
        if(issued == null)
        {
            return false;
        }

        this.addRevocation(issued.grantUuid());
        this.client.sync().delete(ISSUED, peer.toString());
        return true;
    }

    /**
     * Adds a grant's or a pass's id to the account's revocation list, signed and chained, unless it is there already.
     *
     * @param grantUuid The grant or pass.
     */
    private void addRevocation(UUID grantUuid)
    {
        synchronized(this.relationshipLock)
        {
            for(int attempt = 1; ; attempt++)
            {
                RelationshipLog log = this.loadList(false);
                if(log.isRevoked(grantUuid) || this.append(log, false, RelationshipEntry.create(this.client.requireOrigin(), log.getHead(),
                        RelationshipEntryType.REVOKE, null, grantUuid, this.signingKeyPair()), attempt))
                {
                    break;
                }
            }
        }
    }

    /**
     * Returns the grant this account handed a peer.
     *
     * @param peer The peer.
     * @return The grant, null if none.
     */
    public TrustGrant issued(PeerAddress peer)
    {
        byte[] value = this.client.sync().get(ISSUED, peer.toString());
        return value == null ? null : Codec.decode(Encoding.MSGPACK, value, TrustGrant.class);
    }

    /**
     * Returns the grant a peer handed this account.
     *
     * @param peer The grantor.
     * @return The grant, null if none.
     */
    public TrustGrant held(PeerAddress peer)
    {
        ReachPass pass = this.heldPass(peer);
        return pass == null ? null : pass.grant();
    }

    /**
     * Returns the contact pass a peer handed this account, with its grant.
     *
     * @param peer The grantor.
     * @return The pass, null if none.
     */
    public ReachPass heldPass(PeerAddress peer)
    {
        byte[] value = this.client.sync().get(GRANTS, peer.toString());
        return value == null ? null : Codec.decode(Encoding.MSGPACK, value, ReachPass.class);
    }

    /**
     * Returns the addresses an account held before its current one.
     */
    private static List<PeerAddress> held(AccountState state)
    {
        return state.getAddresses().stream().map(AccountState.HeldAddress::address).filter(address -> !address.equals(state.getAddress())).toList();
    }

    /**
     * Follows a contact that moved to another server. The log must be of the account the contact pinned
     * (the same account id, extending or overriding the pin); the contact is then renamed to the new address, keeping
     * everything the user set, and a blocked account stays blocked at its new address.
     *
     * @param log The account's log, as {@code core.moved} or the account's new server carries it.
     * @return The contact at its new address, null if no contact held any of the log's addresses.
     * @throws VerificationException With KEY_CHANGED if the log is of the contact's account but does not extend its pin.
     */
    public Contact followMove(List<AccountLogEntry> log)
    {
        AccountState state = AccountState.replay(log.getFirst().address(), log);
        PeerAddress now = state.getAddress();
        // An undone move leaves the log, so the contact may stand under an address the log no longer names
        Stream<PeerAddress> known = this.list().stream().filter(contact -> Arrays.equals(contact.accountId(), state.getAccountId())).map(Contact::address);
        for(PeerAddress old : Stream.concat(held(state).stream(), known).filter(address -> !address.equals(now)).distinct().toList())
        {
            Contact contact = this.get(old);
            if(contact == null)
            {
                continue;
            }

            // Another account that once held the address is not the contact, whose account was deleted rather than moved
            if(contact.accountId() != null && !Arrays.equals(contact.accountId(), state.getAccountId()))
            {
                continue;
            }

            long seen = System.currentTimeMillis();
            List<TransparencyProof> receipts = this.receiptsFor(state, contact, seen);
            if(!isAccepted(state, contact, seen, receipts))
            {
                throw VerificationException.keyChanged(old, state.getAccountKey());
            }

            Contact moved = new Contact(now, state.getAccountKey(), advance(contact, state, seen), contact.trust(), contact.displayName(), contact.notes(),
                    contact.added(), System.currentTimeMillis(), contact.verified(), state.getAccountId(), held(state));
            this.put(moved);
            this.client.sync().delete(COLLECTION, old.toString());
            this.renameInGroups(old, now);
            if(contact.trust() == ContactTrust.BLOCKED)
            {
                this.block(now);
            }

            return moved;
        }

        return null;
    }

    /**
     * Returns where an address lives now, through the address histories this account knows, its own and
     * its contacts'. An address nobody known held is where it says.
     *
     * @param address The address, as a hotlink or file reference names it.
     * @return The current address.
     */
    public PeerAddress currentAddress(PeerAddress address)
    {
        PeerAddress self = this.client.getAddress();
        if(self == null || self.isHost())
        {
            // Anonymous and host sessions know no histories, so every address is where it says
            return address;
        }

        if(!self.equals(address) && this.client.getOwnLog().stream().anyMatch(entry -> entry.address().equals(address)))
        {
            return self;
        }

        return this.list().stream().filter(contact -> contact.addresses().contains(address)).map(Contact::address).findFirst().orElse(address);
    }

    /**
     * Returns the domain that hosts a file now: the domain of the current address of the account its location names
     * Spaces are hosted at their origin.
     *
     * @param reference The reference.
     * @return The domain.
     */
    public String currentHost(FileReference reference)
    {
        return reference.address() instanceof PeerAddress owner ? this.currentAddress(owner).domain() : reference.host();
    }

    /**
     * Takes the {@code core.moved} messages peers sent: each verified one is followed ({@link #followMove}) and deleted.
     *
     * @param entries The mailbox entries to look at.
     * @return The contacts that moved.
     */
    public List<Contact> receiveMoves(List<MailboxEntry> entries)
    {
        List<Contact> moved = new ArrayList<>();
        List<MailboxEntry> done = new ArrayList<>();
        for(MailboxEntry entry : entries)
        {
            if(entry.summary() == null || entry.summary().type() != InboxMessageType.ACCOUNT_MOVED || entry.stamp() == null ||
                    !entry.verification().isVerified())
            {
                continue;
            }

            try
            {
                OpenedMessage message = this.client.inbox().open(entry);
                MovingMethods.Moved content = Codec.convert(message.message().content(), MovingMethods.Moved.class);
                done.add(entry);
                // The sender must be the account at the end of the log, so nobody announces someone else's move
                if(content != null && !content.log().isEmpty() && message.message().from().equals(AccountState.replay(content.log().getFirst().address(),
                        content.log()).getAddress()))
                {
                    Contact contact = this.followMove(content.log());
                    if(contact != null)
                    {
                        moved.add(contact);
                    }
                }
            }
            catch(SocialboxException | VerificationException | CryptographyException | IllegalArgumentException e)
            {
                // Not a move this account can follow; the contact stays as it was
            }
        }

        if(!done.isEmpty())
        {
            this.client.inbox().deleteForGood(done);
        }

        return moved;
    }

    /**
     * Takes the trust grants peers sent this account. Each {@code core.grant} message whose signed stamp verifies is
     * opened, its grant checked against the grantor's account log (signed by one of its active sessions, made out by
     * the sender to this account), kept in the sealed {@code core.grants} collection, and the message deleted. The pass
     * the first message of a peer carries in its summary is taken the same way, and that message stays. Anything else is
     * left alone.
     *
     * @param entries The mailbox entries to look at.
     * @return The grants taken.
     */
    public List<TrustGrant> receiveGrants(List<MailboxEntry> entries)
    {
        PeerAddress self = this.client.requireAddress();
        List<TrustGrant> taken = new ArrayList<>();
        List<MailboxEntry> done = new ArrayList<>();
        for(MailboxEntry entry : entries)
        {
            if(entry.summary() == null || entry.stamp() == null || !entry.verification().isVerified() || entry.stamp().sender().equals(self))
            {
                continue;
            }

            try
            {
                if(entry.summary().type() != InboxMessageType.CONTACT_GRANT)
                {
                    // The first message a peer writes carries its pass in the signed summary; the message stays
                    TrustGrant grant = entry.summary().pass() == null ? null : this.takePass(entry.summary().pass(), entry.stamp().sender(), entry.stamp().signer());
                    if(grant != null)
                    {
                        taken.add(grant);
                    }

                    continue;
                }

                OpenedMessage message = this.client.inbox().open(entry);
                // The grant comes with its contact reach pass, which the grantor's server checks when it is shown
                done.add(entry);
                TrustGrant grant = this.takePass(Codec.convert(message.message().content(), ReachPass.class), message.message().from(), entry.stamp().signer());
                if(grant != null)
                {
                    taken.add(grant);
                }
            }
            catch(SocialboxException | VerificationException | CryptographyException | IllegalArgumentException e)
            {
                // Not a grant this account can take; it stays in the mailbox like any other message
            }
        }

        if(!done.isEmpty())
        {
            this.client.inbox().deleteForGood(done);
        }

        return taken;
    }

    /**
     * Takes a contact pass a peer handed this account, after checking its grant against the grantor's account log
     * (signed by one of its active sessions, made out by the grantor to this account), and keeps it in the sealed
     * {@code core.grants} collection. The newest grant of a grantor is kept, also when another device took one meanwhile.
     *
     * @param pass The pass, may be null.
     * @param grantor Who handed it, as signed by the message or request it came with.
     * @param signer The session key that signed the message or request, which lets this account see a hidden grantor.
     * @return The grant, null if the pass is not one this account can take or an older one than it holds.
     */
    TrustGrant takePass(ReachPass pass, PeerAddress grantor, TypedKey signer)
    {
        PeerAddress self = this.client.requireAddress();
        TrustGrant grant = pass == null || !pass.isWellFormed() || pass.type() != ReachPassType.CONTACT ? null : pass.grant();
        if(grant == null || !grantor.equals(grant.grantor()) || !self.equals(grant.grantee()) ||
                grant.check(this.resolve(grantor, true, signer), System.currentTimeMillis(), ProtocolConstant.MAX_CLOCK_SKEW.getValue()) != GrantStatus.VALID)
        {
            return null;
        }

        byte[] encoded = Codec.encode(Encoding.MSGPACK, pass);
        byte[] written = this.client.sync().update(GRANTS, grantor.toString(), current ->
        {
            ReachPass stored = current == null ? null : Codec.decode(Encoding.MSGPACK, current, ReachPass.class);
            return stored == null || stored.grant() == null || stored.grant().issued() <= grant.issued() ? encoded : current;
        });
        return Arrays.equals(written, encoded) ? grant : null;
    }

    // Contact requests

    /**
     * Asks someone known only by address for first contact, handing them this account's contact pass. Their server
     * answers the same whether or not anyone holds the address, so this tells nothing; the account shows up once its
     * owner accepts and its own pass arrives.
     *
     * @param address The address.
     * @param note A short plain text note, may be null.
     * @throws IllegalArgumentException If the address is this account, a server or a bot, or the note is too long.
     */
    public void request(PeerAddress address, String note)
    {
        PeerAddress self = this.client.requireAddress();
        if(address.equals(self) || address.isHost() || address.isBot())
        {
            throw new IllegalArgumentException("Contact requests go to other people");
        }

        if(note != null && note.length() > ProtocolConstant.CONTACT_REQUEST_MAX_NOTE.getValue())
        {
            throw new IllegalArgumentException("The note is longer than " + ProtocolConstant.CONTACT_REQUEST_MAX_NOTE.getValue() + " characters");
        }

        // Asking again hands the same pass, so repeated requests never pile up revocations
        TrustGrant held = this.issued(address);
        TrustGrant grant = held != null ? held : this.issue(address, List.of(), 0).grant();
        this.client.originOf(address.domain()).call(StandardMethod.INBOX_REQUEST, parameters("recipient", address, "pass", this.passOf(grant),
                "note", note), Boolean.class);
    }

    /**
     * Lists the contact requests in the mailbox, newest first. Sync the inbox first.
     *
     * @return The request entries.
     */
    public List<MailboxEntry> listRequests()
    {
        return this.client.inbox().listEntries().stream().filter(entry -> entry.summary() != null &&
                entry.summary().type() == InboxMessageType.CONTACT_REQUEST && entry.verification().isVerified()).toList();
    }

    /**
     * Accepts a contact request: the requester's pass is checked against its account log and kept, the requester added
     * to the address book, and this account's own pass handed back, so both can write. The request leaves the mailbox.
     * A request this account's own server did not seal, whose pass does not hold, or from someone this account blocked
     * is dropped instead.
     *
     * @param entry The request entry.
     * @return The requester, null if the request was dropped.
     */
    public PeerAddress acceptRequest(MailboxEntry entry)
    {
        ContactRequest request = this.openRequest(entry);
        PeerAddress requester = request == null ? null : request.pass().grant().grantor();
        TrustGrant taken = requester == null || this.isBlocked(requester) ? null : this.takePass(request.pass(), requester, request.pass().grant().signer());
        this.client.inbox().deleteForGood(List.of(entry));
        if(taken == null)
        {
            return null;
        }

        this.remember(requester);
        if(this.issued(requester) == null)
        {
            this.grant(requester, List.of(), 0);
        }

        return requester;
    }

    /**
     * Declines a contact request. It leaves the mailbox, and the requester is told nothing.
     *
     * @param entry The request entry.
     */
    public void declineRequest(MailboxEntry entry)
    {
        this.client.inbox().deleteForGood(List.of(entry));
    }

    /**
     * Opens a contact request sealed by this account's own server.
     *
     * @return The request, null if it is not one.
     */
    private ContactRequest openRequest(MailboxEntry entry)
    {
        PeerAddress self = this.client.requireAddress();
        if(entry.summary() == null || entry.summary().type() != InboxMessageType.CONTACT_REQUEST || entry.stamp() == null ||
                !entry.verification().isVerified() || !entry.stamp().sender().equals(PeerAddress.host(self.domain())))
        {
            return null;
        }

        try
        {
            ContactRequest request = Codec.convert(this.client.inbox().open(entry).message().content(), ContactRequest.class);
            return request == null || request.pass() == null || request.pass().grant() == null ? null : request;
        }
        catch(SocialboxException | CryptographyException | IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Checks whether a peer trusts this account, from the grant the peer handed it. The grant is checked against the
     * peer's account log here, and the peer's server is asked only whether it was revoked. A revocation the server
     * claims must carry the peer's signature, so a server cannot invent one. A grant that no longer holds is dropped.
     *
     * @param peer The peer.
     * @return The outcome, null if the peer never handed this account a grant (untrusted).
     * @throws VerificationException With BAD_SIGNATURE if the server claims a revocation the peer did not sign.
     */
    public GrantCheck check(PeerAddress peer)
    {
        TrustGrant grant = this.held(peer);
        if(grant == null)
        {
            return null;
        }

        AccountState state = this.resolve(peer, true);
        GrantStatus local = grant.check(state, System.currentTimeMillis(), ProtocolConstant.MAX_CLOCK_SKEW.getValue());
        GrantCheck result = local != GrantStatus.VALID ? new GrantCheck(local, null) : this.checkRelationship(grant);
        if(result.status() == GrantStatus.REVOKED)
        {
            RelationshipEntry revocation = result.revocation();
            AccountSession signer = revocation == null ? null : state.getSession(revocation.signer());
            if(revocation == null || revocation.type() != RelationshipEntryType.REVOKE || !grant.grantUuid().equals(revocation.grantUuid()) ||
                    !state.getOrigin().equals(revocation.address()) || signer == null || !RelationshipLog.isWithinRevocation(signer, revocation) ||
                    signer.added() > revocation.time() + ProtocolConstant.MAX_CLOCK_SKEW.getValue() ||
                    !revocation.verifySignature())
            {
                throw new VerificationException(VerificationException.Reason.BAD_SIGNATURE, peer.domain() + " claims a revocation " + peer +
                        " did not sign");
            }
        }

        // Only REVOKED answers are signed; any other refusal by the peer's server is its word against the local check
        if(local != GrantStatus.VALID || result.status() == GrantStatus.REVOKED)
        {
            this.client.sync().delete(GRANTS, peer.toString());
        }

        return result;
    }

    /**
     * Returns whether a peer trusts this account now, per {@link #check(PeerAddress)}. Every contact holds a grant to
     * find and write to the peer, which alone is no trust.
     *
     * @param peer The peer.
     * @return True if it handed this account a grant with the {@code contact} scope that still holds.
     */
    public boolean isTrustedBy(PeerAddress peer)
    {
        return this.mayActOn(peer, TrustScope.CONTACT);
    }

    /**
     * Returns whether a peer lets this account do what a scope says now, per {@link #check(PeerAddress)}.
     *
     * @param peer The peer.
     * @param scope The scope.
     * @return True if it handed this account a grant with the scope that still holds.
     */
    public boolean mayActOn(PeerAddress peer, TrustScope scope)
    {
        TrustGrant grant = this.held(peer);
        return grant != null && grant.has(scope) && this.check(peer).status() == GrantStatus.VALID;
    }

    /**
     * Returns how this account relates to a peer, from what its devices hold; nothing is asked of a server.
     *
     * @param peer The peer.
     * @return The relationship.
     */
    public Relationship relationship(PeerAddress peer)
    {
        Contact contact = this.get(peer);
        Relationship.Tier tier = this.isBlocked(peer) ? Relationship.Tier.BLOCKED : contact == null ? Relationship.Tier.UNKNOWN :
                contact.trust() == ContactTrust.TRUSTED ? Relationship.Tier.TRUSTED : Relationship.Tier.KNOWN;
        return new Relationship(peer, tier, contact, this.issued(peer), this.held(peer));
    }

    /**
     * Returns the contacts that are known but not trusted or blocked.
     *
     * @return The contacts.
     */
    public List<Contact> known()
    {
        return this.list().stream().filter(contact -> contact.trust() == ContactTrust.KNOWN && !this.isBlocked(contact.address())).toList();
    }

    /**
     * Returns the trusted contacts.
     *
     * @return The contacts.
     */
    public List<Contact> trusted()
    {
        return this.list().stream().filter(contact -> contact.trust() == ContactTrust.TRUSTED && !this.isBlocked(contact.address())).toList();
    }

    /**
     * Returns the peers seen recently that are not contacts, from the device's own bounded cache, which is never
     * synced.
     *
     * @return The cached peers, most recently seen first.
     */
    public List<PeerCache.Entry> recentlySeen()
    {
        Set<String> contacts = this.client.sync().getAll(COLLECTION).keySet();
        return this.peers.entries().stream().filter(entry -> !contacts.contains(entry.state().getAddress().toString())).toList();
    }

    /**
     * Deletes a contact, and with it the pin.
     *
     * @param address The peer.
     * @return True if it existed.
     */
    public boolean delete(PeerAddress address)
    {
        this.peers.forget(address);
        return this.client.sync().delete(COLLECTION, address.toString());
    }

    /**
     * Returns the account's contact groups.
     *
     * @return The groups, by name.
     */
    public List<ContactGroup> listGroups()
    {
        return this.client.sync().getAll(GROUPS).values().stream().map(value -> Codec.decode(Encoding.MSGPACK, value, ContactGroup.class))
                .filter(ContactGroup::isWellFormed).sorted(Comparator.comparing(ContactGroup::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /**
     * Creates or changes a contact group, on every session. Writing to it means sending to its members as ordinary
     * recipients.
     *
     * @param group The group.
     * @throws IllegalArgumentException If the group is malformed.
     */
    public void saveGroup(ContactGroup group)
    {
        if(group == null || !group.isWellFormed())
        {
            throw new IllegalArgumentException("A group needs an id, a name of at most " + ContactGroup.MAX_NAME + " characters and no hosts");
        }

        this.client.sync().put(GROUPS, group.groupUuid().toString(), Codec.encode(Encoding.MSGPACK, group));
    }

    /**
     * Deletes a contact group; its members stay contacts.
     *
     * @param groupUuid The group.
     * @return True if it existed.
     */
    public boolean deleteGroup(UUID groupUuid)
    {
        return this.client.sync().delete(GROUPS, groupUuid.toString());
    }

    /**
     * Renames a moved contact in every group that holds its old address.
     */
    private void renameInGroups(PeerAddress old, PeerAddress now)
    {
        for(String name : this.client.sync().getAll(GROUPS).keySet())
        {
            this.client.sync().update(GROUPS, name, current ->
            {
                if(current == null)
                {
                    return null;
                }

                ContactGroup group = Codec.decode(Encoding.MSGPACK, current, ContactGroup.class);
                if(!group.members().contains(old))
                {
                    return current;
                }

                List<PeerAddress> members = new ArrayList<>(group.members().stream().map(member -> member.equals(old) ? now : member).distinct().toList());
                return Codec.encode(Encoding.MSGPACK, new ContactGroup(group.groupUuid(), group.name(), members));
            });
        }
    }

    /**
     * Keeps an author's resolved signers. Entries past their TTL are dropped once the cache grows, so reading many
     * authors (a large public board, or someone posting from many accounts) never keeps their states for good.
     */
    private void cacheSigners(PeerAddress author, CachedSigners cached)
    {
        if(this.signers.size() >= MAX_CACHED_SIGNERS)
        {
            long now = System.currentTimeMillis();
            this.signers.values().removeIf(entry -> now - entry.resolved() >= SIGNERS_TTL);
        }

        this.signers.put(author, cached);
    }

    /**
     * Returns whether a signing key was a session of an account when it signed, meaning it was added by the account's
     * log and not revoked before then. Replays of boards and chats check every object's author with this, so the
     * account's state is kept for a few seconds; a key the kept state does not list (a new device) is looked up again
     * before it is refused, when asked.
     *
     * @param author The account.
     * @param signer The signing key.
     * @param time When it signed (ms).
     * @param recheck Whether to resolve the account again for a key its kept state does not list.
     * @return True if the key was the account's session then.
     * @throws TransportException If the account could not be resolved, which is not a verdict, so callers stop instead
     *                            of leaving the object out.
     */
    public boolean signedBySession(PeerAddress author, TypedKey signer, long time, boolean recheck)
    {
        try
        {
            long now = System.currentTimeMillis();
            AccountSession session = this.sessionOf(author, signer, recheck);
            return session != null && session.vouchesFor(time, now);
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
     * Returns an account's session by its signing key, as the account's log lists it. The account's state is kept for a few
     * seconds.
     *
     * @param author The account.
     * @param signer The signing key.
     * @param recheck Whether to resolve the account again for a key its kept state does not list.
     * @return The session, null if the log lists none.
     */
    private AccountSession sessionOf(PeerAddress author, TypedKey signer, boolean recheck)
    {
        long now = System.currentTimeMillis();
        CachedSigners cached = this.signers.get(author);
        AccountState state;
        if(cached != null && now - cached.resolved() < SIGNERS_TTL)
        {
            state = cached.state();
        }
        else
        {
            state = this.resolveForSigners(author, false, signer);
            this.cacheSigners(author, new CachedSigners(state, now));
        }

        AccountSession session = state.getSession(signer);
        if(session == null && recheck)
        {
            state = this.resolveForSigners(author, true, signer);
            this.cacheSigners(author, new CachedSigners(state, System.currentTimeMillis()));
            session = state.getSession(signer);
        }

        return session;
    }

    /**
     * Returns an account's session by its signing key if the account's log says it was compromised.
     *
     * @param author The account.
     * @param signer The signing key.
     * @return The session, null if it is no compromised session of the account.
     * @throws TransportException If the account could not be resolved, which is not a verdict.
     */
    public AccountSession compromisedSession(PeerAddress author, TypedKey signer)
    {
        try
        {
            AccountSession session = this.sessionOf(author, signer, false);
            return session != null && session.compromised() ? session : null;
        }
        catch(TransportException e)
        {
            throw e;
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return null;
        }
    }

    /**
     * Returns whether the account that signed something at a time no longer holds its address, because its home server
     * says nobody does or a newer account does. A log that breaks this account's pin says neither.
     *
     * @param author The account.
     * @param signer The key that signed.
     * @param time The signed time (ms).
     * @return True if it is gone.
     * @throws TransportException If the home server could not be reached, which is not a verdict.
     */
    public boolean isGone(PeerAddress author, TypedKey signer, long time)
    {
        return time < this.goneBefore(author, signer);
    }

    /**
     * Returns the time before which whoever signed as an account no longer holds its address, going by what
     * {@link #isGone} does. A hidden account is not found either, unless it is shown a key or a head of its log.
     *
     * @param author The account.
     * @param signer The key that signed.
     * @return The time (ms). It is the largest value if nobody holds the address, and the smallest if nothing can be said.
     * @throws TransportException If the home server could not be reached, which is not a verdict.
     */
    public long goneBefore(PeerAddress author, TypedKey signer)
    {
        try
        {
            return this.resolve(author, false, signer).getGenesisTime() - ProtocolConstant.MAX_CLOCK_SKEW.getValue();
        }
        catch(TransportException e)
        {
            throw e;
        }
        catch(SocialboxException e)
        {
            return e.is(StandardError.PEER_NOT_FOUND) ? Long.MAX_VALUE : Long.MIN_VALUE;
        }
        catch(VerificationException e)
        {
            // A contact's address held by a newer account, unlike a changed key, says the contact's account is gone
            return e.is(VerificationException.Reason.ACCOUNT_REPLACED) ? Long.MAX_VALUE : Long.MIN_VALUE;
        }
        catch(CryptographyException | IllegalArgumentException e)
        {
            return Long.MIN_VALUE;
        }
    }

    /**
     * Resolves the account state to be used for signer information for the specified peer address.
     * If the peer address matches the local client address, the client's own state is resolved;
     * otherwise, the state is resolved for the given peer address.
     *
     * @param author the peer address whose signer account state should be resolved
     * @param fresh whether a fresh state resolution should be requested for non-local peer addresses
     * @param signer the key that signed, which lets this client fetch the log of an author it was never shown
     * @return the resolved account state for the specified signer
     */
    private AccountState resolveForSigners(PeerAddress author, boolean fresh, TypedKey signer)
    {
        return author.equals(this.client.getAddress()) ? this.client.resolveOwnState() : this.resolve(author, fresh, signer);
    }

    /**
     * Caches the resolved signer account state together with the time or version at
     * which the resolution was performed.
     */
    private record CachedSigners(AccountState state, long resolved)
    {
    }

    /**
     * Fetches and verifies a peer's account log without adding the peer to the address book. A contact's log must
     * extend its pin (the pin moves forward); a peer that is not a contact is only remembered in the temporary
     * {@link PeerCache}. A state verified in the last minute is reused.
     *
     * @param address The peer.
     * @return The peer's verified account state.
     * @throws SocialboxException With KEY_CHANGED if a contact's log does not extend its pin.
     */
    public AccountState resolve(PeerAddress address)
    {
        return this.resolve(address, false);
    }

    /**
     * Resolves a peer's account state, optionally skipping the minute of reuse (to see a session added since).
     *
     * @param address The peer.
     * @param fresh Whether to resolve again even if a recent state is held.
     * @return The peer's verified account state.
     * @throws SocialboxException With KEY_CHANGED if a contact's log does not extend its pin.
     */
    public AccountState resolve(PeerAddress address, boolean fresh)
    {
        return this.resolve(address, fresh, null);
    }

    /**
     * Resolves a peer's account state, showing a session key of the peer that signed something this client checks.
     * Anyone holding signed content may fetch its author's log that way, so an author that is not discoverable is
     * verified by its readers without being found by anyone else
     *
     * @param address The peer.
     * @param fresh Whether to resolve again even if a recent state is held.
     * @param signer A session key of the peer, may be null. With one, the log this device kept of the author stands in while the
     *               author's server cannot be reached.
     * @return The peer's verified account state.
     */
    public AccountState resolve(PeerAddress address, boolean fresh, TypedKey signer)
    {
        PeerCache.Entry cached = fresh ? null : this.peers.fresh(address);
        if(cached != null)
        {
            return cached.state();
        }

        Long silent = this.unreachable.get(address.domain());
        if(signer != null && silent != null && System.currentTimeMillis() < silent)
        {
            AccountState kept = this.keptAuthor(address);
            if(kept != null)
            {
                return kept;
            }
        }

        AccountState state;
        try
        {
            state = this.fetch(address, signer);
            this.unreachable.remove(address.domain());
        }
        catch(TransportException e)
        {
            this.unreachable.put(address.domain(), System.currentTimeMillis() + UNREACHABLE_RETRY);
            AccountState kept = signer == null ? null : this.keptAuthor(address);
            if(kept == null)
            {
                throw e;
            }

            return kept;
        }

        if(this.get(address) != null)
        {
            this.pin(state);
        }

        this.peers.observe(state);
        return state;
    }

    /**
     * Returns the state of an author's log as this device kept it. A contact's has to reach the contact's pin.
     */
    private AccountState keptAuthor(PeerAddress address)
    {
        LocalHistory history = this.client.getHistory();
        AuthorProof proof = history == null ? null : history.author(address);
        AccountState state = proof == null ? null : proof.state();
        Contact contact = state == null ? null : this.get(address);
        return contact != null && contact.logHash() != null && !state.extendsHead(contact.logSeq(), contact.logHash()) ? null : state;
    }

    /**
     * Returns whether an account seen before no longer exists, asking its server.
     *
     * @param address The account.
     * @return True if it is gone. An account this client never saw is not told apart from a hidden one and gives false.
     * @throws TransportException If its server could not be reached, which is not a verdict.
     */
    public boolean isDeleted(PeerAddress address)
    {
        return this.knownHead(address) != null && (this.goneBefore(address, null) == Long.MAX_VALUE || this.isReplaced(address));
    }

    /**
     * Fetches a peer's account state, and marks a contact gone that its server does not find.
     */
    private AccountState fetch(PeerAddress address, TypedKey signer)
    {
        try
        {
            return this.client.resolveAccountState(address, signer);
        }
        catch(SocialboxException e)
        {
            if(e.is(StandardError.PEER_NOT_FOUND))
            {
                this.markGone(address);
            }

            throw e;
        }
    }

    /**
     * Marks a contact whose account is gone and takes back its grant, which would otherwise reach whoever takes the address
     * next. Only a contact with a known log head is marked, since the server was shown it and a hidden account answers to
     * that. An account that moved is not marked either, when only its new server does not find it. Everything else about the
     * contact stays, and it is unmarked once the account answers again.
     */
    private void markGone(PeerAddress address)
    {
        try
        {
            Contact contact = this.get(address);
            if(contact == null || contact.logHash() == null || contact.isGone() || this.answers(address, contact.logSeq()))
            {
                return;
            }

            this.revoke(address);
            long now = System.currentTimeMillis();
            this.change(address, current -> current == null || current.isGone() ? current : new Contact(current.address(), current.accountKey(), current.pins(), current.trust(), current.displayName(), current.notes(), current.added(), now, current.verified(),
                    current.accountId(), current.addresses(), current.replaced(), now));
        }
        catch(SocialboxException | CryptographyException | VerificationException e)
        {
            Logger.getLogger(ContactsMethods.class.getName()).log(Level.WARNING, address + " is gone, but could not be marked yet", e);
        }
    }

    /**
     * Returns whether a peer answers its account log after a given sequence number, which means it still holds its address.
     *
     * @param address The peer.
     * @param after The sequence number.
     * @return True if it answers.
     */
    private boolean answers(PeerAddress address, long after)
    {
        try
        {
            this.client.getAccountLog(address, after);
            return true;
        }
        catch(SocialboxException e)
        {
            if(e.is(StandardError.PEER_NOT_FOUND))
            {
                return false;
            }

            throw e;
        }
    }

    /**
     * Returns whether a peer that is only cached (not a contact) showed an account log that does not extend the one
     * seen before. Such a log is shown as a key change rather than refused, since it was never pinned.
     *
     * @param address The peer.
     * @return True if its key changed while cached.
     */
    public boolean isKeyChanged(PeerAddress address)
    {
        PeerCache.Entry entry = this.peers.get(address);
        return entry != null && entry.keyChanged() && this.get(address) == null;
    }

    /**
     * Returns whether another account holds an address than the one seen there before: a contact marked replaced, or a
     * cached peer whose account id changed. The account seen before was deleted rather than moved (core section 5.9).
     *
     * @param address The address.
     * @return True if the address belongs to another account now.
     */
    public boolean isReplaced(PeerAddress address)
    {
        Contact contact = this.get(address);
        if(contact != null)
        {
            return contact.isReplaced();
        }

        PeerCache.Entry entry = this.peers.get(address);
        return entry != null && entry.replaced();
    }

    /**
     * Takes the account that holds a replaced contact's address now as the contact, which only the user decides. The
     * name and notes stay; the pin, the verification and the replacement mark start over, and the trust is
     * {@code known} again, unless the address is blocked.
     *
     * @param address The contact's address.
     * @return The contact, null if there was none.
     */
    public Contact replace(PeerAddress address)
    {
        AccountState state = this.client.resolveAccountState(address);
        if(state.isEmpty())
        {
            throw new VerificationException(VerificationException.Reason.LOG_INVALID, address + " has no account log");
        }

        long now = System.currentTimeMillis();
        Contact contact = this.change(address, current -> current == null ? null : new Contact(address, state.getAccountKey(), AccountPins.of(state, now),
                current.trust() == ContactTrust.BLOCKED ? ContactTrust.BLOCKED : ContactTrust.KNOWN, current.displayName(), current.notes(), now, now, 0,
                state.getAccountId(), held(state)));
        this.peers.observe(state);
        return contact;
    }

    /**
     * Resolves a peer the user interacts with directly (sending or opening mail, a direct chat, a private space
     * invitation, an accepted card) and adds it to the address book, pinning its account key.
     *
     * @param address The peer.
     * @return The peer's verified account state.
     * @throws SocialboxException With KEY_CHANGED if an existing contact's log does not extend its pin.
     */
    public AccountState remember(PeerAddress address)
    {
        PeerCache.Entry cached = this.peers.fresh(address);
        AccountState state = cached != null ? cached.state() : this.fetch(address, null);
        this.pin(state);
        this.peers.observe(state);
        return state;
    }

    /**
     * Records a peer's state verified elsewhere (for example while exporting its content) without adding it to the
     * address book. A contact's pin is checked and moved, and anyone else is only cached.
     *
     * @param state The verified state.
     * @throws SocialboxException With KEY_CHANGED if a contact's log does not extend its pin.
     */
    public void observe(AccountState state)
    {
        if(this.get(state.getAddress()) != null)
        {
            this.pin(state);
        }

        this.peers.observe(state);
    }

    /**
     * Returns the temporary cache of peers that are not contacts.
     *
     * @return The cache.
     */
    public PeerCache getPeerCache()
    {
        return this.peers;
    }

    /**
     * Checks a peer's verified account state against its pin and moves the pin forward to the newest head.
     *
     * @param state The state.
     * @return The contact.
     * @throws SocialboxException With KEY_CHANGED if the state does not extend the pinned head, or ACCOUNT_REPLACED if it
     *                            is of another account, which marks the contact replaced and revokes its grant.
     */
    public Contact pin(AccountState state)
    {
        PeerAddress address = state.getAddress();
        if(state.isEmpty())
        {
            // Nothing to pin, and a contact without an account key could never be checked again
            throw new VerificationException(VerificationException.Reason.LOG_INVALID, address + " has no account log");
        }

        Contact known = this.get(address);
        if(known != null && known.accountId() != null && !Arrays.equals(known.accountId(), state.getAccountId()))
        {
            // The contact's account was deleted, not moved: keep it as it was, marked, and take back its grant, which
            // would otherwise reach whoever holds the address now
            if(!known.isReplaced())
            {
                long now = System.currentTimeMillis();
                this.change(address, current -> current == null || current.isReplaced() || !Arrays.equals(current.accountId(), known.accountId()) ? current :
                        new Contact(current.address(), current.accountKey(), current.pins(), current.trust(), current.displayName(),
                                current.notes(), current.added(), now, current.verified(), current.accountId(), current.addresses(), now, current.gone()));
                this.revoke(address);
            }

            throw VerificationException.accountReplaced(address, state.getAccountKey());
        }

        if(known != null && known.gone() == 0 && state.getSeq() == known.logSeq() && state.extendsHead(known.logSeq(), known.logHash()))
        {
            return known;
        }

        long now = System.currentTimeMillis();
        List<TransparencyProof> receipts = this.receiptsFor(state, known, now);
        return this.change(address, contact ->
        {
            if(contact == null)
            {
                return new Contact(address, state.getAccountKey(), AccountPins.of(state, now), ContactTrust.KNOWN, null, null, now, now, 0,
                        state.getAccountId(), held(state));
            }

            if(contact.accountId() != null && !Arrays.equals(contact.accountId(), state.getAccountId()))
            {
                throw VerificationException.accountReplaced(address, state.getAccountKey());
            }

            if(!isAccepted(state, contact, now, receipts))
            {
                throw VerificationException.keyChanged(address, state.getAccountKey());
            }

            boolean same = contact.pins() != null && state.getSeq() == contact.logSeq() && Arrays.equals(state.getHash(), contact.logHash());
            return same && contact.accountId() != null && contact.gone() == 0 ? contact : new Contact(address, state.getAccountKey(), advance(contact, state, now), contact.trust(), contact.displayName(),
                    contact.notes(), contact.added(), now, contact.verified(),
                    state.getAccountId(), held(state));
        });
    }

    /**
     * Fetches the override receipts of a log that replaced entries which were final for this account. Any other log needs none, and
     * a server that gives none leaves the pin as it is.
     *
     * @param state The verified log.
     * @param contact The contact, may be null.
     * @param now The current time (ms).
     * @return The receipts signed by their domain that fit what this account knows of its history.
     */
    private List<TransparencyProof> receiptsFor(AccountState state, Contact contact, long now)
    {
        if(contact == null || isAccepted(state, contact, now, List.of()) || !Arrays.equals(contact.accountId(), state.getAccountId()))
        {
            return List.of();
        }

        try
        {
            return this.client.getReceipts(state.getAddress()).stream().filter(receipt -> receipt.head() != null && this.client.transparency().agrees(receipt.head())).toList();
        }
        catch(SocialboxException e)
        {
            return List.of();
        }
    }

    /**
     * Returns whether a contact's pin is accepted by a log that replaced entries which were final for this account. Any other log needs none, and
     * a server that gives none leaves the pin as it is.
     *
     * @param state The verified log.
     * @param contact The contact.
     * @param now The current time (ms).
     * @param receipts The receipts signed by their domain that fit what this account knows of its history.
     * @return True if the pin is accepted.
     */
    private static boolean isAccepted(AccountState state, Contact contact, long now, List<TransparencyProof> receipts)
    {
        return contact.pins() == null || AccountVerifier.isAccepted(state, contact.pins(), now, () -> receipts, head -> true);
    }

    /**
     * Advances a contact's pin to the newest head of a log that extends it, or creates one if it has none.
     *
     * @param contact The contact.
     * @param state The verified log.
     * @param now The current time (ms).
     * @return The new pin.
     */
    private static AccountPins advance(Contact contact, AccountState state, long now)
    {
        return contact.pins() == null ? AccountPins.of(state, now) : contact.pins().advance(state, now);
    }

    /**
     * Makes a contact card of an account to share, holding its address, account key and log head as this
     * account verified them.
     *
     * @param address The account.
     * @return The card.
     */
    public ContactCard card(PeerAddress address)
    {
        AccountState state = this.resolve(address);
        Contact contact = this.get(address);
        return new ContactCard(address, state.getAccountKey(), state.getSeq(), state.getHash(), contact == null ? null : contact.displayName());
    }

    /**
     * Exports a contact card as a {@code socialbox/contact} file, for sharing outside
     * Socialbox. Importing it is the same as accepting a shared card, because the importer resolves the account itself.
     *
     * @param address The account.
     * @param password A password to encrypt it, may be null.
     * @return The file's bytes.
     */
    public byte[] exportCard(PeerAddress address, String password)
    {
        return SocialboxFileFormat.of(SocialboxFileFormat.CONTACT, null, this.card(address), null).toBytes(password);
    }

    /**
     * Imports a {@code socialbox/contact} file. The card is checked like a shared one, never trusted as it is.
     *
     * @param bytes The file's bytes.
     * @param password Its password, may be null.
     * @return The contact.
     */
    public Contact importCard(byte[] bytes, String password)
    {
        return this.acceptCard(SocialboxFileFormat.fromBytes(bytes, password).require(SocialboxFileFormat.CONTACT).object(ContactCard.class));
    }

    /**
     * Checks a contact card someone shared and adds the account as a contact. The card is only a suggestion. The
     * account is resolved at its own domain, and the card is refused unless that account's log has the card's account
     * key and extends its head. An account already pinned keeps its pin (a different key stops with
     * {@link SocialboxException}, as anywhere else); the card's name is a label only, kept for new contacts.
     *
     * @param card The card.
     * @return The contact.
     * @throws SocialboxException With BAD_REQUEST if the card is malformed or does not match the account.
     */
    public Contact acceptCard(ContactCard card)
    {
        if(card == null || !card.isWellFormed())
        {
            throw new IllegalArgumentException("The contact card is malformed");
        }

        AccountState state = this.client.resolveAccountState(card.address());
        if(!state.getAccountKey().equals(card.accountKey()) || !state.extendsHead(card.logSeq(), card.logHash()))
        {
            throw new VerificationException(VerificationException.Reason.NOT_GENUINE, "The contact card does not match " + card.address() + "'s own account log");
        }

        boolean known = this.get(card.address()) != null;
        Contact contact = this.pin(state);
        this.peers.observe(state);
        if(known || card.displayName() == null)
        {
            return contact;
        }

        return this.change(card.address(), current -> current == null || current.displayName() != null ? current : new Contact(current.address(),
                current.accountKey(), current.pins(), current.trust(), card.displayName(), current.notes(),
                current.added(), System.currentTimeMillis(), current.verified(), current.accountId(), current.addresses(), current.replaced(), current.gone()));
    }
}
