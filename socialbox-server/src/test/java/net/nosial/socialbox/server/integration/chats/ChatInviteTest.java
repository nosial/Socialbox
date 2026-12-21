package net.nosial.socialbox.server.integration.chats;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.chats.PrivateChatView;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.SpaceJoin;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = {FunctionSet.CHATS, FunctionSet.BOTS}, privateSpaces = true)
public class ChatInviteTest extends ChatTestSupport
{
    @Test
    public void testStrangersOfOtherServersWrite()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.home);
        ChatSettings settings = new ChatSettings("Mixed", null, SpacePosting.MEMBERS, SpaceJoin.INVITE, true, true, 0, true, false, false);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, settings);

        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        alice.client().chats().invite(chat, carol.address());
        carol.client().chats().acceptInvite(this.awaitMessage(carol, InboxMessageType.CHAT_INVITE));

        alice.client().chats().send(chat, ChatContent.text("From alice"), null);
        bob.client().chats().send(chat, ChatContent.text("From bob"), null);
        carol.client().chats().send(chat, ChatContent.text("From carol"), null);
        for(TestUser member : List.of(alice, bob, carol))
        {
            PrivateChatView view = member.client().chats().readPrivate(chat);
            assertEquals(SpaceRole.MEMBER, view.state().roleOf(bob.address()));
            assertEquals(SpaceRole.MEMBER, view.state().roleOf(carol.address()));
            assertEquals(Set.of("From alice", "From bob", "From carol"), messageTexts(view.messages()), member.address().toString());
        }
    }

    @Test
    public void testUndeliverableInvitationHoldsNoPlace()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        InboxSettings settings = bob.client().inbox().getSettings();
        bob.client().inbox().setSettings(new InboxSettings(settings.message(), settings.share(), false, settings.notification(), settings.retention(),
                settings.bots()));
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Closed", null));

        assertError(StandardError.RECIPIENT_REJECTED, () -> alice.client().chats().invite(chat, bob.address()));
        assertTrue(alice.client().chats().readPrivate(chat).state().getInvited().isEmpty());
    }

    @Test
    public void testPublicInviteAndReinvite()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatSettings open = ChatSettings.group("Club", null);
        ChatSettings inviteOnly = new ChatSettings(open.title(), open.description(), open.posting(), SpaceJoin.INVITE, open.files(), open.reactions(),
                open.slowMode(), open.history(), open.listed(), open.remote());
        ChatAddress chat = alice.client().chats().create(uniqueName("club"), inviteOnly).chat();

        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().join(chat);
        bob.client().chats().send(chat, ChatContent.text("Hello club"), null);
        assertTrue(messageTexts(alice.client().chats().listHistory(chat, null, 20)).contains("Hello club"));

        bob.client().chats().leave(chat);
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().join(chat);
        bob.client().chats().send(chat, ChatContent.text("Back again"), null);
        assertTrue(messageTexts(alice.client().chats().listHistory(chat, null, 20)).contains("Back again"));

        alice.client().chats().withdrawInvite(chat, bob.address());
    }
}
