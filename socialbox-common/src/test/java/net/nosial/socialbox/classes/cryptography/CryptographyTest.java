package net.nosial.socialbox.classes.cryptography;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;

import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import org.bouncycastle.crypto.params.MLKEMParameters;
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters;
import org.junit.jupiter.api.Test;

import javax.crypto.KEM;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CryptographyTest
{
    private static final HexFormat HEX = HexFormat.of();

    @Test
    public void testMalformedMlKemKeyIsRefused()
    {
        byte[] raw = KeyExchangeKeyPair.generate().publicKey().raw().clone();
        Arrays.fill(raw, 32, 35, (byte) 0xFF);
        assertThrows(RuntimeException.class, () -> Cryptography.encapsulate(new TypedKey(Algorithm.X25519_MLKEM768, raw)));
    }

    @Test
    public void testMlDsaVectorAndSignatures()
    {
        SigningKeyPair keyPair = Cryptography.signingKeyPairFromSeed(Cryptography.sequence(0));
        assertArrayEquals(HEX.parseHex("d666806e11cee19a7c989f7445f90dd419cf4d2d51db8c0fdb4c0f0a542238c9"), Cryptography.hash(keyPair.publicKey().raw()));
        assertEquals(Algorithm.ML_DSA_65.getPublicKeyLength(), keyPair.publicKey().raw().length);

        byte[] signature = keyPair.sign(new byte[0]);
        assertEquals(Algorithm.ML_DSA_65.getOutputLength(), signature.length);
        assertTrue(Cryptography.verify(keyPair.publicKey(), new byte[0], signature));
        assertFalse(Cryptography.verify(keyPair.publicKey(), new byte[]{1}, signature));
        assertFalse(Cryptography.verify(SigningKeyPair.generate().publicKey(), new byte[0], signature));

        byte[] tampered = signature.clone();
        tampered[100] ^= 1;
        assertFalse(Cryptography.verify(keyPair.publicKey(), new byte[0], tampered));
        assertFalse(Cryptography.verify(keyPair.publicKey(), new byte[0], Arrays.copyOf(signature, 64)));
    }

    @Test
    public void testSelfTest()
    {
        Cryptography.selfTest();
    }

    @Test
    public void testMlDsaInteroperatesWithJdk() throws Exception
    {
        byte[] seed = Cryptography.randomBytes(32);
        SigningKeyPair keyPair = Cryptography.signingKeyPairFromSeed(seed);
        byte[] expanded = keyPair.expanded().getEncoded();
        assertEquals(4032, expanded.length);
        PrivateKey jdkPrivate = KeyFactory.getInstance("ML-DSA").generatePrivate(new PKCS8EncodedKeySpec(
                Cryptography.concat(HEX.parseHex("30820fd8020100300b060960864801650304031204820fc404820fc0"), expanded)));
        Signature signer = Signature.getInstance("ML-DSA");
        signer.initSign(jdkPrivate);
        signer.update(new byte[]{1, 2, 3});
        assertTrue(Cryptography.verify(keyPair.publicKey(), new byte[]{1, 2, 3}, signer.sign()));

        PublicKey jdkPublic = KeyFactory.getInstance("ML-DSA").generatePublic(new X509EncodedKeySpec(
                Cryptography.concat(HEX.parseHex("308207b2300b0609608648016503040312038207a100"), keyPair.publicKey().raw())));
        Signature verifier = Signature.getInstance("ML-DSA");
        verifier.initVerify(jdkPublic);
        verifier.update(new byte[]{4});
        assertTrue(verifier.verify(keyPair.sign(new byte[]{4})));
    }

    @Test
    public void testHybridKem()
    {
        KeyExchangeKeyPair keyPair = Cryptography.keyExchangeKeyPairFromSeed(Cryptography.sequence(32));
        assertArrayEquals(HEX.parseHex("844af4e4e0adac641effcaed7f15ba1b0163aea4c8685ba3b8e6c8265a39c87b"), Cryptography.hash(keyPair.publicKey().raw()));
        Cryptography.Encapsulation vector = Cryptography.encapsulate(keyPair.publicKey(), Cryptography.sequence(64), Cryptography.sequence(96));
        assertArrayEquals(HEX.parseHex("36d963ea753b126f20ed22850b8db547dc5a59763ce50dde480a5ac32f66eee0"), vector.secret());

        Cryptography.Encapsulation encapsulation = KeyExchangeKeyPair.encapsulate(keyPair.publicKey());
        assertEquals(Algorithm.X25519_MLKEM768.getOutputLength(), encapsulation.ciphertext().length);
        assertArrayEquals(encapsulation.secret(), keyPair.decapsulate(encapsulation.ciphertext()));
        assertFalse(Arrays.equals(encapsulation.secret(), KeyExchangeKeyPair.generate().decapsulate(encapsulation.ciphertext())));

        byte[] mlkemTampered = encapsulation.ciphertext();
        mlkemTampered[10] ^= 1;
        assertFalse(Arrays.equals(encapsulation.secret(), keyPair.decapsulate(mlkemTampered)));

        byte[] x25519Tampered = encapsulation.ciphertext();
        x25519Tampered[x25519Tampered.length - 5] ^= 1;
        assertFalse(Arrays.equals(encapsulation.secret(), keyPair.decapsulate(x25519Tampered)));

        assertCryptography(() -> keyPair.decapsulate(Arrays.copyOf(encapsulation.ciphertext(), 1088)));
        assertCryptography(() -> KeyExchangeKeyPair.encapsulate(SigningKeyPair.generate().publicKey()));
    }

    @Test
    public void testMlKemInteroperatesWithJdk() throws Exception
    {
        byte[] seed = Cryptography.randomBytes(32);
        KeyExchangeKeyPair keyPair = Cryptography.keyExchangeKeyPairFromSeed(seed);
        byte[] label = LpWriter.label(DomainLabel.KEM_SEED).toByteArray();
        byte[] mlkemSeed = Arrays.copyOf(Cryptography.hkdf(Cryptography.hash(label), seed, label, 96), 64);
        // This JDK reads only the expanded decapsulation key (an OCTET STRING inside the PKCS #8 privateKey), so it is
        // expanded from the same seed; the JDK decapsulating correctly still proves our public key matches the seed
        byte[] expanded = new MLKEMPrivateKeyParameters(MLKEMParameters.ml_kem_768, mlkemSeed).getEncoded();
        PrivateKey jdkPrivate = KeyFactory.getInstance("ML-KEM").generatePrivate(new PKCS8EncodedKeySpec(
                Cryptography.concat(HEX.parseHex("30820978020100300b06096086480165030404020482096404820960"), expanded)));
        PublicKey jdkPublic = KeyFactory.getInstance("ML-KEM").generatePublic(new X509EncodedKeySpec(
                Cryptography.concat(HEX.parseHex("308204b2300b0609608648016503040402038204a100"), Arrays.copyOf(keyPair.publicKey().raw(), 1184))));
        KEM kem = KEM.getInstance("ML-KEM");
        KEM.Encapsulated encapsulated = kem.newEncapsulator(jdkPublic).encapsulate();
        assertArrayEquals(encapsulated.key().getEncoded(), kem.newDecapsulator(jdkPrivate).decapsulate(encapsulated.encapsulation()).getEncoded());
    }

    @Test
    public void testX25519RejectsZeroSecret()
    {
        KeyExchangeKeyPair keyPair = KeyExchangeKeyPair.generate();
        byte[] raw = keyPair.publicKey().raw();
        Arrays.fill(raw, 1184, raw.length, (byte) 0);
        assertCryptography(() -> KeyExchangeKeyPair.encapsulate(new TypedKey(Algorithm.X25519_MLKEM768, raw)));
    }

    @Test
    public void testHkdfVector()
    {
        byte[] okm = Cryptography.hkdf(HEX.parseHex("000102030405060708090a0b0c"), HEX.parseHex("0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b"),
                HEX.parseHex("f0f1f2f3f4f5f6f7f8f9"), 42);
        assertArrayEquals(HEX.parseHex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"), okm);
    }

    @Test
    public void testAeadRoundTripAndTampering()
    {
        byte[] key = Cryptography.randomBytes(32);
        byte[] aad = "header".getBytes(StandardCharsets.UTF_8);
        byte[] sealed = Cryptography.seal(key, "hello".getBytes(StandardCharsets.UTF_8), aad);
        assertEquals("hello", new String(Cryptography.unseal(key, sealed, aad), StandardCharsets.UTF_8));

        byte[] tampered = sealed.clone();
        tampered[tampered.length - 1] ^= 1;
        assertCryptography(() -> Cryptography.unseal(key, tampered, aad));
        assertCryptography(() -> Cryptography.unseal(key, sealed, "other".getBytes(StandardCharsets.UTF_8)));
        assertCryptography(() -> Cryptography.unseal(Cryptography.randomBytes(32), sealed, aad));
    }

    @Test
    public void testTypedKeys()
    {
        SigningKeyPair keyPair = SigningKeyPair.generate();
        assertEquals(keyPair.publicKey(), TypedKey.parse(keyPair.publicKey().toString()));
        assertEquals(keyPair.publicKey(), SigningKeyPair.fromPrivateString(keyPair.toPrivateString()).publicKey());
        assertCryptography(() -> TypedKey.parse("rsa:AAAA"));
        assertCryptography(() -> TypedKey.parse("ml-dsa-65:AAAA"));
        assertCryptography(() -> TypedKey.parse("hkdf-sha256:AAAA"));
        assertCryptography(() -> SigningKeyPair.fromPrivateString(KeyExchangeKeyPair.generate().toPrivateString()));
        assertCryptography(() -> KeyExchangeKeyPair.fromPrivateString(keyPair.toPrivateString()));
        assertCryptography(() -> TypedKey.parse("no-prefix"));
    }

    @Test
    public void testPasswordAuthenticator()
    {
        PeerAddress address = PeerAddress.parse("john@example.com");
        SigningKeyPair account = SigningKeyPair.generate();
        byte[] passwordKey = PasswordAuthenticator.passwordKey(address, account);
        SigningKeyPair key = PasswordAuthenticator.derive(address, passwordKey, "example.com", "hunter2");
        assertEquals(key.publicKey(), PasswordAuthenticator.derive(address, passwordKey, "example.com", "hunter2").publicKey());
        assertNotEquals(key.publicKey(), PasswordAuthenticator.derive(address, passwordKey, "example.com", "hunter3").publicKey());
        assertNotEquals(key.publicKey(), PasswordAuthenticator.derive(address, passwordKey, "example.org", "hunter2").publicKey());
        assertNotEquals(key.publicKey(), PasswordAuthenticator.derive(address, PasswordAuthenticator.passwordKey(address, SigningKeyPair.generate()), "example.com",
                "hunter2").publicKey(), "the password alone is enough to test guesses");
    }

    @Test
    public void testPasswordProofIsBoundToItsSession()
    {
        SigningKeyPair key = SigningKeyPair.generate();
        TypedKey session = SigningKeyPair.generate().publicKey();
        UUID uuid = UUID.randomUUID();
        byte[] proof = key.sign(PasswordAuthenticator.tbs("example.com", "verificationAuthenticatePassword", uuid, session));
        assertTrue(Cryptography.verify(key.publicKey(), PasswordAuthenticator.tbs("example.com", "verificationAuthenticatePassword", uuid, session), proof));
        assertFalse(Cryptography.verify(key.publicKey(), PasswordAuthenticator.tbs("example.org", "verificationAuthenticatePassword", uuid, session), proof));
        assertFalse(Cryptography.verify(key.publicKey(), PasswordAuthenticator.tbs("example.com", "settingsDeletePassword", uuid, session), proof));
        assertFalse(Cryptography.verify(key.publicKey(), PasswordAuthenticator.tbs("example.com", "verificationAuthenticatePassword", UUID.randomUUID(), session), proof));
        assertFalse(Cryptography.verify(key.publicKey(), PasswordAuthenticator.tbs("example.com", "verificationAuthenticatePassword", uuid,
                SigningKeyPair.generate().publicKey()), proof));
    }
}
