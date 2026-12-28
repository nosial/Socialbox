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

import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;
import org.bouncycastle.crypto.SecretWithEncapsulation;
import org.bouncycastle.crypto.kems.MLKEMExtractor;
import org.bouncycastle.crypto.kems.MLKEMGenerator;
import org.bouncycastle.crypto.params.MLDSAParameters;
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters;
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters;
import org.bouncycastle.crypto.params.MLKEMParameters;
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters;
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithRandom;
import org.bouncycastle.crypto.signers.MLDSASigner;
import org.bouncycastle.math.ec.rfc7748.X25519;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import java.util.HexFormat;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class Cryptography
{
    public static final int KEY_LENGTH = 32;
    public static final int SEED_LENGTH = 32;
    public static final int NONCE_LENGTH = 12;
    public static final int TAG_LENGTH = 16;
    public static final int SEAL_OVERHEAD = NONCE_LENGTH + TAG_LENGTH;
    public static final int HASH_LENGTH = 32;
    public static final int ARGON2_ITERATIONS = 3;
    public static final int ARGON2_MEMORY_KB = 65_536;
    public static final int ARGON2_PARALLELISM = 1;
    private static final int MLKEM_SEED_LENGTH = 64;
    private static final int MLKEM_PUBLIC_KEY_LENGTH = 1184;
    private static final int MLKEM_CIPHERTEXT_LENGTH = 1088;
    private static final int X25519_LENGTH = X25519.POINT_SIZE;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String VECTOR_ML_DSA_PUBLIC = "d666806e11cee19a7c989f7445f90dd419cf4d2d51db8c0fdb4c0f0a542238c9";
    private static final String VECTOR_KEM_PUBLIC = "844af4e4e0adac641effcaed7f15ba1b0163aea4c8685ba3b8e6c8265a39c87b";
    private static final String VECTOR_KEM_CIPHERTEXT = "04c24a6e2d503ed4e173933691249e4673f2b0bca81c65a3fab9778035b0fdee";
    private static final String VECTOR_KEM_SECRET = "36d963ea753b126f20ed22850b8db547dc5a59763ce50dde480a5ac32f66eee0";

    /**
     * The result of a key encapsulation: the ciphertext to send and the shared secret it carries.
     *
     * @param ciphertext The ciphertext.
     * @param secret The 32 byte shared secret.
     */
    public record Encapsulation(byte[] ciphertext, byte[] secret)
    {
    }

    /**
     * Returns cryptographically secure random bytes.
     *
     * @param length The number of bytes.
     * @return The random bytes.
     */
    public static byte[] randomBytes(int length)
    {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    /**
     * Returns the safety code people compare to check an account or a new device, the first 128 bits of the hash of its text in
     * upper-case hexadecimal groups of four.
     *
     * @param text The text form of the account id, or of the key of a device being linked.
     * @return The code.
     */
    public static String safetyCode(String text)
    {
        String hex = HexFormat.of().withUpperCase().formatHex(hash(text.getBytes(StandardCharsets.UTF_8)), 0, 16);
        return hex.replaceAll("(.{4})(?!$)", "$1 ");
    }

    /**
     * Generates a new random ML-DSA-65 key pair.
     *
     * @return The key pair.
     */
    public static SigningKeyPair generateSigningKeyPair()
    {
        return signingKeyPairFromSeed(randomBytes(SEED_LENGTH));
    }

    /**
     * Derives the ML-DSA-65 key pair of a 32 byte seed ({@code ML-DSA.KeyGen_internal(xi)}, FIPS 204).
     *
     * @param seed The seed.
     * @return The key pair.
     * @throws SocialboxException If the seed is invalid.
     */
    public static SigningKeyPair signingKeyPairFromSeed(byte[] seed)
    {
        if(seed == null || seed.length != SEED_LENGTH)
        {
            throw new CryptographyException("Signing seeds must be 32 bytes");
        }

        try
        {
            MLDSAPrivateKeyParameters privateKey = new MLDSAPrivateKeyParameters(MLDSAParameters.ml_dsa_65, seed);
            return new SigningKeyPair(new TypedKey(Algorithm.ML_DSA_65, privateKey.getPublicKey()), seed, privateKey);
        }
        catch(RuntimeException e)
        {
            throw new CryptographyException("Failed to derive the ML-DSA-65 key pair", e);
        }
    }

    /**
     * Signs data with ML-DSA-65 (hedged, empty context).
     *
     * @param keyPair The signing key pair.
     * @param data The data to sign.
     * @return The 3309 byte signature.
     * @throws SocialboxException If signing fails.
     */
    public static byte[] sign(SigningKeyPair keyPair, byte[] data)
    {
        try
        {
            MLDSASigner signer = new MLDSASigner();
            signer.init(true, new ParametersWithRandom(keyPair.expanded(), RANDOM));
            signer.update(data, 0, data.length);
            return signer.generateSignature();
        }
        catch(Exception e)
        {
            throw new CryptographyException("Failed to sign data", e);
        }
    }

    /**
     * Verifies an ML-DSA-65 signature (empty context). Never throws for malformed input; returns false instead.
     *
     * @param publicKey The signer's public key.
     * @param data The signed data.
     * @param signature The signature.
     * @return True if the signature is valid.
     */
    public static boolean verify(TypedKey publicKey, byte[] data, byte[] signature)
    {
        if(publicKey == null || data == null || signature == null || !publicKey.isAlgorithm(Algorithm.ML_DSA_65) ||
                signature.length != Algorithm.ML_DSA_65.getOutputLength())
        {
            return false;
        }

        try
        {
            MLDSASigner verifier = new MLDSASigner();
            verifier.init(false, new MLDSAPublicKeyParameters(MLDSAParameters.ml_dsa_65, publicKey.raw()));
            verifier.update(data, 0, data.length);
            return verifier.verifySignature(signature);
        }
        catch(RuntimeException e)
        {
            return false;
        }
    }

    /**
     * Generates a new random hybrid key encapsulation key pair.
     *
     * @return The key pair.
     */
    public static KeyExchangeKeyPair generateKeyExchangeKeyPair()
    {
        return keyExchangeKeyPairFromSeed(randomBytes(SEED_LENGTH));
    }

    /**
     * Derives the X25519 + ML-KEM-768 key pair of a 32 byte seed. The seed expands with
     * {@code HKDF-SHA256(salt = H(str(KEM_SEED)), ikm = seed, info = str(KEM_SEED), 96)} into the 64 byte ML-KEM seed
     * {@code d || z} ({@code ML-KEM.KeyGen_internal}, FIPS 203) followed by the 32 byte X25519 private key.
     *
     * @param seed The seed.
     * @return The key pair.
     * @throws SocialboxException If the seed is invalid.
     */
    public static KeyExchangeKeyPair keyExchangeKeyPairFromSeed(byte[] seed)
    {
        if(seed == null || seed.length != SEED_LENGTH)
        {
            throw new CryptographyException("Key encapsulation seeds must be 32 bytes");
        }

        try
        {
            byte[] label = LpWriter.label(DomainLabel.KEM_SEED).toByteArray();
            byte[] expanded = hkdf(hash(label), seed, label, MLKEM_SEED_LENGTH + X25519_LENGTH);
            MLKEMPrivateKeyParameters mlkem = new MLKEMPrivateKeyParameters(MLKEMParameters.ml_kem_768, Arrays.copyOfRange(expanded, 0, MLKEM_SEED_LENGTH));
            byte[] x25519 = Arrays.copyOfRange(expanded, MLKEM_SEED_LENGTH, expanded.length);
            byte[] x25519Public = new byte[X25519_LENGTH];
            X25519.generatePublicKey(x25519, 0, x25519Public, 0);
            return new KeyExchangeKeyPair(new TypedKey(Algorithm.X25519_MLKEM768, concat(mlkem.getPublicKey(), x25519Public)), seed, mlkem, x25519);
        }
        catch(RuntimeException e)
        {
            throw new CryptographyException("Failed to derive the key encapsulation key pair", e);
        }
    }

    /**
     * Encapsulates a fresh shared secret to a hybrid public key. The ciphertext is
     * {@code mlkem768_ct || x25519_ephemeral_pk}; the secret is
     * {@code deriveKey(HYBRID_KEM, lp(ciphertext) || lp(public key), ss_mlkem || ss_x25519)}.
     *
     * @param publicKey The recipient's public key.
     * @return The ciphertext and the shared secret.
     * @throws SocialboxException If the public key is not a valid hybrid key.
     */
    public static Encapsulation encapsulate(TypedKey publicKey)
    {
        if(publicKey == null || !publicKey.isAlgorithm(Algorithm.X25519_MLKEM768))
        {
            throw new CryptographyException("Key encapsulation requires an x25519-mlkem768 public key");
        }

        return encapsulate(publicKey, randomBytes(KEY_LENGTH), randomBytes(X25519_LENGTH));
    }

    /**
     * Encapsulates with the given randomness: {@code ML-KEM.Encaps_internal(ek, m)} and the X25519 ephemeral private
     * key. Only {@link #encapsulate(TypedKey)} and the test vectors call this; randomness must never be reused.
     *
     * @param publicKey The recipient's hybrid public key.
     * @param m The 32 byte ML-KEM encapsulation randomness.
     * @param ephemeral The 32 byte X25519 ephemeral private key.
     * @return The ciphertext and the shared secret.
     */
    static Encapsulation encapsulate(TypedKey publicKey, byte[] m, byte[] ephemeral)
    {
        try
        {
            byte[] raw = publicKey.raw();
            MLKEMPublicKeyParameters mlkem = new MLKEMPublicKeyParameters(MLKEMParameters.ml_kem_768, Arrays.copyOfRange(raw, 0, MLKEM_PUBLIC_KEY_LENGTH));
            SecretWithEncapsulation encapsulated = MLKEMGenerator.internalGenerateEncapsulated(mlkem, m);
            byte[] ephemeralPublic = new byte[X25519_LENGTH];
            X25519.generatePublicKey(ephemeral, 0, ephemeralPublic, 0);
            byte[] x25519Secret = x25519(ephemeral, Arrays.copyOfRange(raw, MLKEM_PUBLIC_KEY_LENGTH, raw.length));
            byte[] ciphertext = concat(encapsulated.getEncapsulation(), ephemeralPublic);
            return new Encapsulation(ciphertext, combine(encapsulated.getSecret(), x25519Secret, ciphertext, raw));
        }
        catch(CryptographyException e)
        {
            throw e;
        }
        catch(RuntimeException e)
        {
            throw new CryptographyException("Key encapsulation failed", e);
        }
    }

    /**
     * Decapsulates the shared secret of a ciphertext made by {@link #encapsulate(TypedKey)}. A ciphertext that was
     * tampered with yields an unrelated secret (ML-KEM implicit rejection), which fails the AEAD that uses it.
     *
     * @param keyPair The recipient's key pair.
     * @param ciphertext The ciphertext.
     * @return The 32 byte shared secret.
     * @throws SocialboxException If the ciphertext is malformed.
     */
    public static byte[] decapsulate(KeyExchangeKeyPair keyPair, byte[] ciphertext)
    {
        if(ciphertext == null || ciphertext.length != Algorithm.X25519_MLKEM768.getOutputLength())
        {
            throw new CryptographyException("Malformed key encapsulation ciphertext");
        }

        try
        {
            byte[] mlkemSecret = new MLKEMExtractor(keyPair.mlkem()).extractSecret(Arrays.copyOfRange(ciphertext, 0, MLKEM_CIPHERTEXT_LENGTH));
            byte[] x25519Secret = x25519(keyPair.x25519(), Arrays.copyOfRange(ciphertext, MLKEM_CIPHERTEXT_LENGTH, ciphertext.length));
            return combine(mlkemSecret, x25519Secret, ciphertext, keyPair.publicKey().raw());
        }
        catch(CryptographyException e)
        {
            throw e;
        }
        catch(RuntimeException e)
        {
            throw new CryptographyException("Key decapsulation failed", e);
        }
    }

    /**
     * Performs an X25519 agreement (RFC 7748), rejecting an all-zero shared secret.
     *
     * @param privateKey The 32 byte private key.
     * @param publicKey The 32 byte peer public key.
     * @return The shared secret.
     */
    private static byte[] x25519(byte[] privateKey, byte[] publicKey)
    {
        byte[] secret = new byte[X25519_LENGTH];
        if(!X25519.calculateAgreement(privateKey, 0, publicKey, 0, secret, 0))
        {
            throw new CryptographyException("X25519 produced an all-zero shared secret");
        }

        return secret;
    }

    /**
     * Combines the two halves of a hybrid key encapsulation.
     *
     * @param mlkemSecret The ML-KEM shared secret.
     * @param x25519Secret The X25519 shared secret.
     * @param ciphertext The full ciphertext.
     * @param publicKey The full raw public key.
     * @return The 32 byte shared secret.
     */
    private static byte[] combine(byte[] mlkemSecret, byte[] x25519Secret, byte[] ciphertext, byte[] publicKey)
    {
        return deriveKey(DomainLabel.HYBRID_KEM, new LpWriter().lp(ciphertext).lp(publicKey).toByteArray(), concat(mlkemSecret, x25519Secret));
    }

    /**
     * Returns the SHA-256 hash of data as lowercase hexadecimal.
     *
     * @param data The data.
     * @return The hash, 64 hexadecimal digits.
     */
    public static String hashHex(byte[] data)
    {
        return HexFormat.of().formatHex(hash(data));
    }

    /**
     * Computes SHA-256.
     *
     * @param data The data to hash.
     * @return The 32 byte hash.
     */
    public static byte[] hash(byte[] data)
    {
        try
        {
            return MessageDigest.getInstance("SHA-256").digest(data);
        }
        catch(GeneralSecurityException e)
        {
            throw new CryptographyException("SHA-256 is unavailable", e);
        }
    }

    /**
     * Computes HMAC-SHA256.
     *
     * @param key The MAC key.
     * @param data The data to authenticate.
     * @return The 32 byte MAC.
     */
    public static byte[] hmac(byte[] key, byte[] data)
    {
        try
        {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.length == 0 ? new byte[HASH_LENGTH] : key, "HmacSHA256"));
            return mac.doFinal(data);
        }
        catch(GeneralSecurityException e)
        {
            throw new CryptographyException("HMAC-SHA256 failed", e);
        }
    }

    /**
     * HKDF-Extract (RFC 5869) with HMAC-SHA256. An empty or null salt is replaced by 32 zero bytes.
     *
     * @param salt The salt.
     * @param ikm The input keying material.
     * @return The 32 byte pseudorandom key.
     */
    public static byte[] hkdfExtract(byte[] salt, byte[] ikm)
    {
        return hmac(salt == null || salt.length == 0 ? new byte[HASH_LENGTH] : salt, ikm);
    }

    /**
     * HKDF-Expand (RFC 5869) with HMAC-SHA256.
     *
     * @param prk The pseudorandom key.
     * @param info The context information.
     * @param length The output length, at most 255 * 32 bytes.
     * @return The output keying material.
     */
    public static byte[] hkdfExpand(byte[] prk, byte[] info, int length)
    {
        if(length <= 0 || length > 255 * HASH_LENGTH)
        {
            throw new CryptographyException("Invalid HKDF output length");
        }

        byte[] output = new byte[length];
        byte[] previous = new byte[0];
        int offset = 0;
        for(int counter = 1; offset < length; counter++)
        {
            previous = hmac(prk, concat(previous, info == null ? new byte[0] : info, new byte[]{(byte) counter}));
            int copy = Math.min(previous.length, length - offset);
            System.arraycopy(previous, 0, output, offset, copy);
            offset += copy;
        }

        return output;
    }

    /**
     * Derives a 32 byte key bound to a label and a context: HKDF-SHA256 with {@code H(str(label) || lp(context))} as
     * salt and {@code str(label)} as info. Every derived key of the protocol goes through here, each type with its
     * own label.
     *
     * @param label The label of the key's type.
     * @param context The bytes the key is bound to, such as an address or a chat identifier.
     * @param ikm The input keying material.
     * @return The 32 byte key.
     */
    public static byte[] deriveKey(DomainLabel label, byte[] context, byte[] ikm)
    {
        byte[] salt = hash(LpWriter.label(label).lp(context).toByteArray());
        return hkdf(salt, ikm, LpWriter.label(label).toByteArray(), KEY_LENGTH);
    }

    /**
     * HKDF (RFC 5869) with HMAC-SHA256: extract then expand.
     *
     * @param salt The salt.
     * @param ikm The input keying material.
     * @param info The context information.
     * @param length The output length.
     * @return The output keying material.
     */
    public static byte[] hkdf(byte[] salt, byte[] ikm, byte[] info, int length)
    {
        return hkdfExpand(hkdfExtract(salt, ikm), info, length);
    }

    /**
     * Encrypts with ChaCha20-Poly1305 (IETF).
     *
     * @param key The 32 byte key.
     * @param nonce The 12 byte nonce, never reused with the same key.
     * @param plaintext The plaintext.
     * @param aad The additional authenticated data, may be null.
     * @return The ciphertext with the 16 byte tag appended.
     */
    public static byte[] encrypt(byte[] key, byte[] nonce, byte[] plaintext, byte[] aad)
    {
        try
        {
            Cipher cipher = Cipher.getInstance("ChaCha20-Poly1305");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "ChaCha20"), new IvParameterSpec(nonce));
            if(aad != null && aad.length > 0)
            {
                cipher.updateAAD(aad);
            }

            return cipher.doFinal(plaintext);
        }
        catch(GeneralSecurityException e)
        {
            throw new CryptographyException("Encryption failed", e);
        }
    }

    /**
     * Decrypts with ChaCha20-Poly1305 (IETF).
     *
     * @param key The 32 byte key.
     * @param nonce The 12 byte nonce.
     * @param ciphertext The ciphertext with the tag appended.
     * @param aad The additional authenticated data, may be null.
     * @return The plaintext.
     * @throws SocialboxException If authentication fails.
     */
    public static byte[] decrypt(byte[] key, byte[] nonce, byte[] ciphertext, byte[] aad)
    {
        try
        {
            Cipher cipher = Cipher.getInstance("ChaCha20-Poly1305");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "ChaCha20"), new IvParameterSpec(nonce));
            if(aad != null && aad.length > 0)
            {
                cipher.updateAAD(aad);
            }

            return cipher.doFinal(ciphertext);
        }
        catch(GeneralSecurityException e)
        {
            throw new CryptographyException("Decryption failed", e);
        }
    }

    /**
     * Encrypts with a random nonce and returns {@code nonce || ciphertext}.
     *
     * @param key The 32 byte key.
     * @param plaintext The plaintext.
     * @param aad The additional authenticated data, may be null.
     * @return The nonce followed by the ciphertext.
     */
    public static byte[] seal(byte[] key, byte[] plaintext, byte[] aad)
    {
        byte[] sealed = new byte[plaintext.length + SEAL_OVERHEAD];
        System.arraycopy(plaintext, 0, sealed, NONCE_LENGTH, plaintext.length);
        return sealInPlace(key, sealed, aad);
    }

    /**
     * Encrypts in place, for callers that build the plaintext straight into the output to spare copies of large
     * payloads. The buffer holds {@link #NONCE_LENGTH} free bytes, the plaintext, then {@link #TAG_LENGTH} free bytes.
     * On return it is {@code nonce || ciphertext}, exactly what {@link #seal(byte[], byte[], byte[])} returns.
     *
     * @param key The 32 byte key.
     * @param buffer The buffer, laid out as above.
     * @param aad The additional authenticated data, may be null.
     * @return The buffer.
     */
    public static byte[] sealInPlace(byte[] key, byte[] buffer, byte[] aad)
    {
        System.arraycopy(randomBytes(NONCE_LENGTH), 0, buffer, 0, NONCE_LENGTH);

        try
        {
            Cipher cipher = Cipher.getInstance("ChaCha20-Poly1305");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "ChaCha20"), new IvParameterSpec(buffer, 0, NONCE_LENGTH));
            if(aad != null && aad.length > 0)
            {
                cipher.updateAAD(aad);
            }

            cipher.doFinal(buffer, NONCE_LENGTH, buffer.length - SEAL_OVERHEAD, buffer, NONCE_LENGTH);
            return buffer;
        }
        catch(GeneralSecurityException e)
        {
            throw new CryptographyException("Encryption failed", e);
        }
    }

    /**
     * Decrypts data produced by {@link #seal(byte[], byte[], byte[])}.
     *
     * @param key The 32 byte key.
     * @param sealed The nonce followed by the ciphertext.
     * @param aad The additional authenticated data, may be null.
     * @return The plaintext.
     */
    public static byte[] unseal(byte[] key, byte[] sealed, byte[] aad)
    {
        if(sealed == null || sealed.length < SEAL_OVERHEAD)
        {
            throw new CryptographyException("Sealed data is too short");
        }

        try
        {
            Cipher cipher = Cipher.getInstance("ChaCha20-Poly1305");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "ChaCha20"), new IvParameterSpec(sealed, 0, NONCE_LENGTH));
            if(aad != null && aad.length > 0)
            {
                cipher.updateAAD(aad);
            }

            return cipher.doFinal(sealed, NONCE_LENGTH, sealed.length - NONCE_LENGTH);
        }
        catch(GeneralSecurityException e)
        {
            throw new CryptographyException("Decryption failed", e);
        }
    }

    /**
     * Hashes a password with Argon2id (RFC 9106, version 1.3), which needs memory as well as time, so graphics cards gain
     * little when they guess.
     *
     * @param password The password bytes.
     * @param salt The salt.
     * @param iterations The passes.
     * @param memoryKb The memory in KiB.
     * @param parallelism The lanes.
     * @param length The output length in bytes.
     * @return The hash.
     */
    public static byte[] argon2id(byte[] password, byte[] salt, int iterations, int memoryKb, int parallelism, int length)
    {
        return argon2id(password, salt, null, null, iterations, memoryKb, parallelism, length);
    }

    /**
     * Generates a secure hash using the Argon2id algorithm with the specified parameters.
     *
     * @param password The password to be hashed as a byte array.
     * @param salt The salt to be used in the hash function as a byte array.
     * @param secret An optional secret byte array for additional security.
     * @param additional Additional associated data to be included in the hash computation.
     * @param iterations The number of iterations to process the password.
     * @param memoryKb The amount of memory (in kilobytes) to be used during hashing.
     * @param parallelism The degree of parallelism for processing.
     * @param length The length of the resulting hash in bytes.
     * @return The generated hash as a byte array.
     */
    private static byte[] argon2id(byte[] password, byte[] salt, byte[] secret, byte[] additional, int iterations, int memoryKb, int parallelism, int length)
    {
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withVersion(Argon2Parameters.ARGON2_VERSION_13).withIterations(iterations)
                .withMemoryAsKB(memoryKb).withParallelism(parallelism).withSalt(salt).withSecret(secret).withAdditional(additional).build());
        byte[] hash = new byte[length];
        generator.generateBytes(password, hash);
        return hash;
    }

    /**
     * Stretches a password with Argon2id at the one cost of the protocol, for the key that locks a file and for signing in.
     *
     * @param password The password, encoded as UTF-8.
     * @param salt The salt.
     * @return The 32 byte key.
     */
    public static byte[] fileKey(String password, byte[] salt)
    {
        if(password == null || password.isEmpty())
        {
            throw new CryptographyException("Passwords cannot be empty");
        }

        return argon2id(password.getBytes(StandardCharsets.UTF_8), salt, ARGON2_ITERATIONS, ARGON2_MEMORY_KB, ARGON2_PARALLELISM, KEY_LENGTH);
    }

    /**
     * Compares two byte arrays in constant time.
     *
     * @param a The first array.
     * @param b The second array.
     * @return True if both arrays are equal.
     */
    public static boolean constantTimeEquals(byte[] a, byte[] b)
    {
        return MessageDigest.isEqual(a, b);
    }

    /**
     * Checks the primitives against test vectors: RFC 7748 section 6.1 (X25519), RFC 5869 A.1 (HKDF), FIPS 180-4
     * (SHA-256), RFC 4231 section 4.3 (HMAC-SHA256), RFC 8439 section 2.8.2 (ChaCha20-Poly1305), and vectors of
     * this protocol for seed key generation (ML-DSA-65, the hybrid KEM) and hybrid encapsulation, which other
     * implementations reproduce with their own FIPS 203/204 primitives. Servers and clients run this
     * once before using any key.
     *
     * @throws SocialboxException If a primitive does not reproduce its test vector.
     */
    public static void selfTest()
    {
        HexFormat hex = HexFormat.of();
        byte[] alice = hex.parseHex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a");
        byte[] alicePublic = new byte[X25519_LENGTH];
        X25519.generatePublicKey(alice, 0, alicePublic, 0);
        requireVector("X25519 public key", "8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a", alicePublic);
        requireVector("X25519 shared secret", "4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742",
                x25519(alice, hex.parseHex("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f")));

        requireVector("HKDF-SHA256", "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
                hkdf(hex.parseHex("000102030405060708090a0b0c"), hex.parseHex("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b"),
                        hex.parseHex("f0f1f2f3f4f5f6f7f8f9"), 42));

        requireVector("SHA-256", "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hash("abc".getBytes(StandardCharsets.UTF_8)));
        requireVector("HMAC-SHA256", "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
                hmac("Jefe".getBytes(StandardCharsets.UTF_8), "what do ya want for nothing?".getBytes(StandardCharsets.UTF_8)));

        byte[] ones = new byte[32];
        byte[] twos = new byte[16];
        byte[] threes = new byte[8];
        byte[] fours = new byte[12];
        Arrays.fill(ones, (byte) 1);
        Arrays.fill(twos, (byte) 2);
        Arrays.fill(threes, (byte) 3);
        Arrays.fill(fours, (byte) 4);
        requireVector("Argon2id", "0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659", argon2id(ones, twos, threes, fours, 3, 32, 4, 32));

        byte[] aeadKey = hex.parseHex("808182838485868788898a8b8c8d8e8f909192939495969798999a9b9c9d9e9f");
        byte[] aeadNonce = hex.parseHex("070000004041424344454647");
        byte[] aeadAad = hex.parseHex("50515253c0c1c2c3c4c5c6c7");
        byte[] sunscreen = ("Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it.")
                .getBytes(StandardCharsets.UTF_8);
        byte[] ciphertext = encrypt(aeadKey, aeadNonce, sunscreen, aeadAad);
        requireVector("ChaCha20-Poly1305 tag", "1ae10b594f09e26a7e902ecbd0600691", Arrays.copyOfRange(ciphertext, sunscreen.length, ciphertext.length));
        requireVector("ChaCha20-Poly1305 decryption", HexFormat.of().formatHex(sunscreen), decrypt(aeadKey, aeadNonce, ciphertext, aeadAad));

        SigningKeyPair signing = signingKeyPairFromSeed(sequence(0));
        requireVector("ML-DSA-65 public key (SHA-256)", VECTOR_ML_DSA_PUBLIC, hash(signing.publicKey().raw()));
        byte[] message = LpWriter.label(DomainLabel.CONTENT_SIGNATURE).toByteArray();
        if(!verify(signing.publicKey(), message, sign(signing, message)))
        {
            throw new CryptographyException("The platform's ML-DSA-65 does not verify its own signature; check the security provider");
        }

        KeyExchangeKeyPair kem = keyExchangeKeyPairFromSeed(sequence(32));
        requireVector("x25519-mlkem768 public key (SHA-256)", VECTOR_KEM_PUBLIC, hash(kem.publicKey().raw()));
        Encapsulation encapsulation = encapsulate(kem.publicKey(), sequence(64), sequence(96));
        requireVector("x25519-mlkem768 ciphertext (SHA-256)", VECTOR_KEM_CIPHERTEXT, hash(encapsulation.ciphertext()));
        requireVector("x25519-mlkem768 shared secret", VECTOR_KEM_SECRET, encapsulation.secret());
        requireVector("x25519-mlkem768 decapsulation", VECTOR_KEM_SECRET, decapsulate(kem, encapsulation.ciphertext()));
    }

    /**
     * Returns the 32 bytes {@code start, start + 1, ..., start + 31}, the seeds and randomness of the test vectors.
     *
     * @param start The first byte.
     * @return The bytes.
     */
    static byte[] sequence(int start)
    {
        byte[] bytes = new byte[32];
        for(int i = 0; i < bytes.length; i++)
        {
            bytes[i] = (byte) (start + i);
        }

        return bytes;
    }

    /**
     * Requires a computed value to equal a test vector.
     *
     * @param name The primitive.
     * @param expected The expected value (hex).
     * @param actual The computed value.
     * @throws SocialboxException If they differ.
     */
    private static void requireVector(String name, String expected, byte[] actual)
    {
        if(!MessageDigest.isEqual(HexFormat.of().parseHex(expected), actual))
        {
            throw new CryptographyException(String.format("The platform's %s does not reproduce its test vector; check the security provider", name));
        }
    }

    /**
     * Concatenates byte arrays.
     *
     * @param parts The arrays to concatenate.
     * @return The concatenation.
     */
    public static byte[] concat(byte[]... parts)
    {
        int length = 0;
        for(byte[] part : parts)
        {
            length += part.length;
        }

        byte[] result = new byte[length];
        int offset = 0;
        for(byte[] part : parts)
        {
            System.arraycopy(part, 0, result, offset, part.length);
            offset += part.length;
        }

        return result;
    }
}