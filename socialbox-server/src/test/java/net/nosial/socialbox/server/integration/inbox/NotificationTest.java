package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailFolder;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.notifications.NotificationActionType;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = FunctionSet.BOARDS)
public class NotificationTest extends SocialboxTestCase
{
    @Test
    public void testCommentNotifiesAuthor()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BoardAddress board = alice.client().boards().create(uniqueName("talk"), BoardSettings.community("Talk", null)).board();
        BoardItemView post = alice.client().boards().post(board, "What do you think?", "Tell me", List.of());
        john.client().boards().comment(board, post, "I think it's great");

        NotificationEntry entry = this.awaitNotification(alice, threadOf(board, post));
        NotificationContent notification = entry.content();
        assertTrue(entry.isVerified(), String.valueOf(entry.entry().verification().reason()));
        assertEquals(PeerAddress.host(this.home), entry.sender());
        assertEquals(List.of(john.address().toString()), names(entry));
        assertEquals("boards.comment", notification.category());
        assertEquals("What do you think?", notification.title());
        assertEquals(board, notification.link().target());
        assertEquals(post.item().itemUuid(), notification.link().itemUuid());
        assertTrue(notification.actions().stream().anyMatch(action -> action.type() == NotificationActionType.OPEN));
        assertEquals(InboxCategory.NOTIFICATION, entry.entry().item().category());
        assertTrue(alice.client().inbox().listEntries(MailFolder.NOTIFICATIONS).contains(entry.entry()));
        assertFalse(alice.client().inbox().listEntries(MailFolder.INBOX).contains(entry.entry()));
    }

    @Test
    public void testBlockedAccountsDoNotNotify()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        TestUser carol = this.register("carol", this.home);
        BoardAddress board = alice.client().boards().create(uniqueName("blocked"), BoardSettings.community("Blocked", null)).board();
        BoardItemView post = alice.client().boards().post(board, "Anyone?", null, List.of());
        alice.client().contacts().block(john.address());
        john.client().boards().comment(board, post, "Me");
        carol.client().boards().comment(board, post, "Me too");
        assertEquals(List.of(carol.address().toString()), names(this.awaitNotification(alice, threadOf(board, post))));
        assertEquals(2, alice.client().boards().getItems(board, List.of(post.item().itemUuid())).getFirst().comments(), "the board keeps both");
    }

    @Test
    public void testRemoteParticipantIsNotified()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        TestUser carol = this.register("carol", this.home);
        BoardAddress board = alice.client().boards().create(uniqueName("remote"), BoardSettings.community("Remote", null)).board();
        BoardItemView post = alice.client().boards().post(board, "Cross-server", null, List.of());
        BoardItemView comment = john.client().boards().comment(board, post, "Hello from teapot");
        carol.client().boards().comment(board, comment, "Hello back, John");

        NotificationEntry entry = this.awaitNotification(john, threadOf(board, post));
        assertTrue(entry.isVerified(), String.valueOf(entry.entry().verification().reason()));
        assertEquals(this.home, entry.entry().item().origin());
        assertEquals("boards.reply", entry.content().category());
        assertEquals(List.of(carol.address().toString()), names(entry));
    }

    @Test
    public void testMuteAndUnmute() throws InterruptedException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        BoardAddress board = alice.client().boards().create(uniqueName("quiet"), BoardSettings.community("Quiet", null)).board();
        BoardItemView post = alice.client().boards().post(board, "Leave me alone", null, List.of());
        UUID thread = threadOf(board, post);

        alice.client().boards().setNotifications(board, post.item().itemUuid(), false);
        assertFalse(alice.client().boards().notificationsOn(board, post.item().itemUuid()));
        assertTrue(alice.client().inbox().isThreadMuted(thread, PeerAddress.host(board.domain())));
        john.client().boards().comment(board, post, "Can you hear me?");
        Thread.sleep(6_000);
        alice.client().notifications().sync();
        assertTrue(this.notifications(alice, thread).isEmpty());

        alice.client().boards().setNotifications(board, post.item().itemUuid(), true);
        assertTrue(alice.client().boards().notificationsOn(board, post.item().itemUuid()));
        john.client().boards().comment(board, post, "And now?");
        assertTrue(this.awaitNotification(alice, thread).isVerified());
    }

    @Test
    public void testNotificationsTurnedOff() throws InterruptedException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        var settings = alice.client().inbox().getSettings();
        alice.client().inbox().setSettings(new InboxSettings(settings.message(), settings.share(),
                settings.invitation(), false));
        BoardAddress board = alice.client().boards().create(uniqueName("off"), BoardSettings.community("Off", null)).board();
        BoardItemView post = alice.client().boards().post(board, "Silence", null, List.of());
        john.client().boards().comment(board, post, "Anyone?");
        Thread.sleep(6_000);
        alice.client().notifications().sync();
        assertTrue(this.notifications(alice, threadOf(board, post)).isEmpty());
    }

    @Test
    public void testMentionsReachOnlyThoseWhoTookPart() throws InterruptedException
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.remote);
        TestUser stranger = this.register("stranger", this.home);
        BoardAddress board = alice.client().boards().create(uniqueName("named"), BoardSettings.community("Named", null)).board();
        john.client().boards().post(board, "Hello", null, List.of());
        BoardItemView post = alice.client().boards().post(board, "Plans", "What do you say, " + john.address() + " and " + stranger.address() + "?", List.of());

        NotificationEntry entry = this.awaitNotification(john, threadOf(board, post));
        assertEquals("boards.mention", entry.content().category());
        assertEquals(List.of(alice.address().toString()), names(entry));
        assertEquals(post.item().itemUuid(), entry.content().link().itemUuid());
        assertTrue(this.notifications(stranger, threadOf(board, post)).isEmpty(), "A board does not reach people who never used it");
    }
}
