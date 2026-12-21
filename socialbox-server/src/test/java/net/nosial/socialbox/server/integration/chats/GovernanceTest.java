package net.nosial.socialbox.server.integration.chats;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.chats.ChatServiceType;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatEntry;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.ChatState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = {FunctionSet.BOARDS, FunctionSet.CHATS, FunctionSet.BOTS})
public class GovernanceTest extends ChatTestSupport
{
    private static final List<SpacePermission> PROMOTER = List.of(SpacePermission.PROMOTE, SpacePermission.MEMBERS, SpacePermission.BAN);
    private static final List<SpacePermission> BANNER = List.of(SpacePermission.BAN);
    private static final List<SpacePermission> STRONG = List.of(SpacePermission.SETTINGS, SpacePermission.BAN);

    @Test
    public void testPublicChatMatrix() throws InterruptedException
    {
        TestUser owner = this.register("owner", this.home);
        TestUser promoter = this.register("promoter", this.remote);
        TestUser banner = this.register("banner", this.home);
        TestUser strong = this.register("strong", this.home);
        TestUser user = this.register("user", this.remote);
        TestUser other = this.register("other", this.home);
        ChatAddress chat = owner.client().chats().create(uniqueName("gov"), ChatSettings.group("Governed", null)).chat();

        owner.client().chats().invite(chat, promoter.address(), SpaceRole.ADMIN, PROMOTER);
        owner.client().chats().invite(chat, banner.address(), SpaceRole.ADMIN, BANNER);
        owner.client().chats().invite(chat, strong.address(), SpaceRole.ADMIN, STRONG);
        for(TestUser admin : List.of(promoter, banner, strong))
        {
            admin.client().chats().join(chat);
        }

        user.client().chats().join(chat);
        other.client().chats().join(chat);
        ChatState state = owner.client().chats().getState(chat);
        assertEquals(EnumSet.copyOf(PROMOTER), state.getAdmins().get(promoter.address()));
        assertEquals(EnumSet.copyOf(STRONG), state.getAdmins().get(strong.address()));
        assertTrue(owner.client().chats().listMembers(chat, 1).items().containsAll(List.of(promoter.address(), banner.address(), strong.address())));

        assertRefused(() -> promoter.client().chats().invite(chat, this.register("x", this.home).address(), SpaceRole.ADMIN,
                List.of(SpacePermission.PROMOTE)));
        assertRefused(() -> banner.client().chats().invite(chat, other.address(), SpaceRole.ADMIN, BANNER));

        assertRefused(() -> promoter.client().chats().setRole(chat, strong.address(), SpaceRole.MEMBER, List.of()));
        assertRefused(() -> promoter.client().chats().setRole(chat, strong.address(), SpaceRole.ADMIN, BANNER));
        assertRefused(() -> promoter.client().chats().setRole(chat, user.address(), SpaceRole.ADMIN, List.of(SpacePermission.PROMOTE)));
        assertRefused(() -> promoter.client().chats().setRole(chat, user.address(), SpaceRole.ADMIN, List.of(SpacePermission.SETTINGS)));
        assertRefused(() -> banner.client().chats().ban(chat, promoter.address(), 0));
        assertRefused(() -> banner.client().chats().setRole(chat, user.address(), SpaceRole.ADMIN, BANNER));
        promoter.client().chats().setRole(chat, banner.address(), SpaceRole.MEMBER, List.of());
        owner.client().chats().setRole(chat, banner.address(), SpaceRole.ADMIN, BANNER);

        for(TestUser actor : List.of(promoter, banner, strong, user))
        {
            assertRefused(() -> actor.client().chats().deleteChat(chat));
        }

        assertRefused(() -> user.client().chats().mute(chat, other.address(), 0));
        assertRefused(() -> user.client().chats().removeMember(chat, other.address(), false));

        assertRefused(() -> banner.client().chats().removeMember(chat, other.address(), false));
        promoter.client().chats().removeMember(chat, other.address(), false);
        assertFalse(owner.client().chats().listMembers(chat, 1).items().contains(other.address()));
        assertError(StandardError.FORBIDDEN, () -> other.client().chats().send(chat, ChatContent.text("Still here?"), null));
        other.client().chats().join(chat);
        other.client().chats().send(chat, ChatContent.text("Back"), null);

        long muteEnds = System.currentTimeMillis() + 3000;
        banner.client().chats().mute(chat, user.address(), muteEnds);
        assertError(StandardError.FORBIDDEN, () -> user.client().chats().send(chat, ChatContent.text("Muted"), null));
        assertRefused(() -> promoter.client().chats().unmute(chat, user.address()));
        assertRefused(() -> owner.client().chats().setRole(chat, user.address(), SpaceRole.ADMIN, BANNER));
        waitUntil(muteEnds);
        user.client().chats().send(chat, ChatContent.text("Free again"), null);

        long banEnds = System.currentTimeMillis() + 3000;
        banner.client().chats().ban(chat, other.address(), banEnds);
        assertError(StandardError.FORBIDDEN, () -> other.client().chats().join(chat));
        assertRefused(() -> promoter.client().chats().unban(chat, other.address()));
        waitUntil(banEnds);
        other.client().chats().join(chat);
        other.client().chats().send(chat, ChatContent.text("Ban over"), null);

        BotCreated created = owner.client().bots().create(uniqueName("gov") + "bot", null);
        PeerAddress bot = created.bot().address();
        owner.client().bots().update(bot, List.of(BotFeature.GROUPS));
        assertRefused(() -> banner.client().chats().invite(chat, bot));
        assertRefused(() -> user.client().chats().invite(chat, bot));
        assertError(StandardError.FORBIDDEN, () -> owner.client().chats().invite(chat, bot, SpaceRole.ADMIN, List.of(SpacePermission.PIN)));
        owner.client().bots().update(bot, List.of(BotFeature.GROUPS, BotFeature.ADMIN));
        eventually(() -> succeeds(() -> owner.client().chats().invite(chat, bot, SpaceRole.ADMIN, List.of(SpacePermission.PIN))), done -> done);
        SocialboxClient botClient = this.track(SocialboxClient.builder().bot(created.key()).connect());
        botClient.chats().join(chat);
        assertEquals(SpaceRole.ADMIN, owner.client().chats().getState(chat).roleOf(bot));
        assertRefused(() -> botClient.chats().ban(chat, user.address(), 0));
        assertRefused(() -> botClient.chats().deleteChat(chat));

        owner.client().chats().deleteChat(chat);
        assertTrue(owner.client().chats().resolve(chat).deleted());
        assertTrue(user.client().chats().getState(chat).isDeleted());
        assertError(StandardError.FORBIDDEN, () -> user.client().chats().send(chat, ChatContent.text("Anyone?"), null));
        assertError(StandardError.FORBIDDEN, () -> this.register("late", this.remote).client().chats().join(chat));
        assertRefused(() -> owner.client().chats().setRole(chat, user.address(), SpaceRole.ADMIN, BANNER));
        List<ChatMessageView> left = eventually(() -> user.client().chats().listHistory(chat, null, 50), views -> views.size() == 1);
        assertEquals(ChatServiceType.DELETED, user.client().chats().readServiceMessages(chat, left).values().iterator().next().getFirst().type());
    }

