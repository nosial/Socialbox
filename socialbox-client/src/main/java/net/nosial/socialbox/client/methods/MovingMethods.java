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

import java.util.HashMap;
import java.util.Arrays;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.objects.contacts.RelationshipHead;
import net.nosial.socialbox.objects.contacts.RelationshipEntry;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.classes.AccountVerifier;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.interfaces.ChallengeHandlerInterface;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.RecoveryCode;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.Contact;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.io.IOException;
import net.nosial.socialbox.client.classes.KeyRing;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MovingMethods extends AbstractMethods
{
    private static final int LIST_BATCH = 128;

    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public MovingMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Sets a new recovery key and returns its code for the user to write down. The code is shown once and never stored;
     * it outranks the account key, so it belongs offline. Without the old code, that code can still undo the change
     * within the override window, and every device is told of it.
     *
     * @param identity The account's identity.
     * @return The recovery code, 52 base32 characters in groups of four.
     */
    public String setRecoveryKey(IdentityFile identity)
    {
        return this.replaceRecoveryKey(identity.accountKeyPair());
    }

    /**
     * Sets a new recovery key with the old code, and returns the new code for the user to write down. The change is final at
     * once, because the old code signs it. A client offers this after a recovery, since the old code was typed into a device then.
     *
     * @param oldCode The code in force.
     * @return The new recovery code, 52 base32 characters in groups of four.
     */
    public String replaceRecoveryKey(String oldCode)
    {
        return this.replaceRecoveryKey(RecoveryCode.parse(oldCode).keyPair());
    }

    private String replaceRecoveryKey(SigningKeyPair signer)
    {
        RecoveryCode code = RecoveryCode.generate();
        AccountState state = this.client.resolveOwnState();
        this.client.settings().appendAccountLog(List.of(AccountLogEntry.create(state, state.getAddress(), AccountLogEntryType.RECOVERY_KEY_SET, code.publicKey(),
                null, null, signer)));
        return code.format();
    }

    /**
     * Moves the account to an address on another server and signs in there with this session's keys. The new server
     * takes the log, move included, from this device first, so the new address is held before anyone can see the move.
     * Only then is the move appended at the current server, which ends the account there and tells everyone where it
     * went. The new server tells it too and keeps trying, so an old server that is down ends the account when it comes
     * back. The sync store is restored from this device's replica, and every contact is told.
     * <p>
     * A move is final. Only the recovery code undoes it, within the override window
     * ({@link #recover(String, IdentityFile, long, Collection, ChallengeHandlerInterface)}).
     *
     * @param identity The account's identity.
     * @param newAddress The address on the new server.
     * @param handler Answers the new server's registration steps.
     * @return The client signed in at the new address; this client is left as it was.
     * @throws VerificationException With SESSION_EXCLUDED if this device lacks the account's newest root secret, which
     *                               no server could give it after the move. Nothing was sent then.
     */
    public SocialboxClient moveTo(IdentityFile identity, PeerAddress newAddress, ChallengeHandlerInterface handler)
    {
        List<AccountLogEntry> log = new ArrayList<>(this.newestLog());
        AccountState state = replay(log);
        List<byte[]> secrets = this.requireSecrets(state);
        int known = log.size();
        state = this.addSession(log, state, identity.accountKeyPair());
        log.add(AccountLogEntry.move(state, newAddress, identity.accountKeyPair()));
        List<AccountLogEntry> signed = List.copyOf(log.subList(known, log.size()));
        return this.arrive(identity.movedTo(newAddress), log, secrets, List.of(), handler, () ->
        {
            try
            {
                this.client.settings().appendAccountLog(signed);
            }
            catch(RuntimeException e)
            {
                // The new server keeps telling it, and the move stands on the new server's log until then
            }
        });
    }

    /**
     * Recovers the account with its recovery code, at an address on another server: a new account key replaces the
     * current one, and entries the account key signed from {@code overrideFrom} on (a thief's, with a stolen identity
     * file) are replaced when within the override window. The given sessions are revoked at the new server, in a
     * generation without them.
     *
     * @param recoveryCode The recovery code.
     * @param identity The identity of the account (its key may be stolen or lost), for its creation time and origin.
     * @param newAddress The address on the new server.
     * @param overrideFrom The seq of the first entry to replace, or -1 to keep the whole log.
     * @param revoke The signing keys of sessions to revoke.
     * @param handler Answers the new server's registration steps.
     * @return The new identity, which the user exports again, and the client signed in at the new address.
     */
    public Recovered recover(String recoveryCode, IdentityFile identity, PeerAddress newAddress, long overrideFrom, Collection<TypedKey> revoke,
                             ChallengeHandlerInterface handler)
    {
        Branch branch = this.branch(recoveryCode, identity, overrideFrom);
        List<byte[]> secrets = this.requireSecrets(branch.state());
        List<AccountLogEntry> log = new ArrayList<>(branch.log());
        log.add(branch.rotate());
        AccountState state = this.addSession(log, branch.state().apply(branch.rotate()), branch.identity().accountKeyPair());
        log.add(AccountLogEntry.move(state, newAddress, branch.recovery()));
        IdentityFile next = branch.identity().movedTo(newAddress);
        return new Recovered(next, this.arrive(next, log, secrets, revoke, handler, null));
    }

    /**
     * Recovers the account with its recovery code at the server it was at before the entries it replaces. This undoes
     * what a thief signed with a stolen identity file, and it undoes a move, whoever made it, within the override
     * window. The server the move went to is told, and ends the account there. It needs no working session, since the
     * account may have none left at that server.
     *
     * @param recoveryCode The recovery code.
     * @param identity The identity of the account (its key may be stolen or lost), for its creation time and origin.
     * @param overrideFrom The seq of the first entry to replace, which is the move's to undo a move, or -1 to keep the
     *                     whole log.
     * @param revoke The signing keys of sessions to revoke.
     * @param handler Answers the server's sign-in steps, such as second factors. A password is not among them. The
     *                recovery removes it, and the user sets one again.
     * @return The new identity, which the user exports again, and the client signed in at the server.
     * @throws SocialboxException With ACCOUNT_LOG_INVALID if the server refuses, past the override window for example.
     */
    public Recovered recover(String recoveryCode, IdentityFile identity, long overrideFrom, Collection<TypedKey> revoke, ChallengeHandlerInterface handler)
    {
        SessionIdentity session = this.requireSession();
        Branch branch = this.branch(recoveryCode, identity, overrideFrom);
        AccountState state = branch.state();
        PeerAddress address = state.getAddress();
        List<byte[]> secrets = this.secrets(state);
        while(!secrets.isEmpty() && secrets.getLast() == null)
        {
            secrets.removeLast();
        }

        int generations = state.getGenerations().size();
        if(secrets.isEmpty() && generations > 0)
        {
            throw excluded();
        }

        SyncCryptography.GenerationDraft draft = SyncCryptography.draftGeneration(state.getOrigin(), state, List.of(branch.rotate()), Set.copyOf(revoke),
                secrets.isEmpty() ? null : secrets.getLast(), secrets.size() < generations ? secrets.size() : 0, branch.identity().accountKeyPair(),
                this.publishedBoxKeys(), false, Map.of());
        try(SocialboxClient anonymous = SocialboxClient.builder().resolver(this.client.getResolver()).server(address.domain()).connect())
        {
            anonymous.settings().appendAccountLog(address, draft.entries(), draft.boxes(), draft.link(), List.of());
        }

        SocialboxClient recovered = SocialboxClient.builder()
                .resolver(this.client.getResolver())
                .identity(branch.identity())
                .session(new SessionIdentity(address, session.signingKeyPair(), session.kexKeyPair()))
                .keeping(this.heldKeys(state, secrets), this.client.getBoxKeys())
                .connect();
        try
        {
            if(recovered.getSessionState().flags().contains(SessionFlag.VER_PASSWORD))
            {
                // The old account key went into the password, so the user sets one again
                recovered.settings().deletePassword(branch.recovery());
            }

            if(handler != null)
            {
                recovered.completeChallenges(handler);
            }
            else
            {
                recovered.logSessionIfOnlyChallenge();
            }
        }
        catch(RuntimeException e)
        {
            recovered.close();
            throw e;
        }

        // The generation was started without a signed in session, so what the account keeps is sealed under it now
        recovered.requireKeyRing();
        try
        {
            recovered.sync().pull();
        }
        catch(VerificationException e)
        {
            if(!e.is(VerificationException.Reason.INTEGRITY))
            {
                throw e;
            }

            // The thief's devices wrote under generations that are void now
            recovered.sync().repair(this.replica());
        }

        recovered.sync().reseal();
        revokeAll(recovered, branch.identity(), revoke);
        if(!branch.replaced().equals(address))
        {
            // Contacts followed the move that was undone
            recovered.resolveOwnState();
            announce(recovered, recovered.getOwnLog());
        }

        return new Recovered(branch.identity(), recovered);
    }

    /**
     * Returns what the account key alone changed about who controls the account, a new recovery key or a move, and the
     * recovery code may still undo. A client shows these when the user did not make them, and gives the {@code seq} of the
     * first one to {@link #recover(String, IdentityFile, long, Collection, ChallengeHandlerInterface)}. It needs no session, so
     * it also works on a device a thief signed out. What this device had not seen before is always listed, whatever
     * time it claims.
     *
     * @return The entries, oldest first.
     */
    public List<AccountLogEntry> undoable()
    {
        List<AccountLogEntry> held = this.requireLog();
        List<AccountLogEntry> shown = this.shownLog(held);
        List<AccountState.Mark> marks = replay(shown).getMarks();
        // Nothing before the first recovery key can be undone, and neither can setting it
        long first = shown.stream().filter(entry -> entry.type() == AccountLogEntryType.RECOVERY_KEY_SET).mapToLong(AccountLogEntry::seq).findFirst().orElse(Long.MAX_VALUE);
        long since = System.currentTimeMillis() - ProtocolConstant.OVERRIDE_WINDOW.getValue();
        return shown.stream().filter(entry -> entry.seq() > first && (entry.type() == AccountLogEntryType.RECOVERY_KEY_SET || entry.type() == AccountLogEntryType.MOVE) &&
                !marks.get((int) entry.seq()).recovery() && (entry.seq() > held.getLast().seq() || entry.time() > since)).toList();
    }

    /**
     * What a recovery keeps of the log and how it goes on.
     *
     * @param replaced The account's address before the recovery.
     * @param log The entries kept.
     * @param state Their state.
     * @param identity The new identity, at the kept state's address.
     * @param rotate The entry that makes it the account's, signed by the recovery key.
     * @param recovery The recovery key.
     */
    private record Branch(PeerAddress replaced, List<AccountLogEntry> log, AccountState state, IdentityFile identity, AccountLogEntry rotate, SigningKeyPair recovery)
    {
    }

    /**
     * Creates a new branch for a recovery.
     *
     * @param recoveryCode The recovery code.
     * @param identity The new identity.
     * @param overrideFrom The sequence number from which to override.
     * @return The new branch.
     */
    private Branch branch(String recoveryCode, IdentityFile identity, long overrideFrom)
    {
        SigningKeyPair recovery = RecoveryCode.parse(recoveryCode).keyPair();
        List<AccountLogEntry> newest = this.newestLog();
        int keep = overrideFrom < 0 ? newest.size() : (int) Math.min(newest.size(), overrideFrom);
        if(keep == 0)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A recovery replaces entries after the genesis");
        }

        List<AccountLogEntry> log = newest.subList(0, keep);
        AccountState state = replay(log);
        if(!recovery.publicKey().equals(state.getRecoveryKey()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The code is not this account's recovery key");
        }

        IdentityFile next = new IdentityFile(state.getAddress(), SigningKeyPair.generate(), identity.created(), System.currentTimeMillis(), null, null,
                null, state.getOrigin());
        AccountLogEntry rotate = AccountLogEntry.create(state, state.getAddress(), AccountLogEntryType.ACCOUNT_KEY_ROTATE, next.accountKeyPair().publicKey(),
                next.accountKexKeyPair().publicKey(), null, recovery);
        return new Branch(replay(newest).getAddress(), log, state, next, rotate, recovery);
    }

    /**
     * Returns the root secrets of a log's generations, fetching newer ones while the server answers. Secrets of later
     * generations, which a recovery makes void, are left out.
     *
     * @param state The state of the log.
     * @return The secrets this device has, oldest first, verified against the log.
     */
    private List<byte[]> secrets(AccountState state)
    {
        List<byte[]> secrets;
        try
        {
            secrets = this.client.requireKeyRing().getSecrets();
        }
        catch(RuntimeException e)
        {
            // The server is gone, or a thief left this session out; what the device holds may be enough
            secrets = this.client.peekKeyRing().getSecrets();
        }

        List<byte[]> kept = new ArrayList<>(secrets.subList(0, Math.min(secrets.size(), state.getGenerations().size())));
        SyncCryptography.verifySecrets(state, kept);
        return kept;
    }

    /**
     * Returns the root secrets of all of a log's generations. A new server holds no key boxes, so what a device lacks
     * when it moves is lost.
     *
     * @param state The state of the log.
     * @return The secrets this device has, oldest first, verified against the log.
     * @throws VerificationException With SESSION_EXCLUDED if this device lacks the account's newest root
     */
    private List<byte[]> requireSecrets(AccountState state)
    {
        List<byte[]> secrets = this.secrets(state);
        if(secrets.size() < state.getGenerations().size())
        {
            throw excluded();
        }

        return secrets;
    }

    /**
     * Returns the newest box keys the account's sessions published, as far as this device knows them.
     *
     * @return The box keys, by generation.
     */
    private Map<TypedKey, TypedKey> publishedBoxKeys()
    {
        try
        {
            return this.client.publishedBoxKeys(true);
        }
        catch(RuntimeException e)
        {
            // The server is gone, or a thief left this session out
            return this.client.publishedBoxKeys(false);
        }
    }

    /**
     * Returns the keys this device holds of the generations a log lists, for the client that goes on with the account.
     *
     * @param state The state of the log.
     * @param secrets The root secrets of the generations.
     * @return The key ring.
     */
    private KeyRing heldKeys(AccountState state, List<byte[]> secrets)
    {
        Map<Long, byte[]> vaults = this.client.peekKeyRing().getVaults();
        vaults.keySet().removeIf(generation -> generation > Math.min(secrets.size(), state.getGenerations().size()));
        return new KeyRing(state.getOrigin(), secrets, null, vaults);
    }

    /**
     * Adds this device's session to a log that does not know it, as when only the identity file opened the account. The new server
     * takes a log only from one of its sessions.
     *
     * @param log The log to add to.
     * @param state The state of the log.
     * @param accountKey The account key to sign the addition with.
     * @return The state after the addition.
     */
    private AccountState addSession(List<AccountLogEntry> log, AccountState state, SigningKeyPair accountKey)
    {
        SessionIdentity session = this.requireSession();
        if(state.getSessionStatus(session.signingKeyPair().publicKey()) != SessionStatus.NOT_FOUND)
        {
            return state;
        }

        AccountLogEntry add = AccountLogEntry.create(state, state.getAddress(), AccountLogEntryType.SESSION_ADD, session.signingKeyPair().publicKey(),
                session.kexKeyPair().publicKey(), null, accountKey);
        log.add(add);
        return state.apply(add);
    }

    /**
     * Returns a VerificationException with SESSION_EXCLUDED, for when this device lacks the account's newest root secret.
     *
     * @return The exception.
     */
    private static VerificationException excluded()
    {
        return new VerificationException(VerificationException.Reason.SESSION_EXCLUDED, "This device lacks the account's newest root secret; use another device of the account");
    }

    /**
     * Returns the signed-in session of this client, or throws if there is none.
     *
     * @return The session.
     */
    private SessionIdentity requireSession()
    {
        SessionIdentity session = this.client.getSessionIdentity();
        if(session == null)
        {
            throw new SocialboxException(StandardError.UNAUTHORIZED, "Moving needs a signed in session of the account");
        }

        return session;
    }

    /**
     * Revokes the sessions a recovery names as taken. Those the recovery made void already are left out.
     *
     * @param client The client signed in at the new server.
     * @param identity The identity of the account at the new server, to sign the revocations.
     * @param revoke The signing keys of sessions to revoke.
     * @throws SocialboxException If the client has no signed-in session.
     */
    private static void revokeAll(SocialboxClient client, IdentityFile identity, Collection<TypedKey> revoke)
    {
        for(TypedKey key : revoke)
        {
            if(client.resolveOwnState().getSessionStatus(key) == SessionStatus.ACTIVE)
            {
                client.revokeSession(identity, key, true);
            }
        }
    }

    /**
     * An identity and client after a recovery.
     *
     * @param identity The new identity, to export again.
     * @param client The client signed in at the new address.
     */
    public record Recovered(IdentityFile identity, SocialboxClient client)
    {
    }

    /**
     * Completes arrival at the account's new address by creating a connected client with the supplied identity, importing
     * the account log and local secrets, revoking the given session keys, generating a fresh root secret, restoring the local
     * sync replica when available, and announcing the move to contacts.
     *
     * @param identity The identity for the account at its new address.
     * @param log The account log to import and use as proof of the move.
     * @param secrets The root secrets of every generation of the log.
     * @param revoke The session signing keys to revoke at the new server.
     * @param handler Answers the new server's registration or challenge steps.
     * @param imported Runs once the new server holds the log, before anything else, null for nothing.
     * @return The client signed in at the moved account's new address.
     * @throws SocialboxException If the current client has no signed-in session.
     */
    private SocialboxClient arrive(IdentityFile identity, List<AccountLogEntry> log, List<byte[]> secrets, Collection<TypedKey> revoke,
                                   ChallengeHandlerInterface handler, Runnable imported)
    {
        SessionIdentity session = this.requireSession();
        SyncMethods.Replica replica = this.replica();
        SocialboxClient moved = SocialboxClient.builder()
                .resolver(this.client.getResolver())
                .identity(identity)
                .session(new SessionIdentity(identity.address(), session.signingKeyPair(), session.kexKeyPair()))
                .importing(log, this.client.getOwnReceipts().stream().filter(receipt -> receipt.seq() < log.size() && Arrays.equals(receipt.hash(),
                        log.get((int) receipt.seq()).hash())).toList(), secrets, Map.of())
                .keeping(this.heldKeys(replay(log), secrets), this.client.getBoxKeys())
                .challengeHandler(handler)
                .connect();
        if(imported != null)
        {
            imported.run();
        }

        if(replica != null && !replica.collections().isEmpty())
        {
            // The lists come first, so nobody blocked or revoked gets through while the rest is brought over. All of it comes before
            // any new generation, since starting one seals what the account keeps again
            SyncMethods.Replica brought = this.bringLists(moved, replica);
            moved.sync().restore(brought);
            Map<String, byte[]> relationships = brought.collections().getOrDefault(ContactsMethods.RELATIONSHIPS, Map.of());
            if(relationships.containsKey(ContactsMethods.REACH_KEY))
            {
                moved.settings().setReachKey(relationships.get(ContactsMethods.REACH_KEY));
            }

            moved.contacts().restoreBlocks();
        }

        revokeAll(moved, identity, revoke);
        moved.rotateRootSecret(List.of());

        announce(moved, log);
        return moved;
    }

    /**
     * Hands the new server the account's block and revocation lists as its sessions signed them. A list this device does not have
     * up to the pinned head starts over instead. Without the revocations the old reach key is not brought either, so a revoked
     * pass never works again, and contacts are given new passes when this account next writes to them.
     *
     * @return The replica without what no longer holds at the new server.
     */
    private SyncMethods.Replica bringLists(SocialboxClient moved, SyncMethods.Replica replica)
    {
        Map<String, Map<String, byte[]>> collections = new HashMap<>(replica.collections());
        Map<String, byte[]> relationships = new HashMap<>(collections.getOrDefault(ContactsMethods.RELATIONSHIPS, Map.of()));
        byte[] kept = relationships.get(ContactsMethods.BLOCK_SALT);
        if(kept != null)
        {
            // The account's files are named under it too, so it goes along whether or not there is a list
            try
            {
                moved.contacts().importRelationships(List.of(), kept);
            }
            catch(TransportException e)
            {
                throw e;
            }
            catch(SocialboxException e)
            {
                // The new server keeps its own, and the block list starts over below
            }
        }

        for(boolean blockList : new boolean[]{true, false})
        {
            String pinName = blockList ? ContactsMethods.PIN_BLOCKS : ContactsMethods.PIN_REVOCATIONS;
            byte[] pinned = relationships.get(pinName);
            if(pinned == null)
            {
                continue;
            }

            RelationshipHead pin = Codec.decode(Encoding.MSGPACK, pinned, RelationshipHead.class);
            List<RelationshipEntry> entries = this.client.contacts().keptEntries(blockList);
            byte[] salt = blockList ? relationships.get(ContactsMethods.BLOCK_SALT) : null;
            boolean whole = entries.size() > pin.seq() && Arrays.equals(entries.get((int) pin.seq()).hash(), pin.hash()) && (!blockList || salt != null);
            try
            {
                for(int from = 0; whole && from < entries.size(); from += LIST_BATCH)
                {
                    moved.contacts().importRelationships(entries.subList(from, Math.min(entries.size(), from + LIST_BATCH)), salt);
                }
            }
            catch(TransportException e)
            {
                throw e;
            }
            catch(SocialboxException e)
            {
                whole = false;
            }

            if(!whole)
            {
                relationships.remove(pinName);
                if(!blockList)
                {
                    relationships.remove(ContactsMethods.REACH_KEY);
                    collections.replace(ContactsMethods.ISSUED, Map.of());
                    collections.replace(ContactsMethods.LINKS, Map.of());
                }
            }
        }

        collections.put(ContactsMethods.RELATIONSHIPS, relationships);
        return new SyncMethods.Replica(collections, replica.heads(), replica.updated());
    }

    /**
     * Announces the account move to the moved account's distinct contact addresses by sending account-moved inbox messages
     * in batches. Contacts that cannot be reached are ignored and may learn of the move later through other communication.
     *
     * @param moved The client signed in at the moved account.
     * @param log The account log to include as proof of the move.
     */
    private static void announce(SocialboxClient moved, List<AccountLogEntry> log)
    {
        List<PeerAddress> to = moved.contacts().list().stream().map(Contact::address).distinct().toList();
        for(int from = 0; from < to.size(); from += 64)
        {
            try
            {
                moved.inbox().send(new MailDraft(InboxMessageType.ACCOUNT_MOVED, to.subList(from, Math.min(to.size(), from + 64)), null, null, null,
                        null, Codec.toMap(new Moved(log)), null, null, null, null, null));
            }
            catch(RuntimeException e)
            {
                // A contact whose server is gone learns of the move when it next hears from this account
            }
        }
    }

    /**
     * The content of a {@code core.moved} message.
     *
     * @param log The account's log, ending in the move.
     */
    public record Moved(List<AccountLogEntry> log)
    {
    }

    /**
     * Returns this device's sync replica, using the current in-memory replica when it contains collections and otherwise
     * attempting to load the stored replica.
     *
     * @return The available sync replica, or {@code null} if the stored replica cannot be loaded.
     */
    private SyncMethods.Replica replica()
    {
        SyncMethods.Replica replica = this.client.sync().replica();
        if(!replica.collections().isEmpty())
        {
            return replica;
        }

        try
        {
            return this.client.sync().loadReplica();
        }
        catch(IOException e)
        {
            return null;
        }
    }

    /**
     * Returns the account log as the current server has it, so that a move leaves out nothing another device added and
     * no entry is signed twice at one place. When the server is gone or sends no valid log, this device's copy stands.
     *
     * @return The newest account log this device can get.
     * @throws SocialboxException If the server gives none and this device holds no copy.
     */
    private List<AccountLogEntry> newestLog()
    {
        List<AccountLogEntry> held = this.client.getOwnLog();
        try
        {
            this.client.invalidateOwnState();
            this.client.fetchOwnState();
            return this.requireLog();
        }
        catch(RuntimeException e)
        {
            try
            {
                // A thief may have ended this session, but the server still shows the log to who knew it
                return this.shownLog(held);
            }
            catch(RuntimeException unreachable)
            {
                if(held.isEmpty())
                {
                    throw e;
                }

                return held;
            }
        }
    }

    /**
     * Returns the account's log as its last server shows it without a session. It works on a device a thief signed out.
     *
     * @param held This device's copy, whose head proves it knew the account.
     */
    private List<AccountLogEntry> shownLog(List<AccountLogEntry> held)
    {
        AccountState known = replay(held);
        PeerAddress address = known.getAddress();
        try(SocialboxClient anonymous = SocialboxClient.builder().resolver(this.client.getResolver()).server(address.domain()).connect())
        {
            List<AccountLogEntry> shown = new ArrayList<>();
            AccountState state = AccountVerifier.replay(AccountState.empty(held.getFirst().address()),
                    (asked, after) -> anonymous.getAccountLog(address, after, null, known.getHead(), null), Long.MAX_VALUE, shown::addAll);
            if(AccountVerifier.resolve(known, state) == AccountVerifier.Fork.EQUIVOCATION)
            {
                throw new VerificationException(VerificationException.Reason.LOG_FORKED, "The server shows another log than this device knows");
            }

            return shown;
        }
    }

    /**
     * Returns this device's local copy of the account log.
     *
     * @return The account log held by this device.
     * @throws SocialboxException If this device holds no copy of the account log.
     */
    private List<AccountLogEntry> requireLog()
    {
        List<AccountLogEntry> log = this.client.getOwnLog();
        if(log.isEmpty())
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "This device holds no copy of the account's log; open the local history first");
        }

        return log;
    }

    /**
     * Replays an account log into the corresponding account state, using the address from the first log entry as the
     * account address.
     *
     * @param log The account log to replay.
     * @return The account state produced from the log.
     */
    private static AccountState replay(List<AccountLogEntry> log)
    {
        return AccountState.replay(log.getFirst().address(), log);
    }
}
