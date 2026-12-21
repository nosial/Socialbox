package net.nosial.socialbox.client.integration.chats;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.enums.InvitationStatus;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.DirectChat;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Servers(value = {FunctionSet.INBOX, FunctionSet.CHATS}, home = FunctionSet.BOARDS, privateSpaces = true)
public class InvitationsTest extends ChatTestSupport
{
    @Test
    public void testPrivateChatAnsweredOnce()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Secret", null));
        alice.client().chats().invite(chat, bob.address());
        OpenedMessage invite = this.awaitMessage(bob, InboxMessageType.CHAT_INVITE);
        assertEquals(InvitationStatus.PENDING, bob.client().chats().invitationStatus(invite));
        bob.client().chats().acceptInvite(invite);
        assertEquals(InvitationStatus.ACCEPTED, bob.client().chats().invitationStatus(invite));

        assertError(StandardError.CONFLICT, () -> bob.client().chats().declineInvite(invite));
        assertError(StandardError.CONFLICT, () -> bob.client().chats().acceptInvite(invite));
        assertEquals(SpaceRole.MEMBER, alice.client().chats().readPrivate(chat).state().roleOf(bob.address()));

        SocialboxClient laptop = this.signIn(bob.identity());
        laptop.inbox().sync();
        OpenedMessage onLaptop = laptop.inbox().open(laptop.inbox().listEntries().stream().filter(entry -> entry.item().itemUuid().equals(
                invite.entry().item().itemUuid())).findFirst().orElseThrow());
        assertEquals(InvitationStatus.ACCEPTED, laptop.chats().invitationStatus(onLaptop));
    }

    @Test
    public void testPrivateBoardDeclinedOnce()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser john = this.register("john", this.home);
        BoardAddress board = alice.client().boards().createPrivate(this.home, BoardSettings.community("Club", null));
        alice.client().boards().invitePrivate(board, john.address());
        OpenedMessage invite = this.awaitMessage(john, InboxMessageType.BOARD_INVITE);
        john.client().boards().declineInvite(invite);
        assertEquals(InvitationStatus.DECLINED, john.client().boards().invitationStatus(invite));
        assertError(StandardError.CONFLICT, () -> john.client().boards().acceptInvite(invite));
        assertEquals(SpaceRole.VISITOR, alice.client().boards().readPrivate(board).state().roleOf(john.address()));
    }

    @Test
    public void testDirectChatNotClosedByLateDecline()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        DirectChat chat = alice.client().chats().startDirect(bob.address());
        OpenedMessage invite = this.awaitMessage(bob, InboxMessageType.CHAT_INVITE);
        bob.client().chats().acceptInvite(invite);
        assertError(StandardError.CONFLICT, () -> bob.client().chats().declineInvite(invite));
        eventually(() ->
        {
            alice.client().chats().syncDirect();
            return alice.client().chats().direct(chat.chatUuid()).chat().state();
        }, DirectChat.ACTIVE::equals);

        // A refusal sent after accepting (a misbehaving client) is ignored by the inviter
        bob.client().inbox().send(new MailDraft(InboxMessageType.CHAT_DECLINE, List.of(alice.address()), null, null, null, null,
                Map.of("chat_uuid", chat.chatUuid()), null, null, null, null, null));
        alice.client().chats().applyDecline(this.awaitMessage(alice, InboxMessageType.CHAT_DECLINE));
        assertEquals(DirectChat.ACTIVE, alice.client().chats().direct(chat.chatUuid()).chat().state());
    }

    @Test
    public void testParallelAnswersSettleOnce()
    {
        int devices = 6;
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Race", null));
        alice.client().chats().invite(chat, bob.address());
        OpenedMessage invite = this.awaitMessage(bob, InboxMessageType.CHAT_INVITE);
        List<SocialboxClient> sessions = parallel(devices, index -> index == 0 ? bob.client() : this.signIn(bob.identity()));
        List<OpenedMessage> opened = parallel(devices, index ->
        {
            SocialboxClient session = sessions.get(index);
            if(index == 0)
            {
                return invite;
            }

            session.inbox().sync();
            return session.inbox().open(session.inbox().listEntries().stream().filter(entry -> entry.item().itemUuid().equals(
                    invite.entry().item().itemUuid())).findFirst().orElseThrow());
        });

        List<String> outcomes = parallel(devices, index ->
        {
            boolean accept = index % 2 == 0;
            try
            {
                if(accept)
                {
                    sessions.get(index).chats().acceptInvite(opened.get(index));
                }
                else
                {
                    sessions.get(index).chats().declineInvite(opened.get(index));
                }

                return accept ? "accepted" : "declined";
            }
            catch(SocialboxException e)
            {
                assertEquals(StandardError.CONFLICT, e.getError(), e.getMessage());
                return null;
            }
        });

        List<String> winners = outcomes.stream().filter(outcome -> outcome != null).toList();
        assertEquals(1, winners.size(), outcomes.toString());
        boolean member = alice.client().chats().readPrivate(chat).state().roleOf(bob.address()) == SpaceRole.MEMBER;
        assertEquals(winners.getFirst().equals("accepted"), member);
        InvitationStatus expected = member ? InvitationStatus.ACCEPTED : InvitationStatus.DECLINED;
        eventually(() -> bob.client().chats().invitationStatus(invite), status -> status == expected);
    }
}
