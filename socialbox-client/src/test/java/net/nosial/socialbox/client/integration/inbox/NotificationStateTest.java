package net.nosial.socialbox.client.integration.inbox;

import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.NotificationsMethods;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.client.objects.notifications.NotificationStack;
import net.nosial.socialbox.enums.notifications.NotificationActionType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class NotificationStateTest extends SocialboxTestCase
{
    @Test
    public void testNotificationsStackByThread()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser john = this.register("john", TestServers.TEAPOT);
        TestUser carol = this.register("carol", TestServers.COFFEE);
        BoardAddress board = alice.client().boards().create("busy" + System.nanoTime() % 100000, BoardSettings.community("Busy", null)).board();
        BoardItemView post = alice.client().boards().post(board, "Busy thread", null, List.of());
        john.client().boards().comment(board, post, "First");
        carol.client().boards().comment(board, post, "Second");
        john.client().boards().comment(board, post, "Third");

        UUID thread = threadOf(board, post);
        NotificationEntry entry = this.awaitNotification(alice, thread);
        List<NotificationStack> stacks = alice.client().notifications().listStacks().stream().filter(stack -> thread.equals(stack.threadUuid()))
                .toList();
        assertEquals(1, stacks.size());
        assertTrue(names(entry).stream().allMatch(participant -> participant.equals(john.address().toString()) ||
                participant.equals(carol.address().toString())));
        assertTrue(stacks.getFirst().entries().stream().mapToInt(other -> other.content().count()).sum() >= 1);
    }

    @Test
    public void testReadAndDismiss()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser john = this.register("john", TestServers.TEAPOT);
        BoardAddress board = alice.client().boards().create("marks" + System.nanoTime() % 100000, BoardSettings.community("Marks", null)).board();
        BoardItemView post = alice.client().boards().post(board, "Read me", null, List.of());
        john.client().boards().comment(board, post, "Hi");
        NotificationEntry entry = this.awaitNotification(alice, threadOf(board, post));

        alice.client().notifications().setRead(List.of(entry), true);
        var laptop = this.signIn(alice.identity());
        laptop.notifications().sync();
        assertTrue(laptop.notifications().listEntries().stream().filter(other -> other.id().equals(entry.id())).allMatch(NotificationEntry::read));
        assertEquals(0, laptop.notifications().unread());

        alice.client().notifications().delete(List.of(entry));
        laptop.notifications().sync();
        assertTrue(laptop.notifications().listEntries().stream().noneMatch(other -> other.id().equals(entry.id())));
    }

    @Test
    public void testInvitationActions()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser john = this.register("john", TestServers.TEAPOT);
        BoardAddress board = alice.client().boards().create("club" + System.nanoTime() % 100000, BoardSettings.community("Club", null)).board();
        alice.client().boards().invite(board, john.address(), List.of(SpacePermission.PIN));

        UUID thread = NotificationsMethods.threadUuid(TestServers.COFFEE, board.container());
        NotificationEntry entry = this.awaitNotification(john, thread);
        assertEquals("boards.invited", entry.content().category());
        NotificationAction accept = entry.content().getAction("accept");
        assertEquals(NotificationActionType.CLIENT, accept.type());
        john.client().notifications().act(entry, accept);
        assertEquals(SpaceRole.ADMIN, alice.client().boards().getState(board).roleOf(john.address()));
    }
}
