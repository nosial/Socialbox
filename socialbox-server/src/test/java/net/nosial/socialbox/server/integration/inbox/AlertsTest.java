package net.nosial.socialbox.server.integration.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = FunctionSet.CHATS)
public class AlertsTest extends SocialboxTestCase
{
    private ChatAddress chat(TestUser owner, String name, TestUser... members)
    {
        ChatAddress chat = owner.client().chats().create(uniqueName(name), ChatSettings.group(name, null)).chat();
        for(TestUser member : members)
        {
            member.client().chats().join(chat);
        }

        return chat;
    }

    @Test
    public void testDismissedOnOneDeviceNeverShowsOnAnother()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = this.chat(alice, "talk", bob);
        SocialboxClient tablet = this.signIn(bob.identity());
        alice.client().chats().send(chat, ChatContent.text("Look, " + bob.address()), null);
        NotificationEntry alert = this.awaitAlert(bob, "chats.mention");
        tablet.notifications().syncAlerts();
        assertEquals(1, tablet.notifications().listAlerts().size());

        bob.client().notifications().dismissAlerts(List.of(alert));
        assertTrue(bob.client().notifications().listAlerts().isEmpty());
        assertTrue(tablet.notifications().syncAlerts().isEmpty());
        assertTrue(tablet.notifications().listAlerts().isEmpty(), "The device showing it takes it down");

        SocialboxClient phone = this.signIn(bob.identity());
        assertTrue(phone.notifications().syncAlerts().isEmpty(), "A device that wakes later never shows it");
        assertTrue(phone.chats().listHistory(chat, null, 10).stream().anyMatch(view -> view.message() != null && view.message().author().equals(alice.address())));
    }

    @Test
    public void testReadOnOneDeviceNeverShowsOnAnother()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = this.chat(alice, "read", bob);
        ChatMessage read = alice.client().chats().send(chat, ChatContent.text("Look, " + bob.address()), null);
        this.awaitAlert(bob, "chats.mention");
        SocialboxClient reader = this.signIn(bob.identity());
        reader.chats().markRead(chat.toString(), reader.chats().getMessages(chat, List.of(read.messageUuid())).getFirst().seq());

        SocialboxClient phone = this.signIn(bob.identity());
        assertTrue(phone.notifications().syncAlerts().isEmpty());
    }

    @Test
    public void testMutedChatStaysQuiet()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress quiet = this.chat(alice, "quiet", bob);
        ChatAddress loud = this.chat(alice, "loud", bob);
        bob.client().notifications().setAlertsMuted(quiet, true);
        assertEquals(List.of(quiet.alertThread()), bob.client().notifications().listMuted(this.home, List.of(quiet.alertThread(), loud.alertThread())));
        alice.client().chats().send(quiet, ChatContent.text("Psst " + bob.address()), null);
        alice.client().chats().send(loud, ChatContent.text("Hey " + bob.address()), null);
        assertEquals(loud, this.awaitAlert(bob, "chats.mention").content().link().target());
        assertEquals(1, bob.client().notifications().listAlerts().size());
    }


    @Test
    public void testBlockedAuthorsStayQuiet()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress first = this.chat(alice, "first", bob);
        TestUser carol = this.register("carol", this.home);
        ChatAddress second = this.chat(carol, "second", bob);
        bob.client().contacts().block(alice.address());
        alice.client().chats().send(first, ChatContent.text("Hey " + bob.address()), null);
        carol.client().chats().send(second, ChatContent.text("Hi " + bob.address()), null);
        assertEquals(second, this.awaitAlert(bob, "chats.mention").content().link().target());
        assertEquals(1, bob.client().notifications().listAlerts().size());
    }
    @Test
    public void testRepliesAlert()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = this.chat(alice, "reply", bob);
        ChatMessage asked = bob.client().chats().send(chat, ChatContent.text("Anyone?"), null);
        ChatMessage answer = alice.client().chats().send(chat, ChatContent.text("Me"), asked.messageUuid());
        assertEquals(answer.messageUuid(), this.awaitAlert(bob, "chats.reply").content().link().itemUuid());
    }

    @Test
    public void testDismissTakesOnlyIds()
    {
        TestUser alice = this.register("alice", this.home);
        assertTrue(alice.client().call(StandardMethod.INBOX_DISMISS_ALERTS, Map.of("item_uuids",
                List.of(Uuids.generate())), Boolean.class));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().call(StandardMethod.INBOX_DISMISS_ALERTS,
                Map.of("item_uuids", Collections.nCopies(257, Uuids.generate())), Boolean.class));
    }
}