    @Test
    public void testForgedPublicEntries()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser mallory = this.register("mallory", this.home);
        ChatAddress chat = owner.client().chats().create(uniqueName("forge"), ChatSettings.group("Forge", null)).chat();
        mallory.client().chats().join(chat);
        ChatState state = mallory.client().chats().getState(chat);

        for(ChatEntry forged : List.of(
                ChatEntry.create(chat, state, ChatEntryType.DELETE, mallory.address(), null, null, null, null, null, mallory.client().getIdentityKeyPair()),
                ChatEntry.create(chat, state, ChatEntryType.MUTE, mallory.address(), owner.address(), null, null, null, null,
                        System.currentTimeMillis() + 60_000, mallory.client().getIdentityKeyPair()),
                ChatEntry.create(chat, state, ChatEntryType.JOIN, mallory.address(), null, null, null, null, null, mallory.client().getIdentityKeyPair()),
                ChatEntry.create(chat, state, ChatEntryType.INVITE, mallory.address(), mallory.address(), SpaceRole.ADMIN,
                        List.of(SpacePermission.PROMOTE), null, null, mallory.client().getIdentityKeyPair())))
        {
            assertRefused(() -> mallory.client().call(StandardMethod.CHATS_APPEND, Map.of("chat", chat.toString(), "entries", List.of(forged)),
                    Object.class));
        }

