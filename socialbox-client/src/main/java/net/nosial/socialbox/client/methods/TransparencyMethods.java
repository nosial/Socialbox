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

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.client.objects.TransparencyConflict;
import net.nosial.socialbox.classes.cryptography.MerkleLog;
import net.nosial.socialbox.classes.cryptography.Transparency;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Witness;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.transparency.TransparencyHead;
import net.nosial.socialbox.objects.transparency.TransparencyProof;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.UnaryOperator;

public final class TransparencyMethods extends AbstractMethods
{
    public static final String HEADS = FunctionSet.CORE.collection("transparency");
    private static final long SHARE_INTERVAL = 600_000L;
    private static final long COMPARE_INTERVAL = 86_400_000L;
    private static final int CHECK_ATTEMPTS = 3;
    private static final long CHECK_PAUSE = 50;

    private final Map<String, TransparencyHead> seen = new ConcurrentHashMap<>();
    private final Set<String> unshared = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean sharing = new AtomicBoolean();
    private volatile long shared = System.currentTimeMillis();
    private final Map<String, Long> compared = new ConcurrentHashMap<>();
    private final Map<String, TransparencyConflict> conflicts = new ConcurrentHashMap<>();

    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public TransparencyMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Checks that an account's verified log is the one its domain commits to, and remembers the domain's head.
     *
     * @param peer The account.
     * @param state Its replayed log.
     * @param reload Replays the log forward from a state, reading only newer entries.
     * @return The state the domain commits to, which is the given one or a newer one.
     * @throws VerificationException With TRANSPARENCY if the domain committed to another log or its head does not
     *                               extend the last one seen.
     */
    public AccountState check(PeerAddress peer, AccountState state, UnaryOperator<AccountState> reload)
    {
        if(!peer.domain().equals(this.client.getDomain()) && this.client.originOf(peer.domain()) == this.client)
        {
            return state;
        }

        for(int attempt = 1; ; attempt++)
        {
            TransparencyHead known = this.known(peer.domain());
            TransparencyProof proof = this.client.originOf(peer.domain()).call(StandardMethod.TRANSPARENCY_GET_PROOF, parameters("peer", peer,
                    "known_size", known == null ? null : known.size(), "known", state.getHead()), TransparencyProof.class);
            if(!Transparency.verify(proof, peer, known == null ? 0 : known.size(), known == null ? null : known.historyRoot()) ||
                    !this.client.getResolver().isTrustedKey(peer.domain(), proof.head().hostKey()))
            {
                throw new VerificationException(VerificationException.Reason.TRANSPARENCY, peer.domain() + " gave a transparency proof that does not hold");
            }

            AccountLogHead head = state.getHead();
            if(proof.seq() == head.seq() && Arrays.equals(proof.hash(), head.hash()))
            {
                this.remember(proof.head());
                this.shareIfDue();
                if(peer.domain().equals(this.client.getDomain()))
                {
                    this.compareIfDue(peer.domain());
                }

                return state;
            }

            if(proof.seq() == head.seq() || attempt >= CHECK_ATTEMPTS)
            {
                throw new VerificationException(VerificationException.Reason.TRANSPARENCY, peer.domain() + " committed to another account log of " + peer);
            }

            if(proof.seq() > head.seq())
            {
                state = reload.apply(state);
            }
            else
            {
                pause(peer, attempt);
            }
        }
    }

    /**
     * Waits for the server to commit an append the log already shows.
     */
    private static void pause(PeerAddress peer, int attempt)
    {
        try
        {
            Thread.sleep(CHECK_PAUSE * attempt);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new VerificationException(VerificationException.Reason.TRANSPARENCY, peer.domain() + " committed to another account log of " + peer);
        }
    }

    /**
     * Returns the newest head this account saw of a domain: by this device, or by another one of the account's devices
     * as last pulled from the sync store ({@link #onSynced(Map)}). Never makes a call.
     *
     * @param domain The domain.
     * @return The head, null if none.
     */
    public TransparencyHead known(String domain)
    {
        return this.seen.get(domain);
    }

