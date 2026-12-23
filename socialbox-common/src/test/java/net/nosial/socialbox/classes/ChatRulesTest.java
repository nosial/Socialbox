package net.nosial.socialbox.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.spaces.SpaceJoin;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatRekeySeal;
import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.Shareable;
import net.nosial.socialbox.objects.spaces.SpaceMembership;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ChatRulesTest
{
    private static final ChatAddress CHAT = ChatAddress.parse("#lounge@coffee.com");
    private static final ChatAddress PRIVATE = ChatAddress.parse("#" + "cd".repeat(32) + "@coffee.com");
    private static final PeerAddress OWNER = PeerAddress.parse("alice@coffee.com");
    private static final PeerAddress MEMBER = PeerAddress.parse("bob@teapot.com");
    private static final PeerAddress STRANGER = PeerAddress.parse("carol@coffee.com");
    private static final SigningKeyPair KEY = SigningKeyPair.generate();

    @Test
    public void testRosterDecidesPosting()
    {
        ChatState state = created(CHAT, ChatSettings.group("Lounge", null));
        assertTrue(ChatRules.canPost(state, MEMBER, true));
        assertFalse(ChatRules.canPost(state, MEMBER, false));
        ChatMessage message = ChatMessage.create(CHAT.toString(), MEMBER, ChatMessageType.MESSAGE, null, null, ChatContent.text("Hi"), KEY);
        assertNull(ChatRules.checkMessage(state, message, ChatContent.text("Hi"), null, true));
        assertNotNull(ChatRules.checkMessage(state, message, ChatContent.text("Hi"), null, false));
        assertNotNull(ChatRules.checkMessage(state, message, ChatContent.text(" "), null, true));
    }

    @Test
    public void testRoles()
    {
        ChatState state = created(CHAT, ChatSettings.group("Lounge", null));
        state = append(state, OWNER, ChatEntryType.ROLE, MEMBER, SpaceRole.ADMIN, List.of(SpacePermission.MODERATE));
        assertEquals(SpaceRole.ADMIN, state.roleOf(MEMBER));
        ChatState withAdmin = state;
        assertThrows(VerificationException.class, () -> append(withAdmin, OWNER, ChatEntryType.ROLE, STRANGER, SpaceRole.MEMBER, List.of()));
        assertThrows(VerificationException.class, () -> append(withAdmin, MEMBER, ChatEntryType.ROLE, STRANGER, SpaceRole.ADMIN, List.of()));
        assertThrows(VerificationException.class, () -> append(withAdmin, OWNER, ChatEntryType.LEAVE, null, null, null));
        state = append(state, OWNER, ChatEntryType.TRANSFER, MEMBER, null, null);
        assertEquals(MEMBER, state.getOwner());
        assertEquals(SpaceRole.ADMIN, state.roleOf(OWNER));
    }

    @Test
    public void testSettingsAndAuthors()
    {
        ChatSettings channel = new ChatSettings("News", null, SpacePosting.ADMINS, SpaceJoin.OPEN, false, false, 0, true, true, true);
        ChatState state = created(CHAT, channel);
        ChatMessage post = ChatMessage.create(CHAT.toString(), MEMBER, ChatMessageType.MESSAGE, null, null, ChatContent.text("Hi"), KEY);
        assertNotNull(ChatRules.checkMessage(state, post, ChatContent.text("Hi"), null, true));

        ChatRules.Target target = new ChatRules.Target(OWNER, ChatMessageType.MESSAGE, false);
        ChatMessage reaction = ChatMessage.create(CHAT.toString(), MEMBER, ChatMessageType.REACTION, Uuids.generate(), null, ChatContent.reaction("👍"), KEY);
        assertNotNull(ChatRules.checkMessage(state, reaction, ChatContent.reaction("👍"), target, true));
        ChatMessage edit = ChatMessage.create(CHAT.toString(), MEMBER, ChatMessageType.EDIT, Uuids.generate(), null, ChatContent.text("Mine now"), KEY);
        assertNotNull(ChatRules.checkMessage(state, edit, ChatContent.text("Mine now"), target, true));
    }

    @Test
    public void testPrivateMembership()
    {
        ChatState state = created(PRIVATE, ChatSettings.privateGroup("Secret", null));
        ChatState fresh = state;
        assertThrows(VerificationException.class, () -> append(fresh, MEMBER, ChatEntryType.JOIN, null, null, null));
        state = append(state, OWNER, ChatEntryType.INVITE, MEMBER, null, null);
        state = append(state, MEMBER, ChatEntryType.JOIN, null, null, null);
        assertEquals(SpaceRole.MEMBER, state.roleOf(MEMBER));
        assertTrue(ChatRules.canPost(state, MEMBER, false));
        assertTrue(SpaceRoles.has(state, MEMBER, SpacePermission.MODERATE));
        assertEquals(2, state.size());
    }

    @Test
    public void testRemoteAndInvitations()
    {
        ChatSettings local = new ChatSettings("Local", null, SpacePosting.MEMBERS, SpaceJoin.OPEN, true, true, 0, true, true, false);
        ChatState lounge = created(CHAT, local);
        assertNotNull(ChatRules.postRefusal(lounge, MEMBER, true));
        assertNull(ChatRules.postRefusal(lounge, STRANGER, true));

        ChatSettings secret = new ChatSettings("Secret", null, SpacePosting.MEMBERS, SpaceJoin.INVITE, true, true, 0, true, false, false);
        ChatState state = created(PRIVATE, secret);
        state = append(state, OWNER, ChatEntryType.INVITE, MEMBER, null, null);
        state = append(state, OWNER, ChatEntryType.INVITE, MEMBER, null, null);
        state = append(state, OWNER, ChatEntryType.WITHDRAW, MEMBER, null, null);
        assertTrue(state.getInvited().isEmpty());
        state = append(state, OWNER, ChatEntryType.INVITE, MEMBER, null, null);
        state = append(state, MEMBER, ChatEntryType.JOIN, null, null, null);
        assertNull(ChatRules.postRefusal(state, MEMBER, false));
        assertEquals("Not a member of this chat", ChatRules.postRefusal(state, STRANGER, false));
    }

    @Test
    public void testRemoteReactions()
    {
        ChatSettings local = new ChatSettings("Local", null, SpacePosting.MEMBERS, SpaceJoin.OPEN, true, true, 0, true, true, false);
        ChatState lounge = created(CHAT, local);
        ChatRules.Target target = new ChatRules.Target(OWNER, ChatMessageType.MESSAGE, false);
        ChatMessage remote = ChatMessage.create(CHAT.toString(), MEMBER, ChatMessageType.REACTION, UUID.randomUUID(), null, ChatContent.reaction("+1"), KEY);
        assertNotNull(ChatRules.checkMessage(lounge, remote, ChatContent.reaction("+1"), target, true));
        ChatMessage near = ChatMessage.create(CHAT.toString(), STRANGER, ChatMessageType.REACTION, UUID.randomUUID(), null, ChatContent.reaction("+1"), KEY);
        assertNull(ChatRules.checkMessage(lounge, near, ChatContent.reaction("+1"), target, true));
    }

    @Test
    public void testKickEndsInvitation()
    {
        SpaceMembership membership = SpaceMembership.owned(OWNER).apply("INVITE", OWNER, MEMBER, SpaceRole.MEMBER, null, 1, 0, true);
        assertTrue(membership.invited().containsKey(MEMBER));
        assertFalse(membership.apply("ROLE", OWNER, MEMBER, SpaceRole.VISITOR, null, 2, 0, true).invited().containsKey(MEMBER));
    }

    @Test
    public void testDirect()
    {
        ChatMessage stranger = ChatMessage.create("direct:00", STRANGER, ChatMessageType.MESSAGE, null, null, ChatContent.text("Hi"), KEY);
        assertNotNull(ChatRules.checkDirect(Set.of(OWNER, MEMBER), stranger, ChatContent.text("Hi"), null));
        ChatMessage hello = ChatMessage.create("direct:00", MEMBER, ChatMessageType.MESSAGE, null, null, ChatContent.text("Hi"), KEY);
        assertNull(ChatRules.checkDirect(Set.of(OWNER, MEMBER), hello, ChatContent.text("Hi"), null));
    }

    @Test
    public void testRemovedMessagesTakeNoReactions()
    {
        ChatState state = created(CHAT, ChatSettings.group("Lounge", null));
        UUID target = Uuids.generate();
        ChatRules.Target answered = new ChatRules.Target(MEMBER, ChatMessageType.MESSAGE, false);
        ChatMessage reaction = ChatMessage.create(CHAT.toString(), MEMBER, ChatMessageType.REACTION, target, null, ChatContent.reaction("+1"), KEY);
        assertNull(ChatRules.checkMessage(state, reaction, ChatContent.reaction("+1"), answered, true));
        state = state.apply(ChatEntry.create(CHAT, state, ChatEntryType.REMOVE_MESSAGE, OWNER, MEMBER, null, null, null, target, KEY));
        assertNotNull(ChatRules.checkMessage(state, reaction, ChatContent.reaction("+1"), answered, true));
    }

    @Test
    public void testOnlyMessagesAreEditedAndReactedTo()
    {
        Set<PeerAddress> both = Set.of(OWNER, MEMBER);
        ChatState state = created(CHAT, ChatSettings.group("Lounge", null));
        ChatContent text = ChatContent.text("Hi");
        ChatContent mixed = new ChatContent("Hi", null, null, null, "+1", null, 0, null);
        ChatContent sealed = new ChatContent("Hi", null, null, null, null, List.of(seal(OWNER, new byte[32])), 0, null);
        ChatRules.Target message = new ChatRules.Target(MEMBER, ChatMessageType.MESSAGE, false);
        ChatMessage edit = ChatMessage.create("direct:00", MEMBER, ChatMessageType.EDIT, Uuids.generate(), null, text, KEY);
        ChatMessage reaction = ChatMessage.create("direct:00", OWNER, ChatMessageType.REACTION, Uuids.generate(), null, ChatContent.reaction("+1"), KEY);
        assertNull(ChatRules.checkDirect(both, edit, text, message));
        assertNull(ChatRules.checkDirect(both, reaction, ChatContent.reaction("+1"), message));
        for(ChatRules.Target other : List.of(new ChatRules.Target(MEMBER, ChatMessageType.CALL, false), new ChatRules.Target(MEMBER, ChatMessageType.MESSAGE, true)))
        {
            assertNotNull(ChatRules.checkDirect(both, edit, text, other));
            assertNotNull(ChatRules.checkDirect(both, reaction, ChatContent.reaction("+1"), other));
        }

        for(ChatContent bad : List.of(mixed, sealed))
        {
            assertNotNull(ChatRules.checkDirect(both, edit, bad, message));
            assertNotNull(ChatRules.checkMessage(state, edit, bad, message, true));
            assertNotNull(ChatRules.checkDirect(both, ChatMessage.create("direct:00", MEMBER, ChatMessageType.MESSAGE, null, null, bad, KEY), bad, null));
        }
    }

    @Test
    public void testDirectFilesAreTheAuthorsOwn()
    {
        ChatContent own = new ChatContent("Look", null, List.of(Shareable.file(file(MEMBER.toString()))), null, null, null, 0, null);
        ChatContent elsewhere = new ChatContent("Look", null, List.of(Shareable.file(file("tracker@evil.example"))), null, null, null, 0, null);
        assertNull(ChatRules.checkDirect(Set.of(OWNER, MEMBER), ChatMessage.create("direct:00", MEMBER, ChatMessageType.MESSAGE, null, null, own, KEY),
                own, null));
        assertNotNull(ChatRules.checkDirect(Set.of(OWNER, MEMBER), ChatMessage.create("direct:00", MEMBER, ChatMessageType.MESSAGE, null, null,
                elsewhere, KEY), elsewhere, null));
    }

    private static FileReference file(String location)
    {
        return new FileReference(location, UUID.randomUUID(), new byte[32], "a.txt", "text/plain", 10, 262144, new byte[32]);
    }

    @Test
    public void testPrivateLogCommitsToOneSetOfKeysPerEpoch()
    {
        ChatSettings settings = ChatSettings.privateGroup("Secret", null);
        byte[] first = SpaceCryptography.epochKeys(1, KEY.publicKey(), KEY.publicKey());
        assertThrows(VerificationException.class, () -> ChatState.empty(PRIVATE).apply(ChatEntry.create(PRIVATE, null, ChatEntryType.CREATE, OWNER,
                null, null, null, settings, null, KEY)));
        assertThrows(VerificationException.class, () -> ChatState.empty(CHAT).apply(ChatEntry.create(CHAT, null, ChatEntryType.CREATE, OWNER,
                null, null, null, ChatSettings.group("Lounge", null), null, 0, first, KEY)));

        ChatState state = created(PRIVATE, settings);
        assertArrayEquals(first, state.getEpochKeys(1));
        ChatState rekeyed = state.apply(ChatEntry.create(PRIVATE, state, ChatEntryType.REKEY, OWNER, null, null, null, null, null, 0,
                SpaceCryptography.epochKeys(2, KEY.publicKey(), KEY.publicKey()), KEY));
        assertEquals(2, SpaceCryptography.epochOf(rekeyed.getEpochKeys(2)));

        assertThrows(VerificationException.class, () -> rekeyed.apply(ChatEntry.create(PRIVATE, rekeyed, ChatEntryType.REKEY, OWNER, null, null, null,
                null, null, 0, SpaceCryptography.epochKeys(2, KEY.publicKey(), KEY.publicKey()), KEY)));
        assertThrows(VerificationException.class, () -> rekeyed.apply(ChatEntry.create(PRIVATE, rekeyed, ChatEntryType.REKEY, OWNER, null, null, null,
                null, null, KEY)));
        assertThrows(VerificationException.class, () -> rekeyed.apply(ChatEntry.create(PRIVATE, rekeyed, ChatEntryType.SETTINGS, OWNER, null, null,
                null, settings, null, 0, SpaceCryptography.epochKeys(3, KEY.publicKey(), KEY.publicKey()), KEY)));
    }

    @Test
    public void testDirectRekeySealsOneSecretToBothAccounts()
    {
        ChatContent good = rekey(2, seal(OWNER, new byte[32]), seal(MEMBER, new byte[32]));
        ChatContent oneSeal = rekey(2, seal(OWNER, new byte[32]));
        ChatContent sameAccount = rekey(2, seal(OWNER, new byte[32]), seal(OWNER, new byte[32]));
        ChatContent stranger = rekey(2, seal(OWNER, new byte[32]), seal(PeerAddress.parse("mallory@evil.com"), new byte[32]));
        ChatContent twoSecrets = rekey(2, seal(OWNER, new byte[32]), seal(MEMBER, Cryptography.randomBytes(32)));
        ChatContent firstEpoch = rekey(1, seal(OWNER, new byte[32]), seal(MEMBER, new byte[32]));
        ChatMessage rekey = ChatMessage.create("direct:00", MEMBER, ChatMessageType.REKEY, null, null, good, KEY);
        assertNull(ChatRules.checkDirect(Set.of(OWNER, MEMBER), rekey, good, null));
        for(ChatContent bad : List.of(oneSeal, sameAccount, stranger, twoSecrets, firstEpoch))
        {
            assertNotNull(ChatRules.checkDirect(Set.of(OWNER, MEMBER), rekey, bad, null));
        }
    }

    private static ChatContent rekey(long epoch, ChatRekeySeal... seals)
    {
        return new ChatContent(null, null, null, null, null, List.of(seals), epoch, null);
    }

    private static ChatRekeySeal seal(PeerAddress account, byte[] check)
    {
        return new ChatRekeySeal(1, new SealedKey(account, new byte[1], new byte[1]), check);
    }

    @Test
    public void testNewcomerWait()
    {
        ChatState state = created(CHAT, new ChatSettings("Lounge", null, SpacePosting.MEMBERS, SpaceJoin.OPEN, true, true, 0, true, true, true,
                ChatSettings.DEFAULT_CLEANUP, null, 60));
        ChatContent link = ChatContent.text("look at https://example.com");
        long now = 1_000_000;

        assertEquals(0, ChatRules.newcomerWait(state, MEMBER, ChatContent.text("hello"), now, now));
        assertEquals(60_000, ChatRules.newcomerWait(state, MEMBER, link, now, now));
        assertEquals(60_000, ChatRules.newcomerWait(state, MEMBER, link, null, now));
        assertEquals(10_000, ChatRules.newcomerWait(state, MEMBER, link, now - 50_000, now));
        assertEquals(0, ChatRules.newcomerWait(state, MEMBER, link, now - 60_000, now));
        assertEquals(0, ChatRules.newcomerWait(state, OWNER, link, now, now));
        assertEquals(0, ChatRules.newcomerWait(created(CHAT, ChatSettings.group("Lounge", null)), MEMBER, link, now, now));
        assertFalse(new ChatSettings("Lounge", null, SpacePosting.MEMBERS, SpaceJoin.OPEN, true, true, 0, true, true, true,
                ChatSettings.DEFAULT_CLEANUP, null, ChatSettings.MAX_NEWCOMER_WAIT + 1).isValid());
    }

    private static ChatState created(ChatAddress chat, ChatSettings settings)
    {
        return ChatState.empty(chat).apply(ChatEntry.create(chat, null, ChatEntryType.CREATE, OWNER, null, null, null, settings, null, 0,
                chat.isPrivate() ? SpaceCryptography.epochKeys(1, KEY.publicKey(), KEY.publicKey()) : null, KEY));
    }

    private static ChatState append(ChatState state, PeerAddress actor, ChatEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions)
    {
        return state.apply(ChatEntry.create(state.getChat(), state, type, actor, target, role, permissions, null, null, KEY));
    }
}