        ChatEntry timed = ChatEntry.create(chat, state, ChatEntryType.UNBAN, owner.address(), mallory.address(), null, null, null, null,
                System.currentTimeMillis() + 60_000, owner.client().getIdentityKeyPair());
        assertRefused(() -> owner.client().call(StandardMethod.CHATS_APPEND, Map.of("chat", chat.toString(), "entries", List.of(timed)),
                Object.class));
        assertFalse(owner.client().chats().getState(chat).isDeleted());
    }

    @Test
    public void testBoardMatrix() throws InterruptedException
    {
        TestUser owner = this.register("owner", this.home);
        TestUser promoter = this.register("promoter", this.remote);
        TestUser strong = this.register("strong", this.home);
        TestUser user = this.register("user", this.remote);
        BoardAddress board = owner.client().boards().create(uniqueName("gov"), BoardSettings.community("Governed", null)).board();
        owner.client().boards().invite(board, promoter.address(), PROMOTER);
        owner.client().boards().invite(board, strong.address(), STRONG);
        promoter.client().boards().join(board);
        strong.client().boards().join(board);
        assertEquals(EnumSet.copyOf(PROMOTER), owner.client().boards().getState(board).getAdmins().get(promoter.address()));

        assertRefused(() -> promoter.client().boards().setRole(board, strong.address(), SpaceRole.MEMBER, List.of()));
        assertRefused(() -> promoter.client().boards().setRole(board, user.address(), SpaceRole.ADMIN, List.of(SpacePermission.PROMOTE)));
        assertRefused(() -> promoter.client().boards().deleteBoard(board));
        assertRefused(() -> strong.client().boards().ban(board, promoter.address(), 0));
        assertRefused(() -> user.client().boards().mute(board, strong.address(), 0));
        assertRefused(() -> owner.client().boards().setSettings(board, BoardSettings.community("", null)));

        long muteEnds = System.currentTimeMillis() + 3000;
        promoter.client().boards().mute(board, user.address(), muteEnds);
        assertError(StandardError.FORBIDDEN, () -> user.client().boards().post(board, "Muted", null, List.of()));
        waitUntil(muteEnds);
        user.client().boards().post(board, "Free again", null, List.of());

        long banEnds = System.currentTimeMillis() + 3000;
        promoter.client().boards().ban(board, user.address(), banEnds);
        assertError(StandardError.FORBIDDEN, () -> user.client().boards().resolve(board));
        assertError(StandardError.FORBIDDEN, () -> user.client().boards().getState(board));
        waitUntil(banEnds);
        assertFalse(user.client().boards().resolve(board).deleted());

        owner.client().boards().post(board, "Last post", null, List.of());
        owner.client().boards().deleteBoard(board);
        assertTrue(owner.client().boards().resolve(board).deleted());
        assertError(StandardError.FORBIDDEN, () -> owner.client().boards().post(board, "After", null, List.of()));
        eventually(() -> owner.client().boards().listPosts(board, null, 1).items(), List::isEmpty);

        BoardAddress personal = BoardAddress.parse("!" + owner.address().username() + "@" + owner.address().domain());
        assertRefused(() -> owner.client().boards().deleteBoard(personal));
    }

    private static boolean succeeds(Executable executable)
    {
        try
        {
            executable.execute();
            return true;
        }
        catch(Throwable e)
        {
            return false;
        }
    }

    private static void assertRefused(Executable executable)
    {
        try
        {
            executable.execute();
        }
        catch(SocialboxException e)
        {
            assertTrue(e.getError() == StandardError.FORBIDDEN || e.getError() == StandardError.SPACE_LOG_INVALID ||
                    e.getError() == StandardError.RPC_INVALID_ARGUMENTS || e.getError() == StandardError.INVALID_SIGNATURE,
                    e.getError() + ": " + e.getMessage());
            return;
        }
        catch(VerificationException e)
        {
            return;
        }
        catch(Throwable e)
        {
            throw new AssertionError("Unexpected failure", e);
        }

        throw new AssertionError("Expected the rules to refuse the call");
    }
}