    /**
     * Takes in the heads the account's devices shared, keeping the newer of each. Called by the sync store once it
     * caught up, with the {@link #HEADS} records it holds.
     *
     * @param values The shared heads by domain.
     */
    public void onSynced(Map<String, byte[]> values)
    {
        values.forEach((domain, value) ->
        {
            try
            {
                TransparencyHead head = Codec.decode(Encoding.MSGPACK, value, TransparencyHead.class);
                // Any session of the account can write this record, so only a head its domain signed with a trusted key counts
                if(head != null && domain.equals(head.domain()) && head.verifySignature() && this.client.getResolver().isTrustedKey(domain, head.hostKey()))
                {
                    this.seen.merge(domain, head, TransparencyMethods::newer);
                }
            }
            catch(RuntimeException ignored)
            {
                // A record that does not decode shares nothing, and this device's own view still counts
            }
        });
    }

    /**
     * Drops what this device saw of a domain whose server started over, since the new one keeps another history.
     *
     * @param domain The domain.
     */
    public void startOver(String domain)
    {
        this.seen.remove(domain);
        this.unshared.remove(domain);
        this.compared.remove(domain);
        this.conflicts.remove(domain);
    }

    /**
     * Returns the proof that a domain showed this account another history than it showed others.
     *
     * @param domain The domain.
     * @return The two heads, null if none was found.
     */
    public TransparencyConflict conflict(String domain)
    {
        return this.conflicts.get(domain);
    }

    /**
     * Compares a domain's history with the one other servers were shown, in the background and at most once a day, so nothing
     * waits for it. Called for a contact's domain only once the home server delivered mail from it, since asking tells the home server
     * that this account cares about the domain.
     *
     * @param domain The domain.
     */
    public void compareIfDue(String domain)
    {
        if(this.isDue(domain, COMPARE_INTERVAL))
        {
            Thread.ofVirtual().name("socialbox-transparency-compare").start(() -> this.compare(domain));
        }
    }

    /**
     * Compares a domain's history at once after a peer said it saw another one, unless that was just done.
     *
     * @param domain The domain.
     * @return The proof that the domain showed two histories, null if there is none.
     */
    public TransparencyConflict compareAgain(String domain)
    {
        return this.isDue(domain, SHARE_INTERVAL) ? this.compare(domain) : this.conflict(domain);
    }

    /**
     * Compares the head this account holds of a domain with the ones other servers hold. This account's own domain is
     * compared with what the servers it is signed in to right now were shown, any other with what the home server was shown.
     *
     * @param domain The domain.
     * @return The proof that the domain showed two histories, null if there is none.
     */
    public TransparencyConflict compare(String domain)
    {
        TransparencyHead held = this.known(domain);
        if(held == null)
        {
            return this.conflict(domain);
        }

        this.compared.put(domain, System.currentTimeMillis());
        for(SocialboxClient asked : domain.equals(this.client.getDomain()) ? this.client.connectedRemotes() : List.of(this.client))
        {
            try
            {
                TransparencyHead other = asked.call(StandardMethod.TRANSPARENCY_GET_HEAD, parameters("domain", domain), TransparencyHead.class);
                if(other != null && domain.equals(other.domain()) && other.verifySignature() && this.client.getResolver().isTrustedKey(domain, other.hostKey()) &&
                        this.client.getResolver().isTrustedKey(domain, held.hostKey()) && !this.isConsistent(held, other.size(), other.historyRoot()))
                {
                    this.conflicts.put(domain, new TransparencyConflict(held, other));
                }
            }
            catch(RuntimeException ignored)
            {
                // No answer is no verdict, and the next comparison asks again
            }
        }

        return this.conflict(domain);
    }

    private boolean isDue(String domain, long interval)
    {
        Long last = this.compared.get(domain);
        return this.client.getSessionIdentity() != null && this.known(domain) != null && (last == null || System.currentTimeMillis() - last >= interval) &&
                (!domain.equals(this.client.getDomain()) || !this.client.connectedRemotes().isEmpty());
    }

