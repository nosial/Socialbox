package net.nosial.socialbox.server.integration.hosts;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.management.ManagementBlockEntry;
import net.nosial.socialbox.objects.management.ManagementLogEntry;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ServerBlockTest extends ChatTestSupport
{
    @Test
    public void testBlockedAccount()
    {
        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.MILK));
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        BoardAddress board = alice.client().boards().create(new BoardAddress(uniqueName("blocked"), TestServers.MILK), BoardSettings.community("Blocked", null)).board();
        UUID post = alice.client().boards().post(board, "Before", null, List.of()).item().itemUuid();

        assertTrue(keeper.management().block(alice.address(), "Spam"));
        try
        {
            assertFalse(keeper.management().block(alice.address(), "Again"));
            ManagementBlockEntry entry = keeper.management().listBlocks(1).items().stream().filter(block -> block.subject().equals(alice.address()))
                    .findFirst().orElseThrow();
            assertEquals("Spam", entry.note());
            assertEquals(TestServers.ADMINISTRATOR, entry.actor().username());

            assertThrows(SocialboxException.class, () -> alice.client().boards().post(board, "After", null, List.of()));
            assertRefused(StandardError.FORBIDDEN, () -> this.visit(alice, TestServers.MILK));

            assertEquals(1, bob.client().boards().vote(board, post, 1).upvotes());
        }
        finally
        {
            assertTrue(keeper.management().unblock(alice.address()));
        }

        assertFalse(keeper.management().unblock(alice.address()));
        assertTrue(this.visit(alice, TestServers.MILK).getSessionInfo().authenticated());
        List<String> actions = keeper.management().listLog(1).items().stream().filter(entry -> alice.address().toString().equals(entry.target()))
                .map(ManagementLogEntry::method).toList();
        assertEquals(List.of(StandardMethod.MANAGEMENT_UNBLOCK.getName(), StandardMethod.MANAGEMENT_BLOCK.getName()), actions);

        List<ManagementLogEntry> entries = keeper.management().listLog(1).items();
        assertTrue(entries.get(0).follows(entries.get(1)));
        byte[] forgotten = new LpWriter().integer(entries.getFirst().seq() + 1).lp(new byte[32]).toByteArray();
        byte[] rewritten = new LpWriter().integer(entries.getFirst().seq()).lp(new byte[32]).toByteArray();
        byte[] known = keeper.sync().get("management.log", "newest");
        for(byte[] seen : List.of(forgotten, rewritten))
        {
            keeper.sync().put("management.log", "newest", seen);
            assertTrue(assertThrows(VerificationException.class, () -> keeper.management().listLog(1)).is(VerificationException.Reason.INTEGRITY));
        }

        keeper.sync().put("management.log", "newest", known);
        assertEquals(entries.getFirst().seq(), keeper.management().listLog(1).items().getFirst().seq());
    }

    @Test
    public void testBlockedDomain()
    {
        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.MILK));
        TestUser alice = this.register("alice", TestServers.SUGAR);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        assertTrue(this.visit(alice, TestServers.MILK).ping());
        TestUser member = this.register("member", TestServers.MILK);
        for(int i = 0; i < 8; i++)
        {
            assertTrue(this.visit(member, TestServers.SUGAR).ping());
        }

        PeerAddress domain = PeerAddress.host(TestServers.SUGAR);
        assertTrue(keeper.management().block(domain, null));
        try
        {
            assertRefused(StandardError.FORBIDDEN, () -> this.visit(alice, TestServers.MILK));
            assertTrue(this.visit(bob, TestServers.MILK).ping());
            assertTrue(this.anonymous(TestServers.MILK, TransportType.TCP).ping());
        }
        finally
        {
            assertTrue(keeper.management().unblock(domain));
        }

        assertTrue(this.visit(alice, TestServers.MILK).ping());
        assertTrue(this.visit(member, TestServers.SUGAR).ping());
    }

    @Test
    public void testMovingDoesNotLiftABlock()
    {
        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.MILK));
        TestUser alice = this.register("alice", TestServers.COFFEE);
        alice.client().resolveOwnState();
        assertTrue(keeper.management().block(alice.address(), null));
        try
        {
            PeerAddress next = randomAddress("alice", TestServers.SUGAR);
            SocialboxClient moved = this.track(alice.client().moving().moveTo(alice.identity(), next, registrationHandler(TestServers.SUGAR)));
            assertRefused(StandardError.FORBIDDEN, () -> this.track(SocialboxClient.builder().session(moved.getSessionIdentity()).server(TestServers.MILK).connect()));
        }
        finally
        {
            keeper.management().unblock(alice.address());
        }
    }

    @Test
    public void testDirectChatsAreRefusedButSealedMailArrives()
    {
        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.TEAPOT));
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        UUID chat = alice.client().chats().startDirect(bob.address()).chatUuid();
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        alice.client().chats().sendDirect(chat, ChatContent.text("Before"), null);
        this.awaitTexts(bob, chat, Set.of("Before"));

        assertTrue(keeper.management().block(alice.address(), null));
        try
        {
            alice.client().chats().sendDirect(chat, ChatContent.text("While blocked"), null);
            alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Sealed", "The server cannot see who wrote this"));
            eventually(() ->
            {
                bob.client().inbox().sync();
                return bob.client().inbox().listEntries();
            }, entries -> entries.stream().anyMatch(entry -> entry.summary() != null && "Sealed".equals(entry.summary().subject())));
            bob.client().chats().syncDirect();
            assertFalse(messageTexts(bob.client().chats().direct(chat).messages()).contains("While blocked"));
        }
        finally
        {
            keeper.management().unblock(alice.address());
        }

        alice.client().chats().sendDirect(chat, ChatContent.text("After"), null);
        this.awaitTexts(bob, chat, Set.of("Before", "After"));
    }

    @Test
    public void testOwnAccountsAreNotBlocked()
    {
        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.MILK));
        TestUser member = this.register("member", TestServers.MILK);
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> keeper.management().block(member.address(), null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> keeper.management().block(PeerAddress.host(TestServers.MILK), null));
        assertError(StandardError.RPC_METHOD_NOT_FOUND, () -> member.client().management().block(randomAddress("victim", TestServers.COFFEE), null));
    }

    private SocialboxClient visit(TestUser user, String domain)
    {
        return this.track(SocialboxClient.builder().session(user.client().getSessionIdentity()).server(domain).connect());
    }

    private void awaitTexts(TestUser reader, UUID chat, Set<String> texts)
    {
        eventually(() ->
        {
            reader.client().chats().syncDirect();
            return messageTexts(reader.client().chats().direct(chat).messages());
        }, texts::equals);
    }
}
