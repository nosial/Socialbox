package net.nosial.socialbox.client.integration.chats;

import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.contacts.SharedPass;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = FunctionSet.CHATS, privateSpaces = true)
public class HiddenMembersTest extends ChatTestSupport
{
    @Test
    public void testStrangerInTheGroupSendsKeysAndMentions()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser admin = this.register("admin", this.remote);
        TestUser leaver = this.register("leaver", this.home);
        TestUser hidden = this.registerHidden("hidden", this.remote);
        ChatAddress chat = this.group(owner, hidden, leaver);
        owner.client().chats().invite(chat, admin.address(), SpaceRole.ADMIN, List.of(SpacePermission.BAN, SpacePermission.MEMBERS));
        admin.client().chats().acceptInvite(this.awaitMessage(admin, InboxMessageType.CHAT_INVITE));
        assertError(StandardError.PEER_NOT_FOUND, () -> admin.client().resolvePeer(hidden.address()));

        admin.client().chats().ban(chat, leaver.address(), 0);
        admin.client().chats().send(chat, ChatContent.text("Psst " + hidden.address()), null);
        hidden.client().chats().acceptRekey(this.awaitMessage(hidden, InboxMessageType.CHAT_REKEY));
        assertTrue(messageTexts(hidden.client().chats().readPrivate(chat).messages()).contains("Psst " + hidden.address()));
        this.awaitAlert(hidden, "chats.mention");
    }

    @Test
    public void testGroupPassOpensNothingElse()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser member = this.register("member", this.remote);
        TestUser hidden = this.registerHidden("hidden", this.home);
        ChatAddress chat = this.group(owner, hidden, member);
        ReachPass scoped = hidden.client().contacts().spacePass(chat);

        // It shows the keys and never the profile
        assertError(StandardError.PEER_NOT_FOUND, () -> member.client().resolvePeer(hidden.address(), scoped));

        // The server takes mail with it, and the device drops it, whatever thread it claims
        member.client().inbox().send(this.draft(hidden.address(), "Buy now", chat.alertThread(), scoped));
        member.client().inbox().send(this.draft(hidden.address(), "Elsewhere", UUID.randomUUID(), scoped));
        owner.client().inbox().send(MailDraft.mail(List.of(hidden.address()), "Later", "From a contact"));
        this.awaitSubject(hidden, "Later");
        assertFalse(hidden.client().inbox().listEntries().stream().anyMatch(entry -> entry.summary() != null &&
                List.of("Buy now", "Elsewhere").contains(entry.summary().subject())));

        hidden.client().chats().leave(chat);
        TestUser late = this.register("late", this.remote);
        assertError(StandardError.PEER_NOT_FOUND, () -> late.client().inbox().send(this.draft(hidden.address(), "Late", chat.alertThread(), scoped)));
    }

    @Test
    public void testReplyToAllReachesHiddenRecipients()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser hidden = this.registerHidden("hidden", this.home);
        TestUser blind = this.registerHidden("blind", this.remote);
        alice.client().contacts().openLink(hidden.client().contacts().createLink());
        alice.client().contacts().openLink(blind.client().contacts().createLink());
        MailDraft draft = MailDraft.mail(List.of(bob.address(), hidden.address()), "Plans", "Who is in?");
        alice.client().inbox().send(new MailDraft(draft.type(), draft.to(), List.of(), List.of(blind.address()), draft.subject(), draft.text(), draft.content(),
                draft.items(), null, null, draft.threadUuid(), null, null, false, null, null));

        OpenedMessage plans = bob.client().inbox().open(this.awaitSubject(bob, "Plans"));
        assertEquals(List.of(hidden.address()), plans.message().passes().stream().map(SharedPass::account).filter(account -> !account.equals(bob.address())).toList());
        assertFalse(plans.message().passes().stream().anyMatch(pass -> pass.account().equals(blind.address())));
        assertError(StandardError.PEER_NOT_FOUND, () -> bob.client().inbox().send(MailDraft.mail(List.of(hidden.address()), "Unasked", "Hello")));

        bob.client().inbox().send(MailDraft.replyTo(plans.message(), bob.address(), true, "Re: ", "I am"));
        this.awaitSubject(hidden, "Re: Plans");
        this.awaitSubject(alice, "Re: Plans");
    }

    private ChatAddress group(TestUser owner, TestUser hidden, TestUser other)
    {
        owner.client().contacts().openLink(hidden.client().contacts().createLink());
        ChatAddress chat = owner.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Hidden", null));
        for(TestUser invited : List.of(hidden, other))
        {
            owner.client().chats().invite(chat, invited.address());
            invited.client().chats().acceptInvite(this.awaitMessage(invited, InboxMessageType.CHAT_INVITE));
        }

        return chat;
    }

    private MailDraft draft(PeerAddress to, String subject, UUID thread, ReachPass pass)
    {
        return new MailDraft(InboxMessageType.MAIL, List.of(to), null, null, subject, "Hello", null, null, null, null, thread, null, null, false, null,
                List.of(new SharedPass(to, pass)));
    }

    private MailboxEntry awaitSubject(TestUser user, String subject)
    {
        return eventually(() ->
        {
            user.client().inbox().sync();
            return user.client().inbox().listEntries().stream().filter(entry -> entry.summary() != null &&
                    subject.equals(entry.summary().subject())).findFirst().orElse(null);
        }, entry -> entry != null);
    }
}
