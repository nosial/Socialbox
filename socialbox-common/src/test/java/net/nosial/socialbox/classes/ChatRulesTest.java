package net.nosial.socialbox.classes;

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
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.spaces.SpaceMembership;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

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

    /**
     * Creates an initialized chat state by applying a create entry with the specified settings to an empty chat state.
     *
     * @param chat The chat address for the state to create.
     * @param settings The settings to apply when creating the chat.
     * @return The chat state after the create entry has been applied.
     */
    private static ChatState created(ChatAddress chat, ChatSettings settings)
    {
        return ChatState.empty(chat).apply(ChatEntry.create(chat, null, ChatEntryType.CREATE, OWNER, null, null, null, settings, null, KEY));
    }

    /**
     * Creates a chat entry with the specified actor, type, target, role, and permissions, then applies it to the given
     * chat state.
     *
     * @param state The current chat state.
     * @param actor The peer performing the action.
     * @param type The type of chat entry to append.
     * @param target The peer targeted by the entry, if any.
     * @param role The role associated with the entry, if any.
     * @param permissions The permissions associated with the entry, if any.
     * @return The updated chat state after applying the created entry.
     */
    private static ChatState append(ChatState state, PeerAddress actor, ChatEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions)
    {
        return state.apply(ChatEntry.create(state.getChat(), state, type, actor, target, role, permissions, null, null, KEY));
    }
}
