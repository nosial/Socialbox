package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.enums.contacts.ReachPassType;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.classes.protocol.Transcript;
import net.nosial.socialbox.enums.accounts.AccountLogEntryType;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatRekeySeal;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.protocol.ClientHello;
import net.nosial.socialbox.objects.protocol.SessionKeys;
import net.nosial.socialbox.objects.server.ServerHello;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class SpecVectorsTest
{
    private static final UUID U = UUID.fromString("00010203-0405-0607-0809-0a0b0c0d0e0f");
    private static final PeerAddress ALICE = PeerAddress.parse("alice@example.com");
    private static final TypedKey SIGN = new TypedKey(Algorithm.ML_DSA_65, new byte[1952]);
    private static final TypedKey KEX = new TypedKey(Algorithm.X25519_MLKEM768, new byte[1216]);

    @Test
    public void testRekey()
    {
        assertVector("43b6ba03eacef0a78b3ea795a60bcd6c5df924aeaf35343acf24fd7e436265a9",
                ChatCryptography.rekey(Cryptography.sequence(0), U, 2, Cryptography.sequence(32)));

        KeyExchangeKeyPair keys = Cryptography.keyExchangeKeyPairFromSeed(Cryptography.sequence(32));
        Cryptography.Encapsulation encapsulation = Cryptography.encapsulate(keys.publicKey(), Cryptography.sequence(64), Cryptography.sequence(96));
        SealedKey seal = new SealedKey(ALICE, encapsulation.ciphertext(),
                HexFormat.of().parseHex("81737d2e5abc1413031ca9fb4e75d1d6df0484cbbd517a5dbcc8a574f7f1d4d3a2546705f8ee5e0153e2025b7e344892"));
        // Opening it also checks the commitment
        assertArrayEquals(Cryptography.sequence(32), ChatCryptography.openRekey(U, 2, new ChatRekeySeal(1, seal,
                HexFormat.of().parseHex("c655549dc39380cdc3ecc486286117da7c52c203d7617cdc1d83e038f95dc22d")), keys));
    }

    @Test
    public void testSealed()
    {
        byte[] nonce = Arrays.copyOf(Cryptography.sequence(0), Cryptography.NONCE_LENGTH);
        byte[] aad = LpWriter.label(DomainLabel.CHAT_EVENT).uuid(U).uuid(U).integer(1).toByteArray();
        byte[] sealed = Cryptography.concat(nonce, Cryptography.encrypt(Cryptography.sequence(0), nonce, SyncCryptography.pad("hi".getBytes(StandardCharsets.UTF_8)), aad));
        assertVector("d52078751391b685e39dd5e2312d56de9ce17b8740517550800178b8782dd29e", Cryptography.hash(sealed));
    }

    @Test
    public void testAccountLogEntry()
    {
        AccountLogEntry genesis = new AccountLogEntry(ALICE, 0, new byte[0], AccountLogEntryType.GENESIS, SIGN, KEX, List.of(), null, null, 0, null, false, null, 1, SIGN,
                new byte[3309]);
        assertVector("5028544e134a5f4cddbf9d1d5ee702a90896216a145eecb0b94902d3b04e17c6", Cryptography.hash(genesis.tbs()));
        assertVector("a9399695bf4285d639a42deaa4dc6cae80889b9f66dbbf10327c79899910f7c3", genesis.hash());
    }

    @Test
    public void testGenerationKeys()
    {
        assertVector("13dacaf40afa7a381f5f537b3d53e337885091df580db96e0301462d7ba04586", SyncCryptography.rootCheck(ALICE, 1, Cryptography.sequence(0)));
        assertVector("78a0474ea21d76c883ffb7765346d26b4bbfbf1a682855148f63148db170e2ab", SyncCryptography.deliverySecret(ALICE, 1, Cryptography.sequence(32)));
        assertVector("ada011988280d1805cd347e03431af9041ec256e2e6c315f33c18ac95866a4bb", SyncCryptography.keepKey(ALICE, 1, Cryptography.sequence(32)));
        assertVector("010d57cda3f7e9553b0d2c17808c64f82c7b0381e3f99de36f556f7dec6807e1", SyncCryptography.chainedVault(ALICE, 1, Cryptography.sequence(0)));
    }

    @Test
    public void testFileKey()
    {
        assertVector("def6fd068289b9a0cf1114f8e978a2c4dab6faef377d895b9c2d59fc93fc5653",
                Cryptography.fileKey("password", Arrays.copyOf(Cryptography.sequence(0), 16)));
    }

    @Test
    public void testHandshake()
    {
        ClientHello client = new ClientHello("1.0", CryptographyParameters.DEFAULT, KEX, ALICE, SIGN, null, "example.com", "test", "1.0");
        byte[] transcript = Transcript.compute(client, new ServerHello("1.0", U, new byte[1120], SIGN, null));
        assertVector("74af8d57afc6881661399c1b1d2f2d5670d04f7896630016d119ed4eaf4566df", transcript);
        SessionKeys keys = SessionKeys.derive(transcript, Cryptography.sequence(0));
        assertVector("3b000c457b613d9593b3dde55945ffb622f1ffa407f65ec3dbe4c122e04635c6", keys.clientToServer());
        assertVector("4d062c8b7db0f66ea116c61ae651ca69ef32dbd230f05aa70ba694c88f6945d1", keys.serverToClient());
    }

    @Test
    public void testPrivateSpace()
    {
        byte[] nonce = Arrays.copyOf(Cryptography.sequence(0), SpaceCryptography.NONCE_LENGTH);
        assertVector("829da1fcdd39a90e787cf98c00626ab0a989346b7a163805f8c5e5e656c026a7", SpaceCryptography.contentKey(SpaceType.CHAT, nonce, 1, Cryptography.sequence(0)));
        assertVector("18b49cc61826e5b161746c9483ad6084405974eec46108f550268c9a217761b2",
                Cryptography.hash(SpaceCryptography.accessKey(SpaceType.CHAT, nonce, 1, Cryptography.sequence(0)).publicKey().raw()));
        assertVector("a4d04c1a0a536e0e4760a1858df72ecc5756afb5f3017b25de431fda8e9ac65f",
                Cryptography.hash(SpaceCryptography.adminKey(SpaceType.CHAT, nonce, 1, Cryptography.sequence(32)).publicKey().raw()));
        assertVector("b291d5f80c2e92f062e344f07e84b4bded6f56a8849b7363e44031081f9bad14",
                Cryptography.hash(SpaceCryptography.ownerKey(SpaceType.CHAT, nonce, Cryptography.sequence(64)).publicKey().raw()));
        assertEquals("4d7c957b124be9be9559091878f7576395e8661c4034475cc7a3ec08686a2703", SpaceCryptography.name(SpaceType.CHAT, "example.com", nonce, SIGN, SIGN));
    }

    @Test
    public void testSpaceHeadAndScopedPass()
    {
        assertVector("ac43e1d7eb8747c46d9a1f1580c73d195fdc5a2e2e7c7985bef53ed03446d833", SpaceCryptography.logHead(ChatAddress.parse("#group@example.com"), 3,
                Cryptography.sequence(0)));
        ReachPass scoped = new ReachPass(U, ReachPassType.LINK, Cryptography.sequence(0), null).scoped(U);
        assertEquals("9615579a-9eb5-8c5a-0b66-2251290e9c5d", scoped.scope().toString());
        assertVector("50e36cba98b526f51523190fa8cf2d5666f45011f4a073b2abc829ef8c15b719", scoped.token());
    }

    private static void assertVector(String expected, byte[] actual)
    {
        assertEquals(expected, HexFormat.of().formatHex(actual));
    }
}