    /**
     * Remembers a transparency head for a domain if it is newer or larger than the one previously seen.
     * <p>
     * The method checks if a previously recorded head exists for the given domain and compares its size to the size
     * of the provided head. If the previous head's size is greater than or equal to the provided head's size, the method does
     * nothing. Otherwise, it updates the record of seen domains with the provided head and marks the domain as unshared.
     *
     * @param head The transparency head to remember. It contains information about a domain's transparency state.
     */
    private void remember(TransparencyHead head)
    {
        TransparencyHead previous = this.seen.get(head.domain());
        if(previous != null && previous.size() >= head.size())
        {
            return;
        }

        this.seen.put(head.domain(), head);
        this.unshared.add(head.domain());
    }

    /**
     * Shares the heads that grew since the last share, when it is due. It runs in the background because the share
     * writes to the sync store, which resolves the account's log, so it must not run inside a check.
     */
    private void shareIfDue()
    {
        if(this.unshared.isEmpty() || System.currentTimeMillis() - this.shared < SHARE_INTERVAL || this.client.getSessionIdentity() == null ||
                !this.sharing.compareAndSet(false, true))
        {
            return;
        }

        Thread.ofVirtual().name("socialbox-transparency-share").start(() ->
        {
            try
            {
                for(String domain : List.copyOf(this.unshared))
                {
                    TransparencyHead head = this.seen.get(domain);
                    this.unshared.remove(domain);
                    if(head == null)
                    {
                        continue;
                    }

                    try
                    {
                        this.client.sync().update(HEADS, domain, value ->
                        {
                            TransparencyHead current = value == null ? null : Codec.decode(Encoding.MSGPACK, value, TransparencyHead.class);
                            return current != null && current.size() >= head.size() && this.client.getResolver().isTrustedKey(domain, current.hostKey()) ? value : Codec.encode(Encoding.MSGPACK, head);
                        });
                    }
                    catch(RuntimeException e)
                    {
                        this.unshared.add(domain);
                        throw e;
                    }
                }

                this.shared = System.currentTimeMillis();
            }
            catch(RuntimeException ignored)
            {
                // Kept on this device and shared with a later check
            }
            finally
            {
                this.sharing.set(false);
            }
        });
    }

    /**
     * Compares two transparency heads and returns the one with the larger size.
     * If both heads have the same size, the first head is returned.
     *
     * @param a The first transparency head to compare.
     * @param b The second transparency head to compare.
     * @return The transparency head with the larger size, or the first head if sizes are equal.
     */
    private static TransparencyHead newer(TransparencyHead a, TransparencyHead b)
    {
        return a.size() >= b.size() ? a : b;
    }

    /**
     * Returns what this account sees, for a sealed object it sends to a peer.
     *
     * @param peer The recipient.
     * @param peerState The recipient's log as this account holds it, null if none.
     * @return The witness.
     */
    public Witness witness(PeerAddress peer, AccountState peerState)
    {
        PeerAddress self = this.client.requireAddress();
        TransparencyHead own = this.known(self.domain());
        TransparencyHead theirs = this.known(peer.domain());
        return new Witness(this.client.resolveOwnState().getHead(), peerState == null || peerState.isEmpty() ? null : peerState.getHead(),
                own == null ? 0 : own.size(), own == null ? null : own.historyRoot(), theirs == null ? 0 : theirs.size(),
                theirs == null ? null : theirs.historyRoot());
    }

