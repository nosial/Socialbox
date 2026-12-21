package net.nosial.socialbox.client.integration.chats;

import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatSettings;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = FunctionSet.CHATS, privateSpaces = true)
public class ChatReinviteTest extends ChatTestSupport
{
    @Test
    public void testRekeyWhileInvited()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
        TestUser carol = this.register("carol", this.remote);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Moving", null));
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        alice.client().chats().invite(chat, carol.address());
        this.awaitMessage(carol, InboxMessageType.CHAT_INVITE);

        // Bob leaves the chat's keys behind; carol, still invited, is sent the new ones
        alice.client().chats().removeMember(chat, bob.address(), false);
        List<MailboxEntry> invitations = eventually(() ->
        {
            carol.client().inbox().sync();
            return carol.client().inbox().listEntries().stream().filter(entry -> entry.summary() != null &&
                    entry.summary().type() == InboxMessageType.CHAT_INVITE).toList();
        }, entries -> entries.size() == 2);

        OpenedMessage first = carol.client().inbox().open(invitations.getLast());
        carol.client().chats().acceptInvite(first);
        carol.client().chats().send(chat, ChatContent.text("Joined after the rekey"), null);
        assertTrue(messageTexts(alice.client().chats().readPrivate(chat).messages()).contains("Joined after the rekey"));
    }

    @Test
    public void testInviteAgain()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Again", null));
        alice.client().chats().invite(chat, bob.address());
        long seq = alice.client().chats().readPrivate(chat).state().getSeq();
        alice.client().chats().invite(chat, bob.address());
        assertEquals(seq, alice.client().chats().readPrivate(chat).state().getSeq());
        eventually(() ->
        {
            bob.client().inbox().sync();
            return bob.client().inbox().listEntries().stream().filter(entry -> entry.summary() != null &&
                    entry.summary().type() == InboxMessageType.CHAT_INVITE).count();
        }, count -> count == 2);
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        bob.client().chats().send(chat, ChatContent.text("Here"), null);
    }
}
