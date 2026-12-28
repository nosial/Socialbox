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

package net.nosial.socialbox.classes.cryptography;

import java.util.Objects;
import java.util.TreeMap;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.encoding.LpReader;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.sync.KeyBox;
import net.nosial.socialbox.objects.sync.RootLink;
import net.nosial.socialbox.objects.sync.SyncEntry;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class SyncCryptography
{
    public static final int ROOT_SECRET_LENGTH = 32;
    public static final int MIN_BUCKET = 256;
    public static final int RECORD_ID_LENGTH = 32;
    private static final BigInteger DIGEST_MODULUS = BigInteger.ONE.shiftLeft(256);
    public static final int MAX_HEADS_LENGTH = 65_536;
    public static final int KEY_BOX_LENGTH = 12 + 2 * (4 + ROOT_SECRET_LENGTH) + Cryptography.TAG_LENGTH;

    /**
     * The random secrets of a generation. The root secret is chained, so the newest one opens every older generation. The vault
     * secret is not, so what only it opens stays shut once a generation's vault secret is deleted.
     *
     * @param root The root secret.
     * @param vault The vault secret.
     */
    public record Secrets(byte[] root, byte[] vault)
    {
        /**
         * Checks the lengths.
         */
        public Secrets
        {
            if(root == null || root.length != ROOT_SECRET_LENGTH || vault == null || vault.length != ROOT_SECRET_LENGTH)
            {
                throw new CryptographyException("A generation's secrets are 32 bytes each");
            }
        }

        /**
         * Generates the secrets of a new generation.
         *
         * @return The secrets.
         */
        public static Secrets generate()
        {
            return new Secrets(generateRootSecret(), Cryptography.randomBytes(ROOT_SECRET_LENGTH));
        }

        /**
         * Generates the secrets of a new generation of an account whose server holds its keys (a bot). Its vault secret comes
         * from the root secret, so a key of the bot opens what every older generation sealed, as the server can anyway.
         *
         * @param address The account.
         * @param generation The generation's number.
         * @return The secrets.
         */
        public static Secrets chained(PeerAddress address, long generation)
        {
            byte[] root = generateRootSecret();
            return new Secrets(root, chainedVault(address, generation, root));
        }
    }

    /**
     * What a key box opens to.
     *
     * @param roots The root secrets, oldest first, null for a void generation.
     * @param vault The vault secret of the box's generation.
     * @param heads The heads of the sync collections the session that started the generation last verified. Empty if it
     *              started it at another address, where the store was another one.
     */
    public record OpenedBox(List<byte[]> roots, byte[] vault, Map<String, Long> heads)
    {
    }

    /**
     * Derives the account kex key pair from the account key. Key boxes for the identity file are sealed to it, so the
     * identity file never stores a root secret.
     *
     * @param address The account.
     * @param accountKeyPair The account key pair.
     * @return The account kex key pair.
     */
    public static KeyExchangeKeyPair accountKexKeyPair(PeerAddress address, SigningKeyPair accountKeyPair)
    {
        return Cryptography.keyExchangeKeyPairFromSeed(Cryptography.deriveKey(DomainLabel.ACCOUNT_KEX,
                new LpWriter().str(address.toString()).toByteArray(), accountKeyPair.seed()));
    }

    /**
     * Generates a new root secret.
     *
     * @return The root secret.
     */
    public static byte[] generateRootSecret()
    {
        return Cryptography.randomBytes(ROOT_SECRET_LENGTH);
    }

    /**
     * Derives the encryption key pair of a generation, whose public key the account log publishes and others seal to.
     *
     * @param address The account.
     * @param generation The generation number.
     * @param vaultSecret The generation's vault secret.
     * @return The key pair.
     */
    public static KeyExchangeKeyPair encryptionKeyPair(PeerAddress address, long generation, byte[] vaultSecret)
    {
        return Cryptography.keyExchangeKeyPairFromSeed(deliverySecret(address, generation, vaultSecret));
    }

    /**
     * Derives the seed of a generation's encryption key pair, which devices keep for as long as something sealed to it may
     * still be opened, long after they deleted the vault secret.
     *
     * @param address The account.
     * @param generation The generation number.
     * @param vaultSecret The generation's vault secret.
     * @return The seed.
     */
    public static byte[] deliverySecret(PeerAddress address, long generation, byte[] vaultSecret)
    {
        return Cryptography.deriveKey(DomainLabel.ENCRYPTION_KEY, new LpWriter().str(address.toString()).integer(generation).toByteArray(), vaultSecret);
    }

    /**
     * Derives the keep key of a generation, which seals the sync values that must not outlive it.
     *
     * @param address The account.
     * @param generation The generation number.
     * @param vaultSecret The generation's vault secret.
     * @return The 32 byte key.
     */
    public static byte[] keepKey(PeerAddress address, long generation, byte[] vaultSecret)
    {
        return Cryptography.deriveKey(DomainLabel.KEEP_KEY, new LpWriter().str(address.toString()).integer(generation).toByteArray(), vaultSecret);
    }

    /**
     * Derives the vault secret of a generation {@link Secrets#chained} made.
     *
     * @param address The account.
     * @param generation The generation number.
     * @param rootSecret The generation's root secret.
     * @return The vault secret.
     */
    public static byte[] chainedVault(PeerAddress address, long generation, byte[] rootSecret)
    {
        return Cryptography.deriveKey(DomainLabel.CHAINED_VAULT, new LpWriter().str(address.toString()).integer(generation).toByteArray(), rootSecret);
    }

    /**
     * Computes what the account log shows of a generation's root secret, so every device can check one it unwinds.
     *
     * @param address The account.
     * @param generation The generation number.
     * @param rootSecret The generation's root secret.
     * @return The 32 byte check.
     */
    public static byte[] rootCheck(PeerAddress address, long generation, byte[] rootSecret)
    {
        return Cryptography.deriveKey(DomainLabel.ROOT_CHECK, new LpWriter().str(address.toString()).integer(generation).toByteArray(), rootSecret);
    }

    /**
     * A sync value sealed under one generation's keep key. A record holds one for each generation that may open it, which is
     * more than one only while a new generation is being started.
     *
     * @param generation The generation.
     * @param sealed The sealed value.
     */
    public record KeptSeal(long generation, byte[] sealed)
    {
    }

    /**
     * Seals a sync value under a generation's keep key. It goes inside the record the sync key seals.
     *
     * @param keepKey The generation's keep key.
     * @param address The account.
     * @param generation The generation.
     * @param collection The record's collection.
     * @param name The record's name.
     * @param value The value.
     * @return The seal.
     */
    public static KeptSeal sealKept(byte[] keepKey, PeerAddress address, long generation, String collection, String name, byte[] value)
    {
        return new KeptSeal(generation, Cryptography.seal(keepKey, value, keptContext(address, generation, collection, name)));
    }

    /**
     * Opens a value {@link #sealKept} sealed.
     *
     * @param keepKey The keep key of its generation.
     * @param address The account.
     * @param collection The record's collection.
     * @param name The record's name.
     * @param seal The seal.
     * @return The value.
     * @throws CryptographyException If it does not open.
     */
    public static byte[] openKept(byte[] keepKey, PeerAddress address, String collection, String name, KeptSeal seal)
    {
        return Cryptography.unseal(keepKey, seal.sealed(), keptContext(address, seal.generation(), collection, name));
    }

    /**
     * Encodes the seals of a kept value as the value its record holds.
     *
     * @param seals The seals.
     * @return {@code int(generation) || lp(sealed)} for each.
     */
    public static byte[] encodeKept(List<KeptSeal> seals)
    {
        LpWriter writer = new LpWriter();
        seals.forEach(seal -> writer.integer(seal.generation()).lp(seal.sealed()));
        return writer.toByteArray();
    }

    /**
     * Decodes the seals of a kept value.
     *
     * @param value The value its record holds.
     * @return The seals, empty if the value is malformed.
     */
    public static List<KeptSeal> decodeKept(byte[] value)
    {
        try
        {
            LpReader reader = new LpReader(value);
            List<KeptSeal> seals = new ArrayList<>();
            while(reader.hasRemaining())
            {
                seals.add(new KeptSeal(reader.integer(), reader.lp()));
            }

            return seals;
        }
        catch(IllegalArgumentException e)
        {
            return List.of();
        }
    }

    /**
     * Creates a byte array representation of a context containing the provided address, generation, collection, and name.
     *
     * @param address    The peer address to be included in the context.
     * @param generation The generation value to be included in the context.
     * @param collection The collection identifier to be included in the context.
     * @param name       The name to be included in the context.
     * @return A byte array representing the constructed context.
     */
    private static byte[] keptContext(PeerAddress address, long generation, String collection, String name)
    {
        return LpWriter.label(DomainLabel.KEPT_VALUE).str(address.toString()).integer(generation).str(collection).str(name).toByteArray();
    }

    /**
     * Derives the sync key of a generation.
     *
     * @param address The account.
     * @param generation The generation number.
     * @param rootSecret The generation's root secret.
     * @return The 32 byte key.
     */
    public static byte[] syncKey(PeerAddress address, long generation, byte[] rootSecret)
    {
        return Cryptography.deriveKey(DomainLabel.SYNC_KEY, new LpWriter().str(address.toString()).integer(generation).toByteArray(), rootSecret);
    }

    /**
     * Derives the index key from the first root secret.
     *
     * @param address The account.
     * @param firstRootSecret The root secret of generation 1.
     * @return The 32 byte key.
     */
    public static byte[] indexKey(PeerAddress address, byte[] firstRootSecret)
    {
        return Cryptography.deriveKey(DomainLabel.SYNC_INDEX, new LpWriter().str(address.toString()).toByteArray(), firstRootSecret);
    }

    /**
     * Derives the key that sums collections up under a generation, so a session that was left out can forge no sum.
     *
     * @param address The account.
     * @param generation The generation number.
     * @param rootSecret The generation's root secret.
     * @return The 32 byte key.
     */
    public static byte[] digestKey(PeerAddress address, long generation, byte[] rootSecret)
    {
        return Cryptography.deriveKey(DomainLabel.SYNC_DIGEST, new LpWriter().str(address.toString()).integer(generation).toByteArray(), rootSecret);
    }

    /**
     * Computes the identifier of a collection's head record, so a device finds the head of a collection it knows nothing of
     * yet. Every other record has a random identifier.
     *
     * @param indexKey The index key.
     * @param collection The collection.
     * @return The 32 byte identifier.
     */
    public static byte[] headId(byte[] indexKey, String collection)
    {
        return Cryptography.hmac(indexKey, LpWriter.label(DomainLabel.SYNC_INDEX).str(collection).toByteArray());
    }

    /**
     * Pads a plaintext to its bucket: a 4 byte length, the plaintext and zeros.
     *
     * @param plaintext The plaintext.
     * @return The padded plaintext.
     */
    public static byte[] pad(byte[] plaintext)
    {
        byte[] padded = new byte[bucketSize(plaintext.length)];
        ByteBuffer.wrap(padded).putInt(plaintext.length).put(plaintext);
        return padded;
    }

    /**
     * Removes the padding.
     *
     * @param padded The padded plaintext.
     * @return The plaintext.
     * @throws SocialboxException If the padding is malformed.
     */
    public static byte[] unpad(byte[] padded)
    {
        if(padded.length < 4)
        {
            throw new CryptographyException("Malformed padding");
        }

        int length = ByteBuffer.wrap(padded).getInt();
        if(length < 0 || length > padded.length - 4 || padded.length != bucketSize(length))
        {
            throw new CryptographyException("Malformed padding");
        }

        for(int i = 4 + length; i < padded.length; i++)
        {
            if(padded[i] != 0)
            {
                throw new CryptographyException("Malformed padding");
            }
        }

        return Arrays.copyOfRange(padded, 4, 4 + length);
    }

    /**
     * Returns the padded size of a plaintext: the smallest power of two of at least {@value #MIN_BUCKET} bytes that
     * holds the plaintext and its length.
     *
     * @param length The plaintext length.
     * @return The padded size.
     */
    public static int bucketSize(int length)
    {
        int needed = Math.max(MIN_BUCKET, length + 4);
        return Integer.highestOneBit(needed) == needed ? needed : Integer.highestOneBit(needed) << 1;
    }

    /**
     * Returns whether a sealed value has the shape every sealed sync value has, without opening it: a padded bucket
     * plus the nonce and tag, within a maximum size. Servers use it to refuse malformed values.
     *
     * @param sealedLength The sealed value's length.
     * @param maxSealedLength The largest sealed value allowed.
     * @return True if well formed.
     */
    public static boolean isWellFormedSealedValue(int sealedLength, int maxSealedLength)
    {
        int padded = sealedLength - Cryptography.SEAL_OVERHEAD;
        return sealedLength <= maxSealedLength && padded >= MIN_BUCKET && Integer.bitCount(padded) == 1;
    }

    /**
     * Encodes and seals a record value.
     *
     * @param syncKey The sync key of the generation.
     * @param address The account.
     * @param recordId The record identifier.
     * @param revision The record's new revision.
     * @param generation The generation.
     * @param entry The plaintext entry.
     * @return The sealed value.
     */
    public static byte[] sealRecord(byte[] syncKey, PeerAddress address, byte[] recordId, long revision, long generation, SyncEntry entry)
    {
        return Cryptography.seal(syncKey, pad(new LpWriter().str(
                entry.collection()).str(entry.name()).lp(entry.value()).toByteArray()),
                recordAad(address, recordId, revision, generation)
        );
    }

    /**
     * Opens and decodes a record value.
     *
     * @param syncKey The sync key of the record's generation.
     * @param address The account.
     * @param recordId The record identifier.
     * @param revision The record's revision.
     * @param generation The record's generation.
     * @param sealed The sealed value.
     * @return The plaintext entry.
     * @throws SocialboxException If the value does not open or is malformed.
     */
    public static SyncEntry openRecord(byte[] syncKey, PeerAddress address, byte[] recordId, long revision, long generation, byte[] sealed)
    {
        byte[] plaintext = unpad(Cryptography.unseal(syncKey, sealed, recordAad(address, recordId, revision, generation)));
        try
        {
            LpReader reader = new LpReader(plaintext);
            SyncEntry entry = new SyncEntry(reader.str(), reader.str(), reader.lp());
            if(reader.hasRemaining())
            {
                throw new CryptographyException("Malformed sync record");
            }

            return entry;
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed sync record", e);
        }
    }

    /**
     * Constructs an authenticated associated data (AAD) byte array for a given record.
     *
     * @param address The peer address associated with the record.
     * @param recordId The unique identifier for the record.
     * @param revision The revision number of the record.
     * @param generation The generation number of the record.
     * @return A byte array representing the constructed AAD.
     */
    private static byte[] recordAad(PeerAddress address, byte[] recordId, long revision, long generation)
    {
        return LpWriter.label(DomainLabel.SYNC_RECORD).str(address.toString()).lp(recordId).integer(revision).integer(generation).toByteArray();
    }

    /**
     * Returns the digest term of one record revision.
     *
     * @param digestKey The key of the head's generation ({@link #digestKey}).
     * @param recordId The record identifier.
     * @param revision The revision.
     * @return The 32 byte term.
     */
    public static byte[] digestTerm(byte[] digestKey, byte[] recordId, long revision)
    {
        return Cryptography.hmac(digestKey, LpWriter.label(DomainLabel.SYNC_DIGEST).lp(recordId).integer(revision).toByteArray());
    }

    /**
     * Adds a term to a digest, modulo 2^256.
     *
     * @param digest The digest (32 bytes, or empty for zero).
     * @param term The term.
     * @return The new digest.
     */
    public static byte[] digestAdd(byte[] digest, byte[] term)
    {
        return toDigest(toNumber(digest).add(toNumber(term)));
    }

    /**
     * Subtracts a term from a digest, modulo 2^256.
     *
     * @param digest The digest.
     * @param term The term.
     * @return The new digest.
     */
    public static byte[] digestSubtract(byte[] digest, byte[] term)
    {
        return toDigest(toNumber(digest).subtract(toNumber(term)));
    }

    /**
     * Converts the specified byte array to a non-negative {@link BigInteger}.
     *
     * @param value the byte array to convert, interpreted as an unsigned big-endian magnitude; may be {@code null} or empty
     * @return {@link BigInteger#ZERO} if {@code value} is {@code null} or empty; otherwise the non-negative {@link BigInteger} represented by {@code value}
     */
    private static BigInteger toNumber(byte[] value)
    {
        return value == null || value.length == 0 ? BigInteger.ZERO : new BigInteger(1, value);
    }

    /**
     * Converts the specified integer value into a 32-byte digest representation.
     * The value is first reduced modulo the digest modulus, then encoded as a
     * big-endian byte array and left-padded with zero bytes or truncated from the
     * left as needed to produce exactly 32 bytes.
     *
     * @param value the integer value to convert to a digest
     * @return a 32-byte big-endian digest representation of the reduced value
     */
    private static byte[] toDigest(BigInteger value)
    {
        byte[] raw = value.mod(DIGEST_MODULUS).toByteArray();
        byte[] digest = new byte[32];
        int length = Math.min(raw.length, 32);
        System.arraycopy(raw, raw.length - length, digest, 32 - length, length);
        return digest;
    }

    /**
     * Returns the exact length of the sealed bytes of a key box; servers refuse boxes of any other length.
     *
     * @param generation The generation in the box.
     * @return The length of {@link SealedKey#wrappedKey()}.
     */
    public static int keyBoxLength(long generation)
    {
        return KEY_BOX_LENGTH;
    }

    /**
     * Seals a generation's secrets to one recipient.
     *
     * @param address The account.
     * @param recipient The recipient: a session's signing key, or the account kex key.
     * @param recipientKexKey The key to seal to: the session's kex key, or the account kex key.
     * @param generation The generation.
     * @param secrets Its secrets.
     * @return The key box.
     */
    public static KeyBox sealKeyBox(PeerAddress address, TypedKey recipient, TypedKey recipientKexKey, long generation, Secrets secrets)
    {
        byte[] payload = new LpWriter().integer(generation).lp(secrets.root()).lp(secrets.vault()).toByteArray();
        return new KeyBox(recipient, generation, SealCryptography.seal(DomainLabel.ROOT_SECRET, boxContext(generation, recipient), address,
                recipientKexKey, payload));
    }

    /**
     * Seals the secrets a device holds to the account key, chained like the ones servers keep, so the identity file opens the
     * device's own copy of the account without any server.
     *
     * @param state The account log.
     * @param secrets The root secret of every generation, null for those that are void.
     * @param vault The vault secret of the newest generation.
     * @param heads The sync heads the device verified.
     * @return The box.
     */
    public static KeyBox sealKeptBox(AccountState state, List<byte[]> secrets, byte[] vault, Map<String, Long> heads)
    {
        long newest = state.getCurrentGeneration().number();
        List<RootLink> chain = new ArrayList<>();
        for(long g = newest; g > 1; g = state.getGeneration(g).chainFrom())
        {
            byte[] previous = secrets.get((int) state.getGeneration(g).chainFrom() - 1);
            chain.addFirst(sealRootLink(state.getOrigin(), g, secrets.get((int) g - 1), previous, state.getAddress(), g == newest ? heads : Map.of()));
        }

        KeyBox box = sealKeyBox(state.getOrigin(), state.getAccountKexKey(), state.getAccountKexKey(), newest, new Secrets(secrets.get((int) newest - 1), vault));
        return new KeyBox(box.recipient(), box.generation(), box.box(), chain);
    }

    /**
     * Opens a key box and unwinds the root chain it came with, verifying every secret against the account log: each
     * generation's root secret must match the check the log lists for it, and the newest vault secret must derive its encryption key. A box or link a server made up fails.
     *
     * @param state The account log.
     * @param box The key box, with its chain.
     * @param kexKeyPair The recipient's kex key pair.
     * @return The secrets.
     * @throws SocialboxException If the box or a link does not open, or a secret does not match the log.
     */
    public static OpenedBox openKeyBox(AccountState state, KeyBox box, KeyExchangeKeyPair kexKeyPair)
    {
        if(box == null || box.box() == null || box.generation() < 1 || state.getGeneration(box.generation()) == null ||
                box.box().wrappedKey() == null || box.box().wrappedKey().length != KEY_BOX_LENGTH ||
                !state.getOrigin().equals(box.box().recipient()))
        {
            throw new CryptographyException("Malformed key box");
        }

        byte[] payload = SealCryptography.unseal(DomainLabel.ROOT_SECRET, boxContext(box.generation(), box.recipient()), box.box(), kexKeyPair);
        byte[] newest;
        byte[] vault;
        try
        {
            LpReader reader = new LpReader(payload);
            if(reader.integer() != box.generation())
            {
                throw new CryptographyException("Malformed key box");
            }

            newest = reader.lp();
            vault = reader.lp();
            if(reader.hasRemaining())
            {
                throw new CryptographyException("Malformed key box");
            }
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed key box", e);
        }

        if(vault.length != ROOT_SECRET_LENGTH || !encryptionKeyPair(state.getOrigin(), box.generation(), vault).publicKey()
                .equals(state.getGeneration(box.generation()).encryptionKey()))
        {
            throw new CryptographyException(String.format("The vault secret of generation %d does not match the account log", box.generation()));
        }

        return new OpenedBox(unwind(state, box.generation(), newest, box.chain()), vault, openHeads(state, box, newest));
    }

    /**
     * Processes the sync heads of a key box and returns a map of associated data.
     *
     * The method retrieves and decrypts the sync heads associated with the given key box.
     * It validates the generation of the box and ensures the heads are consistent with
     * the supplied account state and cryptographic context.
     *
     * @param state The current state of the account, used to validate the heads and address data.
     * @param box The key box whose sync heads must be opened and processed.
     * @param secret The cryptographic secret used to derive decryption keys.
     *
     * @return A map of sync head identifiers to their corresponding values, if the heads are valid and tied to the
     *         current account state; otherwise, an empty map.
     * @throws CryptographyException If any cryptographic or structural validation fails.
     */
    private static Map<String, Long> openHeads(AccountState state, KeyBox box, byte[] secret)
    {
        if(box.generation() == 1)
        {
            return Map.of();
        }

        byte[] sealed = box.chain() == null ? null : box.chain().stream().filter(link -> link != null && link.generation() == box.generation())
                .map(RootLink::heads).filter(Objects::nonNull).findFirst().orElse(null);
        if(sealed == null)
        {
            throw new CryptographyException(String.format("Generation %d came without its sync heads", box.generation()));
        }

        byte[] context = new LpWriter().str(state.getOrigin().toString()).integer(box.generation()).toByteArray();
        LpReader reader = new LpReader(unpad(Cryptography.unseal(Cryptography.deriveKey(DomainLabel.SYNC_HEADS, context, secret), sealed,
                LpWriter.label(DomainLabel.SYNC_HEADS).raw(context).toByteArray())));
        try
        {
            boolean here = state.getAddress().toString().equals(reader.str());
            Map<String, Long> heads = new HashMap<>();
            for(long left = reader.integer(); left > 0; left--)
            {
                heads.put(reader.str(), reader.integer());
            }

            return here ? Map.copyOf(heads) : Map.of();
        }
        catch(IllegalArgumentException e)
        {
            throw new CryptographyException("Malformed sync heads", e);
        }
    }

    /**
     * Seals the previous generation's root secret under the next one: the link a session that starts a generation
     * uploads with it.
     *
     * @param address The account.
     * @param generation The new generation.
     * @param secret The new generation's root secret.
     * @param previous The previous generation's root secret.
     * @param home The account's address, whose server holds the store the heads are of.
     * @param heads The newest head this session verified of each sync collection.
     * @return The link.
     */
    public static RootLink sealRootLink(PeerAddress address, long generation, byte[] secret, byte[] previous, PeerAddress home,
                                        Map<String, Long> heads)
    {
        byte[] context = new LpWriter().str(address.toString()).integer(generation).toByteArray();
        byte[] key = Cryptography.deriveKey(DomainLabel.ROOT_CHAIN, context, secret);
        LpWriter writer = new LpWriter().str(home.toString()).integer(heads.size());
        new TreeMap<>(heads).forEach((collection, head) -> writer.str(collection).integer(head));
        byte[] sealed = Cryptography.seal(Cryptography.deriveKey(DomainLabel.SYNC_HEADS, context, secret), pad(writer.toByteArray()),
                LpWriter.label(DomainLabel.SYNC_HEADS).raw(context).toByteArray());
        return new RootLink(generation, Cryptography.seal(key, previous, LpWriter.label(DomainLabel.ROOT_CHAIN).raw(context).toByteArray()), sealed);
    }

    /**
     * Unwinds the root chain from a generation's secret down to the first generation, checking every secret against
     * the account log. Each link seals the secret of the generation its entry chains from, so generations the account key
     * stepped over are void and left null.
     *
     * @param state The account log.
     * @param generation The newest generation.
     * @param newest Its root secret.
     * @param chain The links, in any order.
     * @return The root secrets, oldest first, null for a void generation.
     * @throws SocialboxException If a link is missing or does not open, or a secret does not match the log.
     */
    public static List<byte[]> unwind(AccountState state, long generation, byte[] newest, List<RootLink> chain)
    {
        Map<Long, byte[]> links = new HashMap<>();
        for(RootLink link : chain == null ? List.<RootLink>of() : chain)
        {
            if(link != null && link.sealed() != null)
            {
                links.put(link.generation(), link.sealed());
            }
        }

        byte[][] secrets = new byte[(int) Math.max(0, generation)][];
        byte[] current = newest;
        for(long g = generation; g >= 1; g = state.getGeneration(g).chainFrom())
        {
            checkSecret(state, g, current);
            secrets[(int) (g - 1)] = current;
            if(g == 1)
            {
                break;
            }

            byte[] sealed = links.get(g);
            if(sealed == null)
            {
                throw new CryptographyException(String.format("The root chain misses the link of generation %d", g));
            }

            byte[] context = new LpWriter().str(state.getOrigin().toString()).integer(g).toByteArray();
            current = Cryptography.unseal(Cryptography.deriveKey(DomainLabel.ROOT_CHAIN, context, current), sealed,
                    LpWriter.label(DomainLabel.ROOT_CHAIN).raw(context).toByteArray());
        }

        return new ArrayList<>(Arrays.asList(secrets));
    }

    /**
     * Verifies that root secrets match the account log: each generation's secret matches its listed check.
     *
     * @param state The account log.
     * @param secrets The root secrets, oldest first.
     * @throws SocialboxException If a secret does not match.
     */
    public static void verifySecrets(AccountState state, List<byte[]> secrets)
    {
        for(int i = 0; i < secrets.size(); i++)
        {
            // Only a void generation may be missing
            if(secrets.get(i) != null || state.isLive(i + 1))
            {
                checkSecret(state, i + 1, secrets.get(i));
            }
        }
    }

    /**
     * Verifies that the supplied root secret matches the check recorded for the specified account generation.
     *
     * @param state the account state containing the generation information to validate against
     * @param number the generation number whose root secret is being checked
     * @param secret the root secret to verify
     * @throws CryptographyException if the generation does not exist, the secret is null, the secret has an invalid length,
     * or its check does not match the account log
     */
    private static void checkSecret(AccountState state, long number, byte[] secret)
    {
        Generation generation = state.getGeneration(number);
        if(generation == null || secret == null || secret.length != ROOT_SECRET_LENGTH ||
                !MessageDigest.isEqual(rootCheck(state.getOrigin(), number, secret), generation.rootCheck()))
        {
            throw new CryptographyException(String.format("The root secret of generation %d does not match the account log", number));
        }
    }

    /**
     * Creates the encoded context used to bind a generation value to a recipient key.
     *
     * @param generation the generation value to include in the context
     * @param recipient the recipient key to include in the context
     * @return the encoded context as a byte array
     */
    private static byte[] boxContext(long generation, TypedKey recipient)
    {
        return new LpWriter().integer(generation).key(recipient).toByteArray();
    }

    /**
     * A new generation ready to append: the entries (those that precede it, then the {@code generation} entry), the
     * new secrets' key boxes (one per member session and one for the account kex key), and the link that seals
     * the previous root secret under the new one.
     *
     * @param entries The entries to append.
     * @param boxes The key boxes.
     * @param link The root link, null for the first generation.
     * @param number The generation's number.
     * @param secrets The new secrets.
     */
    public record GenerationDraft(List<AccountLogEntry> entries, List<KeyBox> boxes, RootLink link, long number, Secrets secrets)
    {
    }

    /**
     * Builds the next generation of an account after some entries: its members are the active sessions once those
     * entries apply, minus the excluded ones, and there must be at least one. Every writer of generations (clients and
     * a bot's server) builds them here.
     *
     * @param address The account.
     * @param state The account's state before the entries.
     * @param preceding The entries that precede the generation (session changes, a key rotation), may be empty.
     * @param exclude The sessions left out.
     * @param previousSecret The current root secret, chained under the new one; null for the first generation.
     * @param accountKey The account key that signs the generation.
     * @return The generation to append.
     * @throws IllegalArgumentException If no session would be a member.
     */
    public static GenerationDraft draftGeneration(PeerAddress address, AccountState state, List<AccountLogEntry> preceding, Set<TypedKey> exclude,
                                                  byte[] previousSecret, SigningKeyPair accountKey)
    {
        return draftGeneration(address, state, preceding, exclude, previousSecret, 0, accountKey, Map.of(), false, Map.of());
    }

    /**
     * Builds the next generation like {@link #draftGeneration(PeerAddress, AccountState, List, Set, byte[], SigningKeyPair)},
     * chained from an older generation the account key chose, so generations whose boxes or links do not open are
     * stepped over and become void.
     *
     * @param address The account.
     * @param state The account's state before the entries.
     * @param preceding The entries that precede the generation, may be empty.
     * @param exclude The sessions left out.
     * @param previousSecret The root secret of the generation chained from; null for the first generation.
     * @param chainFrom The generation chained from, 0 for the newest.
     * @param accountKey The key that signs the generation, the account key when chainFrom is not 0.
     * @param boxKeys The newest box key each session published in its heartbeat, by signing key. The key the log lists is used
     *                for a session without one.
     * @param chained Whether the vault secret comes from the root secret, only for bots ({@link Secrets#chained}).
     * @param heads The newest head this session verified of each sync collection, empty if it verified none.
     * @return The generation to append.
     */
    public static GenerationDraft draftGeneration(PeerAddress address, AccountState state, List<AccountLogEntry> preceding, Set<TypedKey> exclude,
                                                  byte[] previousSecret, long chainFrom, SigningKeyPair accountKey,
                                                  Map<TypedKey, TypedKey> boxKeys, boolean chained, Map<String, Long> heads)
    {
        AccountState next = state.apply(preceding);
        List<TypedKey> members = next.getActiveSessions().stream().map(AccountSession::signingKey)
                .filter(key -> !exclude.contains(key)).toList();
        if(members.isEmpty())
        {
            throw new IllegalArgumentException("A generation must include at least one session");
        }

        long number = next.getGenerations().size() + 1;
        PeerAddress origin = next.isEmpty() ? address : next.getOrigin();
        Secrets secrets = chained ? Secrets.chained(origin, number) : Secrets.generate();
        List<AccountLogEntry> entries = new ArrayList<>(preceding);
        entries.add(generationEntry(next, next.isEmpty() ? address : next.getAddress(), origin, secrets, members, chainFrom, accountKey));

        List<KeyBox> boxes = new ArrayList<>();
        for(TypedKey member : members)
        {
            boxes.add(sealKeyBox(origin, member, boxKeys.getOrDefault(member, next.getSession(member).kexKey()), number, secrets));
        }

        boxes.add(sealKeyBox(origin, next.getAccountKexKey(), next.getAccountKexKey(), number, secrets));
        RootLink link = previousSecret == null ? null : sealRootLink(origin, number, secrets.root(), previousSecret, next.isEmpty() ? address : next.getAddress(), heads);
        return new GenerationDraft(List.copyOf(entries), List.copyOf(boxes), link, number, secrets);
    }

    /**
     * Creates the log entry that starts a generation with its secrets.
     *
     * @param state The state of the log the entry follows.
     * @param address The account's address.
     * @param origin The account's origin.
     * @param secrets The generation's secrets.
     * @param members The sessions it includes.
     * @param chainFrom The generation its link seals, 0 for the one before.
     * @param signer The key that signs it.
     * @return The entry.
     */
    public static AccountLogEntry generationEntry(AccountState state, PeerAddress address, PeerAddress origin, Secrets secrets, List<TypedKey> members,
                                                  long chainFrom, SigningKeyPair signer)
    {
        long number = state.getGenerations().size() + 1;
        return AccountLogEntry.generation(state, address, encryptionKeyPair(origin, number, secrets.vault()).publicKey(),
                rootCheck(origin, number, secrets.root()), members, chainFrom, signer);
    }
}
