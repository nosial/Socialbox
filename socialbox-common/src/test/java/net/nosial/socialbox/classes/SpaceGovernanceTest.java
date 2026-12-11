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
import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.objects.boards.BoardContent;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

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
    public void testPromoteStaysBelowItself()
    {
        BoardState state = governedBoard();
        // PROMOTER has {PROMOTE, MEMBERS, BAN}; ADMIN has {BAN}; STRONG has {SETTINGS, BAN}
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
        // After its end, the replay decides the next entry at its own time, so the account may be invited again
        ChatState invited = banned.apply(chat(banned, PROMOTER, ChatEntryType.INVITE, USER, null, null, 0));
        assertTrue(invited.getInvited().contains(USER));
        assertTrue(invited.getBans().isEmpty());

        // An entry carrying an end that is not a ban or mute is malformed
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

        // The inviter loses PROMOTE before the invitee accepts, so the invitation no longer makes an administrator
        BoardState demoted = invited.apply(board(invited, OWNER, BoardEntryType.ROLE, PROMOTER, SpaceRole.ADMIN, List.of(SpacePermission.MEMBERS)));
        assertNotNull(BoardRules.checkEntry(demoted, board(demoted, OTHER, BoardEntryType.JOIN, null, null, null)));

        // In public chats an administrator invitation is accepted with a join entry; plain members use the roster
        ChatState chat = governedChat(CHAT);
        ChatState chatInvited = chat.apply(chat(chat, OWNER, ChatEntryType.INVITE, OTHER, SpaceRole.ADMIN, List.of(SpacePermission.PIN), 0));
        ChatState chatJoined = chatInvited.apply(chat(chatInvited, OTHER, ChatEntryType.JOIN, null, null, null, 0));
        assertEquals(SpaceRole.ADMIN, chatJoined.roleOf(OTHER));
        ChatState plain = chat.apply(chat(chat, OWNER, ChatEntryType.INVITE, OTHER, null, null, 0));
        assertNotNull(ChatRules.checkEntry(plain, chat(plain, OTHER, ChatEntryType.JOIN, null, null, null, 0)));

        // An invitation as administrator is withdrawn by its inviter, the owner, or whoever could give the same
        // permissions; managing members alone is not enough
        BoardState strong = state.apply(board(state, OWNER, BoardEntryType.INVITE, OTHER, SpaceRole.ADMIN, List.of(SpacePermission.SETTINGS)));
        assertNotNull(BoardRules.checkEntry(strong, board(strong, PROMOTER, BoardEntryType.WITHDRAW, OTHER, null, null)));
        assertNull(BoardRules.checkEntry(strong, board(strong, OWNER, BoardEntryType.WITHDRAW, OTHER, null, null)));
        assertNull(BoardRules.checkEntry(invited, board(invited, PROMOTER, BoardEntryType.WITHDRAW, OTHER, null, null)));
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
        BoardItem post = BoardItem.create(BOARD, BoardItemType.POST, null, null, OWNER, BoardContent.of("x", null, null, null), KEY);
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
        assertNull(ChatRules.checkEntry(chat, chat(chat, OWNER, ChatEntryType.INVITE, bot, null, null, 0)));
        assertNull(ChatRules.checkEntry(chat, chat(chat, PROMOTER, ChatEntryType.INVITE, bot, null, null, 0)));
        assertNotNull(ChatRules.checkEntry(chat, chat(chat, ADMIN, ChatEntryType.INVITE, bot, null, null, 0)), "Without MEMBERS");

        ChatState privateChat = governedChat(PRIVATE_CHAT);
        assertNotNull(ChatRules.checkEntry(privateChat, chat(privateChat, OWNER, ChatEntryType.INVITE, bot, null, null, 0)), "Bots never join private spaces");
        assertNotNull(ChatRules.checkEntry(privateChat, chat(privateChat, PROMOTER, ChatEntryType.INVITE, bot, null, null, 0)));

        // A bot creates nothing, public or private
        assertNotNull(BoardRules.checkEntry(BoardState.empty(BOARD, BoardType.COMMUNITY), BoardEntry.create(BOARD, null, BoardEntryType.CREATE, bot,
                null, null, null, BoardSettings.community("Bots", null), null, KEY)));
        for(ChatAddress address : List.of(CHAT, PRIVATE_CHAT))
        {
            assertNotNull(ChatRules.checkEntry(ChatState.empty(address), ChatEntry.create(address, null, ChatEntryType.CREATE, bot, null, null, null,
                    ChatSettings.group("Bots", null), null, KEY)));
        }
    }

    /**
     * A board where PROMOTER holds {PROMOTE, MEMBERS, BAN}, ADMIN {BAN} and STRONG {SETTINGS, BAN}, each invited as an
     * administrator; USER is anyone (nobody joins a public board).
     */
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

    /**
     * Creates a governed chat state for the specified address, with the owner creating the chat and the test peers added according to the chat visibility.
     * For private chats, invited peers join first and are then assigned administrative roles where applicable.
     * For non-private chats, administrative peers are invited with their roles and permissions and then join.
     * The resulting state assigns PROMOTER the PROMOTE, MEMBERS, and BAN permissions, ADMIN the BAN permission, and STRONG the SETTINGS and BAN permissions.
     *
     * @param address The chat address to create the governed state for.
     * @return The initialized governed chat state.
     */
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

    /**
     * Creates a signed board log entry for the test board using the supplied state, actor, entry type, target, role, and permissions.
     *
     * @param state The current board state used as the log head.
     * @param actor The account creating the entry.
     * @param type The board entry type to create.
     * @param target The account acted on, may be null.
     * @param role The role assigned or offered, may be null.
     * @param permissions The permissions assigned or offered, may be null.
     * @return The created signed board entry.
     */
    private static BoardEntry board(BoardState state, PeerAddress actor, BoardEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions)
    {
        return BoardEntry.create(BOARD, state, type, actor, target, role, permissions, null, null, KEY);
    }

    /**
     * Creates a signed chat log entry for the test chat using the supplied state, actor, entry type, target, role,
     * permissions, and optional end time.
     *
     * @param state The current chat state used as the log head.
     * @param actor The account creating the entry.
     * @param type The chat entry type to create.
     * @param target The account acted on, may be null.
     * @param role The role assigned or offered, may be null.
     * @param permissions The permissions assigned or offered, may be null.
     * @param until When a ban or mute ends in milliseconds, 0 for never and for entry types without an end time.
     * @return The created signed chat entry.
     */
    private static ChatEntry chat(ChatState state, PeerAddress actor, ChatEntryType type, PeerAddress target, SpaceRole role, List<SpacePermission> permissions, long until)
    {
        return ChatEntry.create(state.getChat(), state, type, actor, target, role, permissions, null, null, until, KEY);
    }
}
