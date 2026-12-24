package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.classes.Uuids;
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
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import net.nosial.socialbox.objects.chats.ChatRekeySeal;
import net.nosial.socialbox.objects.cryptography.CryptographyParameters;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.management.ManagementLogEntry;
import net.nosial.socialbox.objects.protocol.ClientFinish;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        assertVector("3cd20483e04b56d8d31879bfe14a27bb079df51bdf7a3cf718a829b9ee3d1b81", genesis.hash());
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
    public void testSyncStore()
    {
        assertVector("10d5852557876659e844b30092541f3d8859d7959defc25ea7e82b0a38557660", SyncCryptography.digestKey(ALICE, 1, Cryptography.sequence(0)));
        assertVector("d5fe0b893d21b2f1d91dbe97bfc8097c9e113646bbeca4953b2ac12dfb17f41e",
                SyncCryptography.headId(SyncCryptography.indexKey(ALICE, Cryptography.sequence(0)), "core.contacts"));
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
        ClientHello client = new ClientHello("1.0", CryptographyParameters.DEFAULT, KEX, "example.com");
        byte[] transcript = Transcript.compute(client, new ServerHello("1.0", U, new byte[1120], SIGN, null));
        assertVector("aba2a9390773786b627f59c26df419840ebb01c095f689472db59283c1e72cf2", transcript);
        SessionKeys keys = SessionKeys.derive(transcript, Cryptography.sequence(0));
        assertVector("abf610cb34c49669c5491bb64a1ff8446d1922812eb3739216b5062a2f50ca6b", keys.clientToServer());
        assertVector("23ff4da07251a52ea1a01bedf8e9500c28868009a65d90ed123ababa9da50b34", keys.serverToClient());
        assertVector("0195a400e2fecdb67fa552ee230879d13b73fe08fa2788bb911308c18290d997", new ClientFinish(ALICE, SIGN, null, null, null, "test", "1.0", null, null).hash());
    }

    @Test
    public void testPrivateSpace()
    {
        byte[] nonce = Arrays.copyOf(Cryptography.sequence(0), SpaceCryptography.NONCE_LENGTH);
        assertVector("829da1fcdd39a90e787cf98c00626ab0a989346b7a163805f8c5e5e656c026a7", SpaceCryptography.contentKey(SpaceType.CHAT, nonce, 1, Cryptography.sequence(0)));
        SpaceSecrets first = new SpaceSecrets(1, Cryptography.sequence(0), Cryptography.sequence(32));
        assertVector("b999e59990b28f957497c617c3707958e55370c189c46d290dd3816f5992f269", SpaceCryptography.recordKey(SpaceType.CHAT,
                SpaceCryptography.contentKey(SpaceType.CHAT, nonce, 1, first.member()), U));
        assertVector("4eef2a1b1385b29c947adb839e39bde4f7c323c48fc75effd0935857d7f2677a", SpaceCryptography.signalKey(SpaceType.CHAT, nonce, first));
        assertVector("528029c525414ce8376fe223b17a5279", SpaceCryptography.slotTag(SpaceType.CHAT, nonce, 2, first.member(), ALICE, 1));
        assertVector("f15e2fc80012251a351d120da876f6b469909d177c5d1c510e5915306f66e81f", SpaceCryptography.streamNext(SpaceCryptography.streamStart(
                ChatAddress.parse("#group@example.com")), U, Cryptography.sequence(0)));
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

    @Test
    public void testPassword()
    {
        SigningKeyPair account = Cryptography.signingKeyPairFromSeed(Cryptography.sequence(0));
        byte[] passwordKey = PasswordAuthenticator.passwordKey(ALICE, account);
        assertVector("898e7265feb6c8943711b694d17bed8ccb27f573b38c8a4153f2b8372c7255c1", passwordKey);
        assertVector("19cb68ba0dc840e81d22064f4c6d1358b792a4d338375188c2d8d6dd1a815431", PasswordAuthenticator.seed(ALICE, passwordKey, "example.com", "password"));
        assertVector("6456a6e7de2687480987f3cbc433562fb00bf68fbcb4cf8dfec962f30b9d6c58",
                Cryptography.hash(PasswordAuthenticator.derive(ALICE, passwordKey, "example.com", "password").publicKey().raw()));
        assertVector("e1680426d4577b4ad6c5bab7768aa80c91399408469f234a73f2ae0b93ab1b51",
                Cryptography.hash(PasswordAuthenticator.tbs("example.com", "verificationAuthenticatePassword", U, SIGN)));
    }

    @Test
    public void testTicketProof()
    {
        byte[] ticket = Cryptography.sequence(0);
        assertVector("93c3de5a82e27e11ecc0931cba0f8bf5", TicketProof.id(ticket));
        assertVector("9ece2652a3e5773eb6d628d283d57a166cc887e5911d5b336c014095e033799e",
                TicketProof.compute(ticket, "GET", "data", "/", 1, 0, null, 0, TicketProof.emptyHash()));
        assertVector("924ac25699f718d36a748475c4a78e7d52c731dcf4a4ffb910c49196ffb97928",
                TicketProof.compute(ticket, "PUT", "data", "/", 2, 3, "", 5, Cryptography.hash("hello".getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    public void testManagementLogEntry()
    {
        ManagementLogEntry entry = ManagementLogEntry.create("example.com", 1, new byte[32], U, ALICE, "managementBlock", "host@example.org", null, "spam", 1);
        assertVector("4e03f05cd2f89aabb8c8c10abb0e087037b83532559eaeaf5084598cc4bcde36", entry.hash());
        assertTrue(entry.isIntact("example.com"));
        assertFalse(entry.isIntact("example.org"));

        ManagementLogEntry next = ManagementLogEntry.create("example.com", 2, entry.hash(), U, ALICE, "managementUnblock", "host@example.org", null, null, 2);
        assertTrue(next.follows(entry));
        assertFalse(entry.follows(next));
        ManagementLogEntry changed = new ManagementLogEntry(U, ALICE, "managementBlock", "host@example.net", null, 1, "spam", 1, entry.previous(), entry.hash());
        assertFalse(changed.isIntact("example.com"), "a changed entry kept its hash");
        ManagementLogEntry rewritten = ManagementLogEntry.create("example.com", 1, new byte[32], U, ALICE, "managementBlock", "host@example.net", null, "spam", 1);
        assertFalse(next.follows(rewritten), "a rewritten entry kept its place");
    }

    @Test
    public void testEncapsulation()
    {
        KeyExchangeKeyPair keys = Cryptography.keyExchangeKeyPairFromSeed(Cryptography.sequence(32));
        byte[] ciphertext = Cryptography.encapsulate(keys.publicKey(), Cryptography.sequence(64), Cryptography.sequence(96)).ciphertext();
        assertVector("04c24a6e2d503ed4e173933691249e4673f2b0bca81c65a3fab9778035b0fdee", Cryptography.hash(ciphertext));
        ciphertext[0] ^= 1;
        assertVector("904799b8b0726f58ef68c40efe8d17ca4ffb5b6d00f8499017ac9ee47f5f84f0", keys.decapsulate(ciphertext));
        ciphertext[0] ^= 1;
        ciphertext[1088] ^= 1;
        assertVector("754b57c5f4f335657bb1adfb9f67eecfdc8fa979a2007c2a63227c54cbe22cce", keys.decapsulate(ciphertext));
    }

    @Test
    public void testTransparencyMap()
    {
        SparseMerkleMap map = new SparseMerkleMap();
        map.put(Cryptography.sequence(0), Cryptography.sequence(64));
        assertVector("53994689c182a5194d7454dd58882ff6a2d189ed46b6fd51db106d11e59836c0", map.root());
        assertEquals(List.of(), map.prove(Cryptography.sequence(0)));
        map.put(Cryptography.sequence(32), Cryptography.sequence(96));
        assertVector("c194149eab0ed91421da3b2d5e2319b1712173c3c9b90c0c5bd4ce9eccc901cb", map.root());
        List<byte[]> proof = map.prove(Cryptography.sequence(0));
        assertEquals(3, proof.size());
        assertVector("00".repeat(32), proof.get(0));
        assertVector("00".repeat(32), proof.get(1));
        assertVector("5e3887940dca922ce651df4b3cf91a5b5d61bea3da6f9bc9075add68613dd590", proof.get(2));
    }

    @Test
    public void testFilePrefix()
    {
        assertVector("3b6d6f2100368662", Uuids.fileOwner(Cryptography.sequence(0), Cryptography.sequence(32)));
    }

    private static void assertVector(String expected, byte[] actual)
    {
        assertEquals(expected, HexFormat.of().formatHex(actual));
    }
}
