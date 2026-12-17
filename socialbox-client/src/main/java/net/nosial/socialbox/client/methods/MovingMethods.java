package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.interfaces.ChallengeHandlerInterface;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.Contact;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MovingMethods extends AbstractMethods
{
    private static final int SEED_LENGTH = 32;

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
     * it outranks the account key, so it belongs offline.
     *
     * @param identity The account's identity.
     * @return The recovery code, 52 base32 characters in groups of four.
     */
    public String setRecoveryKey(IdentityFile identity)
    {
        byte[] seed = new byte[SEED_LENGTH];
        new SecureRandom().nextBytes(seed);
        SigningKeyPair recovery = Cryptography.signingKeyPairFromSeed(seed);
        AccountState state = this.client.resolveOwnState();
        this.client.settings().appendAccountLog(List.of(AccountLogEntry.create(state, state.getAddress(), AccountLogEntryType.RECOVERY_KEY_SET,
                recovery.publicKey(), null, null, identity.accountKeyPair())));
        return formatCode(seed);
    }

    /**
     * Moves the account to an address on another server and signs in there with this session's keys. The move is
     * appended at the current server when it still answers, which then tells everyone where the account went; the new
     * server takes the log from this device. The sync store is restored from this device's replica, and every contact
     * is told.
     *
     * @param identity The account's identity.
     * @param newAddress The address on the new server.
     * @param handler Answers the new server's registration steps.
     * @return The client signed in at the new address; this client is left as it was.
     */
    public SocialboxClient moveTo(IdentityFile identity, PeerAddress newAddress, ChallengeHandlerInterface handler)
    {
        List<AccountLogEntry> log = new ArrayList<>(this.requireLog());
        AccountState state = replay(log);
        AccountLogEntry move = AccountLogEntry.move(state, newAddress, identity.accountKeyPair());
        log.add(move);
        try
        {
            this.client.settings().appendAccountLog(List.of(move));
        }
        catch(RuntimeException e)
        {
            // The server is gone or refuses; the move stands on this device's log alone
        }

        return this.arrive(identity.movedTo(newAddress), log, List.of(), handler);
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
        SigningKeyPair recovery = Cryptography.signingKeyPairFromSeed(parseCode(recoveryCode));
        List<AccountLogEntry> held = this.requireLog();
        int keep = overrideFrom < 0 ? held.size() : (int) Math.min(held.size(), overrideFrom);
        List<AccountLogEntry> log = new ArrayList<>(held.subList(0, keep));
        AccountState state = replay(log);
        if(!recovery.publicKey().equals(state.getRecoveryKey()))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The code is not this account's recovery key");
        }

        IdentityFile next = new IdentityFile(state.getAddress(), SigningKeyPair.generate(), identity.created(), System.currentTimeMillis(), null, null,
                null, state.getOrigin());
        AccountLogEntry rotate = AccountLogEntry.create(state, state.getAddress(), AccountLogEntryType.ACCOUNT_KEY_ROTATE, next.accountKeyPair().publicKey(),
                next.accountKexKeyPair().publicKey(), null, recovery);
        state = state.apply(rotate);
        log.add(rotate);
        log.add(AccountLogEntry.move(state, newAddress, recovery));
        SocialboxClient moved = this.arrive(next.movedTo(newAddress), log, revoke, handler);
        return new Recovered(next.movedTo(newAddress), moved);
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
     * @param revoke The session signing keys to revoke at the new server.
     * @param handler Answers the new server's registration or challenge steps.
     * @return The client signed in at the moved account's new address.
     * @throws SocialboxException If the current client has no signed-in session.
     */
    private SocialboxClient arrive(IdentityFile identity, List<AccountLogEntry> log, Collection<TypedKey> revoke, ChallengeHandlerInterface handler)
    {
        SessionIdentity session = this.client.getSessionIdentity();
        if(session == null)
        {
            throw new SocialboxException(StandardError.UNAUTHORIZED, "Moving needs a signed in session of the account");
        }

        SyncMethods.Replica replica = this.replica();
        SocialboxClient moved = SocialboxClient.builder()
                .resolver(this.client.getResolver())
                .identity(identity)
                .session(new SessionIdentity(identity.address(), session.signingKeyPair(), session.kexKeyPair()))
                .importing(log, this.client.peekKeyRing().getSecrets(), Map.of())
                .challengeHandler(handler)
                .connect();
        for(TypedKey key : revoke)
        {
            moved.revokeSession(identity, key, true);
        }

        // The new server holds no key boxes of the history, so a generation gives it some
        moved.rotateRootSecret(List.of());
        if(replica != null && !replica.collections().isEmpty())
        {
            moved.sync().restore(replica);
        }

        announce(moved, log);
        return moved;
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

    /**
     * Formats a seed as an unpadded base32 recovery code grouped in blocks of four characters.
     *
     * @param seed The seed bytes to encode.
     * @return The formatted base32 code.
     */
    static String formatCode(byte[] seed)
    {
        String plain = Totp.base32Encode(seed).replace("=", "");
        StringBuilder code = new StringBuilder();
        for(int i = 0; i < plain.length(); i += 4)
        {
            code.append(i == 0 ? "" : " ").append(plain, i, Math.min(plain.length(), i + 4));
        }

        return code.toString();
    }

    /**
     * Parses a recovery code into its seed bytes.
     *
     * @param code The recovery code, with optional spaces or hyphens.
     * @return The decoded seed bytes.
     * @throws SocialboxException If the code is null, not valid base32, or does not decode to the expected seed length.
     */
    static byte[] parseCode(String code)
    {
        byte[] seed;
        try
        {
            seed = code == null ? null : Totp.base32Decode(code.replace(" ", "").replace("-", "").toUpperCase(Locale.ROOT));
        }
        catch(IllegalArgumentException e)
        {
            seed = null;
        }

        if(seed == null || seed.length != SEED_LENGTH)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A recovery code is 52 base32 characters");
        }

        return seed;
    }
}