    /**
     * Compares what an author saw with what this account sees. The witness is only the author's word,
     * so a disagreement says one of them lies without proving which.
     *
     * @param author The author.
     * @param witness What the author saw.
     * @param authorState The author's log as this account holds it.
     * @return Why the views disagree, null if they agree.
     */
    public String disagreement(PeerAddress author, Witness witness, AccountState authorState)
    {
        if(witness == null)
        {
            return null;
        }

        AccountState state = authorState;
        if(witness.author().seq() > state.getSeq())
        {
            state = this.client.resolveAccountState(author);
        }

        if(!state.extendsHead(witness.author().seq(), witness.author().hash()))
        {
            return author + " says it holds an account log that " + author.domain() + " does not show, so one of them is lying";
        }

        PeerAddress self = this.client.requireAddress();
        if(witness.peer() != null)
        {
            AccountState own = this.client.resolveOwnState();
            if(!own.extendsHead(witness.peer().seq(), witness.peer().hash()))
            {
                return author + " says " + self.domain() + " showed it an account log of this account that this account never wrote, so one of them is lying";
            }
        }

        String split = this.history(author.domain(), witness.authorSize(), witness.authorRoot());
        return split != null ? split : this.history(self.domain(), witness.peerSize(), witness.peerRoot());
    }

    /**
     * Returns whether a domain's history of some size and the one of a head it signed are one history. The domain has to
     * prove it, and one that refuses to is not believed.
     *
     * @throws SocialboxException If the domain does not answer, which is no verdict.
     */
    public boolean isConsistent(TransparencyHead head, long size, byte[] root)
    {
        if(size == head.size())
        {
            return Arrays.equals(root, head.historyRoot());
        }

        long from = Math.min(size, head.size());
        long to = Math.max(size, head.size());
        try
        {
            List<byte[]> proof = List.of(this.client.originOf(head.domain()).call(StandardMethod.TRANSPARENCY_GET_CONSISTENCY, parameters("from", from, "to", to),
                    byte[][].class));
            return MerkleLog.verifyConsistency(from, to, size < head.size() ? root : head.historyRoot(), size < head.size() ? head.historyRoot() : root, proof);
        }
        catch(SocialboxException e)
        {
            if(e.is(StandardError.NOT_FOUND) || e.is(StandardError.RPC_INVALID_ARGUMENTS))
            {
                return false;
            }

            throw e;
        }
        catch(IllegalArgumentException e)
        {
            return false;
        }
    }

    /**
     * Returns whether a head an override receipt carries was signed by its domain and fits the head this account holds of it. A
     * smaller history never has a later time, so a receipt that was dated back contradicts what this account saw meanwhile.
     *
     * @param head The head, with a valid signature.
     * @return True if it fits, or if this account never held a head of that domain. False if the domain does not answer, since
     *         nothing shows then that its histories agree.
     */
    public boolean agrees(TransparencyHead head)
    {
        try
        {
            TransparencyHead held = this.known(head.domain());
            return this.client.getResolver().wasTrustedKey(head.domain(), head.hostKey(), head.time()) && (held == null || (Transparency.isOrdered(held, head) &&
                    this.isConsistent(held, head.size(), head.historyRoot())));
        }
        catch(SocialboxException e)
        {
            return false;
        }
    }

    /**
     * Verifies the consistency of a domain's transparency history with the known history.
     * <p>
     * This method checks whether the `root` of the transparency log with the specified `size` matches
     * or is consistent with the previously known transparency history of the domain. If the histories are
     * inconsistent, it returns an error message indicating the inconsistency. Otherwise, it returns `null`.
     * <p>
     * Consistency is verified by comparing the roots or by retrieving and verifying a consistency proof
     * for the given range.
     *
     * @param domain The domain whose transparency history is being checked.
     * @param size The size (number of entries) of the transparency log for the domain.
     * @param root The root of the transparency log (cryptographically representing the log's state).
     * @return An error message if the histories are inconsistent, or `null` if they are consistent.
     */
    private String history(String domain, long size, byte[] root)
    {
        TransparencyHead known = this.known(domain);
        if(root == null || known == null)
        {
            return null;
        }

        return this.isConsistent(known, size, root) ? null : "The transparency history of " + domain + " that the sender says it saw does not fit the one this account holds, so the sender or " +
                domain + " is lying";
    }
}
