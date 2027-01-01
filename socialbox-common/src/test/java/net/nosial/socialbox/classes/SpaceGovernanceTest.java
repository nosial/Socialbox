package net.nosial.socialbox.classes;

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.boards.BoardState;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.spaces.SpaceMembership;
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.objects.boards.BoardContent;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SpaceGovernanceTest
{
    private static final ChatAddress CHAT = ChatAddress.parse("#governed@coffee.com");
    private static final ChatAddress PRIVATE_CHAT = ChatAddress.parse("#" + "ab".repeat(32) + "@coffee.com");
    private static final BoardAddress BOARD = BoardAddress.parse("!governed@coffee.com");
    private static final PeerAddress OWNER = PeerAddress.parse("alice@coffee.com");
    private static final PeerAddress PROMOTER = PeerAddress.parse("bob@coffee.com");
    private static final PeerAddress ADMIN = PeerAddress.parse("carol@coffee.com");
    private static final PeerAddress STRONG = PeerAddress.parse("dave@coffee.com");
    private static final PeerAddress USER = PeerAddress.parse("erin@coffee.com");
    private static final PeerAddress OTHER = PeerAddress.parse("frank@coffee.com");
    private static final SigningKeyPair KEY = SigningKeyPair.generate();

    @Test
    public void testStandingRemembersWhenItWasGiven()
    {
        SpaceMembership membership = SpaceMembership.owned(null).apply("CREATE", OWNER, null, null, null, 10, 0, true)
                .apply("INVITE", OWNER, ADMIN, SpaceRole.ADMIN, List.of(SpacePermission.BAN), 20, 0, true)
                .apply("INVITE", OWNER, USER, SpaceRole.MEMBER, null, 30, 0, true)
                .apply("INVITE", OWNER, OTHER, SpaceRole.MEMBER, null, 35, 0, true);
        assertEquals(10L, membership.since().get(OWNER));
        assertEquals(20L, membership.since().get(ADMIN));
        assertEquals(30L, membership.since().get(USER));

        // Accepting counts from the acceptance, and every way a standing ends forgets it
        membership = membership.apply("JOIN", ADMIN, null, null, null, 40, 0, true).apply("JOIN", USER, null, null, null, 50, 0, true);
        assertEquals(40L, membership.since().get(ADMIN));
        assertEquals(50L, membership.since().get(USER));
        assertNull(membership.apply("LEAVE", USER, null, null, null, 60, 0, true).since().get(USER));
        assertNull(membership.apply("BAN", OWNER, USER, null, null, 60, 0, true).since().get(USER));
        assertNull(membership.apply("ROLE", OWNER, ADMIN, SpaceRole.VISITOR, null, 60, 0, true).since().get(ADMIN));
        assertNull(membership.apply("WITHDRAW", OWNER, OTHER, null, null, 60, 0, true).since().get(OTHER));
        assertNull(membership.apply("DECLINE", OTHER, null, null, null, 60, 0, true).since().get(OTHER));

        SpaceMembership handed = membership.apply("TRANSFER", OWNER, ADMIN, null, null, 70, 0, true);
        assertEquals(70L, handed.since().get(ADMIN));
        assertEquals(10L, handed.since().get(OWNER));

        assertNull(SpaceMembership.owned(OWNER).apply("JOIN", USER, null, null, null, 5, 0, false).since().get(USER));
        assertNull(BoardState.personal(BoardAddress.parse("!alice@coffee.com")).getSince(OWNER), "A personal board's owner is its account");
    }

    @Test
    public void testPromoteStaysBelowItself()
    {
        BoardState state = governedBoard();
        assertNull(BoardRules.checkEntry(state, board(state, PROMOTER, BoardEntryType.ROLE, ADMIN, SpaceRole.VISITOR, null)));
        assertNotNull(BoardRules.checkEntry(state, board(state, PROMOTER, BoardEntryType.ROLE, STRONG, SpaceRole.VISITOR, null)),
                "STRONG holds SETTINGS, which PROMOTER lacks");
        assertNotNull(BoardRules.checkEntry(state, board(state, PROMOTER, BoardEntryType.ROLE, STRONG, SpaceRole.ADMIN, List.of(SpacePermission.BAN))));
        assertNotNull(BoardRules.checkEntry(state, board(state, PROMOTER, BoardEntryType.ROLE, ADMIN, SpaceRole.ADMIN, List.of(SpacePermission.PROMOTE))));
        assertNotNull(BoardRules.checkEntry(state, board(state, PROMOTER, BoardEntryType.ROLE, USER, SpaceRole.ADMIN,
                List.of(SpacePermission.SETTINGS))), "Granting what the promoter lacks");
        assertNull(BoardRules.checkEntry(state, board(state, PROMOTER, BoardEntryType.INVITE, USER, SpaceRole.ADMIN, List.of(SpacePermission.BAN))));
        assertNotNull(BoardRules.checkEntry(state, board(state, PROMOTER, BoardEntryType.BAN, ADMIN, null, null)), "Admins never ban admins");
        assertNotNull(BoardRules.checkEntry(state, board(state, PROMOTER, BoardEntryType.DELETE, null, null, null)));
        assertNotNull(BoardRules.checkEntry(state, board(state, ADMIN, BoardEntryType.ROLE, USER, SpaceRole.ADMIN, List.of(SpacePermission.BAN))), "Without PROMOTE");
        assertNotNull(BoardRules.checkEntry(state, board(state, ADMIN, BoardEntryType.DELETE, null, null, null)));
        assertNotNull(BoardRules.checkEntry(state, board(state, USER, BoardEntryType.DELETE, null, null, null)));
        assertNull(BoardRules.checkEntry(state, board(state, OWNER, BoardEntryType.ROLE, PROMOTER, SpaceRole.VISITOR, null)));
        assertNull(BoardRules.checkEntry(state, board(state, OWNER, BoardEntryType.DELETE, null, null, null)));

        // The same rules on a private chat
        ChatState chat = governedChat(PRIVATE_CHAT);
        assertNull(ChatRules.checkEntry(chat, chat(chat, PROMOTER, ChatEntryType.ROLE, ADMIN, SpaceRole.MEMBER, null, 0)));
        assertNotNull(ChatRules.checkEntry(chat, chat(chat, PROMOTER, ChatEntryType.ROLE, STRONG, SpaceRole.VISITOR, null, 0)));
        assertNotNull(ChatRules.checkEntry(chat, chat(chat, PROMOTER, ChatEntryType.DELETE, null, null, null, 0)));
        assertNull(ChatRules.checkEntry(chat, chat(chat, OWNER, ChatEntryType.DELETE, null, null, null, 0)));
    }

    @Test
    public void testTemporaryRestrictions() throws InterruptedException
    {
        ChatState state = governedChat(PRIVATE_CHAT);
        long until = System.currentTimeMillis() + 300;
        ChatState muted = state.apply(chat(state, ADMIN, ChatEntryType.MUTE, USER, null, null, until));
        assertEquals(SpaceRole.MEMBER, muted.roleOf(USER));
        assertNotNull(ChatRules.postRefusal(muted, USER, true));
        assertNull(ChatRules.postRefusal(muted.at(until + 1), USER, true), "The mute ended");
        ChatMessage message = ChatMessage.create(PRIVATE_CHAT.toString(), USER, ChatMessageType.MESSAGE, null, null, ChatContent.text("Hi"), KEY);
        assertNotNull(ChatRules.checkMessage(muted.at(message.time()), message, ChatContent.text("Hi"), null, true));
        assertNotNull(ChatRules.checkEntry(muted, chat(muted, PROMOTER, ChatEntryType.UNMUTE, USER, null, null, 0)), "Administrators lift only the mutes they placed");
        assertNull(ChatRules.checkEntry(muted, chat(muted, OWNER, ChatEntryType.UNMUTE, USER, null, null, 0)));
        assertNotNull(ChatRules.checkEntry(muted, chat(muted, OWNER, ChatEntryType.ROLE, USER, SpaceRole.ADMIN, List.of(), 0)), "Unmute before promoting");
        assertNotNull(ChatRules.checkEntry(state, chat(state, OWNER, ChatEntryType.MUTE, ADMIN, null, null, 0)), "Administrators are demoted before they are muted");
        assertNotNull(ChatRules.checkEntry(state, chat(state, ADMIN, ChatEntryType.BAN, USER, null, null, System.currentTimeMillis() - 1)), "A ban ends after it is placed");

        long banUntil = System.currentTimeMillis() + 300;
        ChatState banned = state.apply(chat(state, ADMIN, ChatEntryType.BAN, USER, null, null, banUntil));
        assertEquals(SpaceRole.BANNED, banned.roleOf(USER));
        assertEquals(SpaceRole.VISITOR, banned.at(banUntil).roleOf(USER));
        assertNotNull(ChatRules.checkEntry(banned, chat(banned, ADMIN, ChatEntryType.INVITE, USER, null, null, 0)));
        Thread.sleep(Math.max(0, banUntil - System.currentTimeMillis() + 20));
        ChatState invited = banned.apply(chat(banned, PROMOTER, ChatEntryType.INVITE, USER, null, null, 0));
        assertTrue(invited.getInvited().contains(USER));
        assertTrue(invited.getBans().isEmpty());

        assertThrows(VerificationException.class, () -> state.apply(chat(state, OWNER, ChatEntryType.UNBAN, USER, null, null, System.currentTimeMillis() + 1000)));
    }

    @Test
    public void testAdminInvitations()
    {
        BoardState state = governedBoard();
        assertNotNull(BoardRules.checkEntry(state, board(state, PROMOTER, BoardEntryType.INVITE, OTHER, SpaceRole.ADMIN, List.of(SpacePermission.PROMOTE))));
        assertNotNull(BoardRules.checkEntry(state, board(state, PROMOTER, BoardEntryType.INVITE, OTHER, SpaceRole.ADMIN, List.of(SpacePermission.SETTINGS))));
        assertNotNull(BoardRules.checkEntry(state, board(state, ADMIN, BoardEntryType.INVITE, OTHER, SpaceRole.ADMIN, List.of())), "Without MEMBERS");
        assertNotNull(BoardRules.checkEntry(state, board(state, PROMOTER, BoardEntryType.INVITE, OTHER, SpaceRole.MEMBER, List.of(SpacePermission.BAN))), "Permissions only with the administrator role");

        BoardState invited = state.apply(board(state, PROMOTER, BoardEntryType.INVITE, OTHER, SpaceRole.ADMIN, List.of(SpacePermission.BAN)));
        assertTrue(invited.getInvitation(OTHER).isAdmin());
        BoardState joined = invited.apply(board(invited, OTHER, BoardEntryType.JOIN, null, null, null));
        assertEquals(SpaceRole.ADMIN, joined.roleOf(OTHER));
        assertEquals(EnumSet.of(SpacePermission.BAN), joined.getAdmins().get(OTHER));

        BoardState demoted = invited.apply(board(invited, OWNER, BoardEntryType.ROLE, PROMOTER, SpaceRole.ADMIN, List.of(SpacePermission.MEMBERS)));
        assertNotNull(BoardRules.checkEntry(demoted, board(demoted, OTHER, BoardEntryType.JOIN, null, null, null)));

        ChatState chat = governedChat(CHAT);
        ChatState chatInvited = chat.apply(chat(chat, OWNER, ChatEntryType.INVITE, OTHER, SpaceRole.ADMIN, List.of(SpacePermission.PIN), 0));
        ChatState chatJoined = chatInvited.apply(chat(chatInvited, OTHER, ChatEntryType.JOIN, null, null, null, 0));
        assertEquals(SpaceRole.ADMIN, chatJoined.roleOf(OTHER));
        ChatState plain = chat.apply(chat(chat, OWNER, ChatEntryType.INVITE, OTHER, null, null, 0));
        assertNotNull(ChatRules.checkEntry(plain, chat(plain, OTHER, ChatEntryType.JOIN, null, null, null, 0)));

        BoardState strong = state.apply(board(state, OWNER, BoardEntryType.INVITE, OTHER, SpaceRole.ADMIN, List.of(SpacePermission.SETTINGS)));
        assertNotNull(BoardRules.checkEntry(strong, board(strong, PROMOTER, BoardEntryType.WITHDRAW, OTHER, null, null)));
        assertNull(BoardRules.checkEntry(strong, board(strong, OWNER, BoardEntryType.WITHDRAW, OTHER, null, null)));
        assertNull(BoardRules.checkEntry(invited, board(invited, PROMOTER, BoardEntryType.WITHDRAW, OTHER, null, null)));

        BoardState weaker = strong.apply(board(strong, OWNER, BoardEntryType.ROLE, ADMIN, SpaceRole.ADMIN, List.of(SpacePermission.MEMBERS, SpacePermission.PROMOTE)));
        assertNotNull(BoardRules.checkEntry(weaker, board(weaker, ADMIN, BoardEntryType.INVITE, OTHER, SpaceRole.ADMIN, List.of())), "It would replace the stronger one");
        assertNull(BoardRules.checkEntry(weaker, board(weaker, OWNER, BoardEntryType.INVITE, OTHER, SpaceRole.ADMIN, List.of())));
        ChatState members = chatInvited.apply(chat(chatInvited, OWNER, ChatEntryType.ROLE, ADMIN, SpaceRole.ADMIN, List.of(SpacePermission.MEMBERS), 0));
        assertNotNull(ChatRules.checkEntry(members, chat(members, ADMIN, ChatEntryType.INVITE, OTHER, SpaceRole.MEMBER, null, 0)));
    }

    @Test
    public void testLeavingMakesARekeyDue()
    {
        ChatState chat = governedChat(PRIVATE_CHAT);
        assertTrue(chat.getRekeyed() > 0);
        assertEquals(0, chat.apply(chat(chat, USER, ChatEntryType.LEAVE, null, null, null, 0)).getRekeyed());

        ChatState invited = chat.apply(chat(chat, OWNER, ChatEntryType.INVITE, OTHER, null, null, 0));
        assertEquals(chat.getRekeyed(), invited.getRekeyed());
        assertEquals(0, invited.apply(chat(invited, OTHER, ChatEntryType.DECLINE, null, null, null, 0)).getRekeyed());
    }

    @Test
    public void testTransferAndVisitorRoles()
    {
        ChatState state = governedChat(PRIVATE_CHAT);
        ChatState muted = state.apply(chat(state, ADMIN, ChatEntryType.MUTE, USER, null, null, 0));
        assertNotNull(ChatRules.checkEntry(muted, chat(muted, OWNER, ChatEntryType.TRANSFER, USER, null, null, 0)), "Unmute first");
        assertNull(ChatRules.checkEntry(state, chat(state, OWNER, ChatEntryType.TRANSFER, USER, null, null, 0)));
        assertNotNull(ChatRules.checkEntry(state, chat(state, OWNER, ChatEntryType.ROLE, OTHER, SpaceRole.VISITOR, null, 0)));
    }

    @Test
    public void testDeletion()
    {
        BoardState state = governedBoard();
        BoardState deleted = state.apply(board(state, OWNER, BoardEntryType.DELETE, null, null, null));
        assertTrue(deleted.isDeleted());
        assertNotNull(BoardRules.checkEntry(deleted, board(deleted, OWNER, BoardEntryType.SETTINGS, null, null, null)));
        BoardItem post = BoardItem.create(BOARD, BoardItemType.POST, null, null, OWNER, BoardContent.of("x", null, null), KEY);
        assertNotNull(BoardRules.checkItem(deleted, post, null, 0));
        BoardState personal = BoardState.personal(BoardAddress.parse("!alice@coffee.com"));
        assertNotNull(BoardRules.checkEntry(personal, BoardEntry.create(personal.getBoard(), personal, BoardEntryType.DELETE, OWNER, null, null, null,
                null, null, KEY)));

        ChatState chat = governedChat(CHAT);
        ChatState gone = chat.apply(chat(chat, OWNER, ChatEntryType.DELETE, null, null, null, 0));
        assertNotNull(ChatRules.checkJoinRoster(gone, OTHER));
        assertNotNull(ChatRules.postRefusal(gone, OWNER, true));
    }

    @Test
    public void testBotsAddedByWhoeverManagesMembers()
    {
        PeerAddress bot = PeerAddress.parse("helperbot@coffee.com");

        BoardState board = governedBoard();
        assertNull(BoardRules.checkEntry(board, board(board, OWNER, BoardEntryType.INVITE, bot, SpaceRole.ADMIN, List.of(SpacePermission.BAN))));
        assertNull(BoardRules.checkEntry(board, board(board, PROMOTER, BoardEntryType.INVITE, bot, SpaceRole.ADMIN, List.of(SpacePermission.BAN))));
        assertNotNull(BoardRules.checkEntry(board, board(board, PROMOTER, BoardEntryType.INVITE, bot, SpaceRole.ADMIN,
                List.of(SpacePermission.SETTINGS))), "Granting what the inviter lacks");
        assertNotNull(BoardRules.checkEntry(board, board(board, ADMIN, BoardEntryType.INVITE, bot, SpaceRole.ADMIN, List.of(SpacePermission.BAN))),
                "Without MEMBERS");
        assertNotNull(BoardRules.checkEntry(board, board(board, USER, BoardEntryType.INVITE, bot, SpaceRole.ADMIN, List.of(SpacePermission.BAN))));

        ChatState chat = governedChat(CHAT);
        List<SpacePermission> pin = List.of(SpacePermission.PIN);
        assertNull(ChatRules.checkEntry(chat, chat(chat, OWNER, ChatEntryType.INVITE, bot, SpaceRole.ADMIN, pin, 0)));
        assertNotNull(ChatRules.checkEntry(chat, chat(chat, OWNER, ChatEntryType.INVITE, bot, null, null, 0)), "Never as a member");
        assertNotNull(ChatRules.checkEntry(chat, chat(chat, ADMIN, ChatEntryType.INVITE, bot, SpaceRole.ADMIN, List.of(), 0)), "Without MEMBERS");
        assertNotNull(ChatRules.checkJoinRoster(chat, bot), "Bots are added by others");
        assertFalse(ChatRules.isMember(chat, bot, true));

        ChatState invited = chat.apply(chat(chat, OWNER, ChatEntryType.INVITE, bot, SpaceRole.ADMIN, pin, 0));
        assertTrue(SpaceRoles.mayBotRead(invited, bot));
        assertNotNull(ChatRules.checkJoinRoster(invited, bot), "Accepting is a signed entry");
        assertNull(ChatRules.checkEntry(invited, chat(invited, bot, ChatEntryType.JOIN, null, null, null, 0)));
        ChatState joined = invited.apply(chat(invited, bot, ChatEntryType.JOIN, null, null, null, 0));
        assertTrue(ChatRules.isMember(joined, bot, true));
        assertNull(ChatRules.checkJoinRoster(joined, bot), "An administrator that left comes back");
        assertNotNull(ChatRules.checkEntry(joined, chat(joined, OWNER, ChatEntryType.ROLE, bot, SpaceRole.MEMBER, null, 0)), "Never a plain member");
        assertNull(ChatRules.checkEntry(joined, chat(joined, OWNER, ChatEntryType.ROLE, bot, SpaceRole.ADMIN, List.of(), 0)));
        ChatState removed = joined.apply(chat(joined, OWNER, ChatEntryType.ROLE, bot, SpaceRole.VISITOR, null, 0));
        assertFalse(SpaceRoles.mayBotRead(removed, bot));
        assertNotNull(ChatRules.checkJoinRoster(removed, bot));

        ChatState privateChat = governedChat(PRIVATE_CHAT);
        assertNotNull(ChatRules.checkEntry(privateChat, chat(privateChat, OWNER, ChatEntryType.INVITE, bot, SpaceRole.ADMIN, pin, 0)), "Bots never join private spaces");
        assertNotNull(ChatRules.checkEntry(privateChat, chat(privateChat, PROMOTER, ChatEntryType.INVITE, bot, SpaceRole.ADMIN, pin, 0)));

        assertNotNull(BoardRules.checkEntry(BoardState.empty(BOARD, BoardType.COMMUNITY), BoardEntry.create(BOARD, null, BoardEntryType.CREATE, bot,
                null, null, null, BoardSettings.community("Bots", null), null, KEY)));
        for(ChatAddress address : List.of(CHAT, PRIVATE_CHAT))
        {
            assertNotNull(ChatRules.checkEntry(ChatState.empty(address), ChatEntry.create(address, null, ChatEntryType.CREATE, bot, null, null, null,
                    ChatSettings.group("Bots", null), null, KEY)));
        }
    }

    private static BoardState governedBoard()
    {
        BoardState state = BoardState.empty(BOARD, BoardType.COMMUNITY).apply(BoardEntry.create(BOARD, null, BoardEntryType.CREATE, OWNER, null, null,
                null, BoardSettings.community("Governed", null), null, KEY));
        for(Object[] admin : new Object[][]{{PROMOTER, List.of(SpacePermission.PROMOTE, SpacePermission.MEMBERS, SpacePermission.BAN)},
                {ADMIN, List.of(SpacePermission.BAN)}, {STRONG, List.of(SpacePermission.SETTINGS, SpacePermission.BAN)}})
        {
            @SuppressWarnings("unchecked")
            List<SpacePermission> permissions = (List<SpacePermission>) admin[1];
            state = state.apply(board(state, OWNER, BoardEntryType.INVITE, (PeerAddress) admin[0], SpaceRole.ADMIN, permissions));
            state = state.apply(board(state, (PeerAddress) admin[0], BoardEntryType.JOIN, null, null, null));
        }

        return state;
    }

    private static ChatState governedChat(ChatAddress address)
    {
        ChatSettings settings = ChatSettings.group("Governed", null);
        ChatState state = ChatState.empty(address).apply(ChatEntry.create(address, null, ChatEntryType.CREATE, OWNER, null, null, null, settings, null, 0,
                address.isPrivate() ? SpaceCryptography.epochKeys(1, KEY.publicKey(), KEY.publicKey()) : null, KEY));
        for(PeerAddress account : List.of(PROMOTER, ADMIN, STRONG, USER))
        {
            if(address.isPrivate())
            {
                state = state.apply(chat(state, OWNER, ChatEntryType.INVITE, account, null, null, 0));
                state = state.apply(chat(state, account, ChatEntryType.JOIN, null, null, null, 0));
            }
        }

        for(Object[] admin : new Object[][]{{PROMOTER, List.of(SpacePermission.PROMOTE, SpacePermission.MEMBERS, SpacePermission.BAN)},
                {ADMIN, List.of(SpacePermission.BAN)}, {STRONG, List.of(SpacePermission.SETTINGS, SpacePermission.BAN)}})
        {
            if(!address.isPrivate())
            {
                @SuppressWarnings("unchecked") List<SpacePermission> permissions = (List<SpacePermission>) admin[1];
                state = state.apply(chat(state, OWNER, ChatEntryType.INVITE, (PeerAddress) admin[0], SpaceRole.ADMIN, permissions, 0));
                state = state.apply(chat(state, (PeerAddress) admin[0], ChatEntryType.JOIN, null, null, null, 0));
                continue;
            }

            @SuppressWarnings("unchecked") List<SpacePermission> permissions = (List<SpacePermission>) admin[1];
            state = state.apply(chat(state, OWNER, ChatEntryType.ROLE, (PeerAddress) admin[0], SpaceRole.ADMIN, permissions, 0));
        }

        return state;
    }

    private static BoardEntry board(BoardState state, PeerAddress actor, BoardEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions)
    {
        return BoardEntry.create(BOARD, state, type, actor, target, role, permissions, null, null, KEY);
    }

    private static ChatEntry chat(ChatState state, PeerAddress actor, ChatEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long until)
    {
        return ChatEntry.create(state.getChat(), state, type, actor, target, role, permissions, null, null, until, KEY);
    }
}
