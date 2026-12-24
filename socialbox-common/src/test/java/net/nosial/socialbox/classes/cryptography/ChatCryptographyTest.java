package net.nosial.socialbox.classes.cryptography;

import static net.nosial.socialbox.ErrorAssert.assertCryptography;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.spaces.SpaceType;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatRekeySeal;
import net.nosial.socialbox.objects.chats.DirectEvent;
import net.nosial.socialbox.objects.cryptography.KeyExchangeKeyPair;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.spaces.SpaceKeySlot;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ChatCryptographyTest
{
    private static final UUID RECORD = Uuids.generate();
    private static final PeerAddress ALICE = PeerAddress.parse("alice@coffee.com");

    @Test
    public void testMessageSignature()
    {
        SigningKeyPair session = SigningKeyPair.generate();
        ChatContent content = ChatContent.text("Hello");
        ChatMessage message = ChatMessage.create("#lounge@coffee.com", ALICE, ChatMessageType.MESSAGE, null, null, content, session);
        assertTrue(message.verifySignature());
        assertTrue(message.matches(ChatMessage.encode(content)));
        assertFalse(message.matches(ChatMessage.encode(ChatContent.text("Goodbye"))));
        ChatMessage moved = new ChatMessage("#other@coffee.com", message.messageUuid(), message.author(), message.type(), null, null,
                message.contentSha256(), message.time(), message.signer(), message.signature());
        assertFalse(moved.verifySignature());
    }

    @Test
    public void testEnvelopeBinding()
    {
        byte[] key = ChatCryptography.generateKey();
        UUID chatUuid = Uuids.generate();
        ChatMessage message = ChatMessage.create(ChatMessage.direct(chatUuid), ALICE, ChatMessageType.MESSAGE, null, null, ChatContent.text("Hi"), SigningKeyPair.generate());
        ChatEnvelope envelope = ChatCryptography.seal(key, chatUuid, 1, new DirectEvent(message, ChatContent.text("Hi")));
        assertEquals("Hi", ChatCryptography.open(key, envelope).content().text());

        ChatEnvelope otherChat = new ChatEnvelope(Uuids.generate(), envelope.eventUuid(), 1, envelope.sealed(), 0);
        ChatEnvelope otherEvent = new ChatEnvelope(chatUuid, Uuids.generate(), 1, envelope.sealed(), 0);
        ChatEnvelope otherEpoch = new ChatEnvelope(chatUuid, envelope.eventUuid(), 2, envelope.sealed(), 0);
        assertCryptography(() -> ChatCryptography.open(key, otherChat));
        assertCryptography(() -> ChatCryptography.open(key, otherEvent));
        assertCryptography(() -> ChatCryptography.open(key, otherEpoch));
        assertCryptography(() -> ChatCryptography.open(ChatCryptography.generateKey(), envelope));
    }

    @Test
    public void testRekeyNeedsTheOldKeyAndTheSealedSecret()
    {
        PeerAddress bob = PeerAddress.parse("bob@teapot.com");
        KeyExchangeKeyPair aliceKeys = KeyExchangeKeyPair.generate();
        KeyExchangeKeyPair bobKeys = KeyExchangeKeyPair.generate();
        UUID chatUuid = Uuids.generate();
        byte[] key = ChatCryptography.generateKey();
        byte[] secret = ChatCryptography.generateKey();
        ChatRekeySeal forAlice = ChatCryptography.sealRekey(chatUuid, 2, ALICE, generation(3, aliceKeys), secret);
        ChatRekeySeal forBob = ChatCryptography.sealRekey(chatUuid, 2, bob, generation(1, bobKeys), secret);
        assertArrayEquals(forAlice.check(), forBob.check());

        ChatContent content = new ChatContent(null, null, null, null, null, List.of(forAlice, forBob), 2, null);
        ChatMessage message = ChatMessage.create(ChatMessage.direct(chatUuid), ALICE, ChatMessageType.REKEY, null, null, content, SigningKeyPair.generate());
        List<ChatRekeySeal> seals = ChatCryptography.open(key, ChatCryptography.seal(key, chatUuid, 1, new DirectEvent(message, content))).content().seals();
        byte[] next = ChatCryptography.rekey(key, chatUuid, 2, ChatCryptography.openRekey(chatUuid, 2, seals.getFirst(), aliceKeys));
        assertArrayEquals(next, ChatCryptography.rekey(key, chatUuid, 2, ChatCryptography.openRekey(chatUuid, 2, seals.getLast(), bobKeys)));

        assertCryptography(() -> ChatCryptography.openRekey(chatUuid, 2, forBob, KeyExchangeKeyPair.generate()));
        assertFalse(Arrays.equals(next, ChatCryptography.rekey(ChatCryptography.generateKey(), chatUuid, 2, secret)));

        assertCryptography(() -> ChatCryptography.openRekey(Uuids.generate(), 2, forBob, bobKeys));
        assertCryptography(() -> ChatCryptography.openRekey(chatUuid, 3, forBob, bobKeys));
        assertCryptography(() -> ChatCryptography.openRekey(chatUuid, 2, new ChatRekeySeal(2, forBob.seal(), forBob.check()), bobKeys));
        assertCryptography(() -> ChatCryptography.openRekey(chatUuid, 2, new ChatRekeySeal(1, forBob.seal(), new byte[32]), bobKeys));
    }

    private static Generation generation(int number, KeyExchangeKeyPair keys)
    {
        return new Generation(number, keys.publicKey(), new byte[32], List.of(), null, 0, 0);
    }

    @Test
    public void testSpaceTypesAreSeparated()
    {
        byte[] nonce = Cryptography.randomBytes(16);
        byte[] secret = SpaceCryptography.generateSecret();
        assertNotEquals(SpaceCryptography.accessKey(SpaceType.BOARD, nonce, 1, secret).publicKey(), SpaceCryptography.accessKey(SpaceType.CHAT, nonce, 1, secret).publicKey());
        assertFalse(Arrays.equals(SpaceCryptography.contentKey(SpaceType.BOARD, nonce, 1, secret), SpaceCryptography.contentKey(SpaceType.CHAT, nonce, 1, secret)));

        BoardAddress board = BoardAddress.parse("!" + "ab".repeat(32) + "@coffee.com");
        ChatAddress chat = ChatAddress.parse("#" + "ab".repeat(32) + "@coffee.com");
        UUID session = UUID.randomUUID();
        SigningKeyPair access = SpaceCryptography.accessKey(SpaceType.CHAT, nonce, 1, secret);
        SpaceProof proof = SpaceCryptography.prove(access, false, chat, 1, session, "spacesGetRecords", new byte[32]);
        assertTrue(Cryptography.verify(access.publicKey(), SpaceCryptography.proofInput(chat, 1, session, "spacesGetRecords", new byte[32], proof.time()), proof.signature()));
        assertFalse(Cryptography.verify(access.publicKey(), SpaceCryptography.proofInput(board, 1, session, "spacesGetRecords", new byte[32], proof.time()), proof.signature()));

        byte[] sealed = SpaceCryptography.seal(SpaceCryptography.contentKey(SpaceType.CHAT, nonce, 1, secret), chat, 1, RECORD, new byte[]{1, 2, 3});
        assertArrayEquals(new byte[]{1, 2, 3}, SpaceCryptography.open(SpaceCryptography.contentKey(SpaceType.CHAT, nonce, 1, secret), chat, 1, RECORD, sealed));
    }

    @Test
    public void testEpochLink()
    {
        byte[] nonce = Cryptography.randomBytes(16);
        ChatAddress chat = ChatAddress.parse("#" + "ef".repeat(32) + "@coffee.com");
        SpaceSecrets first = new SpaceSecrets(1, SpaceCryptography.generateSecret(),
                SpaceCryptography.generateSecret());
        byte[] next = SpaceCryptography.contentKey(SpaceType.CHAT, nonce, 2, SpaceCryptography.generateSecret());
        UUID record = Uuids.generate();
        byte[] link = SpaceCryptography.sealLink(next, chat, 2, record, first);
        assertArrayEquals(first.member(), SpaceCryptography.openLink(next, chat, 2, record, link).member());
        assertEquals(1, SpaceCryptography.openLink(next, chat, 2, record, link).epoch());
        assertCryptography(() -> SpaceCryptography.openLink(next, chat, 3, record, link));
        assertCryptography(() -> SpaceCryptography.open(next, chat, 2, record, link));
    }

    @Test
    public void testKeySlots()
    {
        ChatAddress chat = ChatAddress.parse("#" + "a".repeat(64) + "@example.com");
        PeerAddress bob = PeerAddress.parse("bob@example.org");
        KeyExchangeKeyPair key = Cryptography.generateKeyExchangeKeyPair();
        byte[] nonce = Cryptography.randomBytes(SpaceCryptography.NONCE_LENGTH);
        SpaceSecrets full = new SpaceSecrets(2, SpaceCryptography.generateSecret(), SpaceCryptography.generateSecret());
        byte[] tag = SpaceCryptography.slotTag(SpaceType.CHAT, nonce, 2, SpaceCryptography.generateSecret(), bob, 1);
        SpaceKeySlot manager = SpaceCryptography.sealSlot(chat, tag, bob, key.publicKey(), full);
        SpaceKeySlot member = SpaceCryptography.sealSlot(chat, tag, bob, key.publicKey(), new SpaceSecrets(2, full.member(), null));
        assertTrue(manager.isWellFormed());
        assertTrue(member.isWellFormed(), "a member's slot looks like a manager's");
        assertArrayEquals(full.admin(), SpaceCryptography.openSlot(chat, 2, manager, bob, key).admin());
        assertNull(SpaceCryptography.openSlot(chat, 2, member, bob, key).admin());
        assertCryptography(() -> SpaceCryptography.openSlot(chat, 3, manager, bob, key));
        assertCryptography(() -> SpaceCryptography.openSlot(chat, 2, manager, bob, Cryptography.generateKeyExchangeKeyPair()));
        assertCryptography(() -> SpaceCryptography.openSlot(chat, 2, new SpaceKeySlot(new byte[SpaceKeySlot.TAG_LENGTH], manager.encapsulation(),
                manager.wrappedKey()), bob, key));

        SealedKey beside = SpaceCryptography.sealBeside(chat, 2, RECORD, bob, key.publicKey(), full.admin());
        assertArrayEquals(full.admin(), SpaceCryptography.openBeside(chat, 2, RECORD, beside, key));
        assertCryptography(() -> SpaceCryptography.openBeside(chat, 2, UUID.randomUUID(), beside, key));
    }
}
