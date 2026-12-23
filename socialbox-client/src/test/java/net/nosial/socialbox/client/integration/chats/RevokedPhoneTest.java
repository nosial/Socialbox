package net.nosial.socialbox.client.integration.chats;

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.chats.PrivateChatView;
import net.nosial.socialbox.enums.AuthorStatus;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = {FunctionSet.BOARDS, FunctionSet.CHATS}, privateSpaces = true)
public class RevokedPhoneTest extends ChatTestSupport
{
    @Test
    public void testPublicSpacesStayReadable()
    {
        TestUser owner = this.register("owner", this.home);
        SocialboxClient phone = this.signIn(owner.identity());
        TypedKey phoneKey = phone.getIdentityKeyPair().publicKey();
        BoardAddress board = phone.boards().create(uniqueName("phone"), BoardSettings.community("Made on the phone", null)).board();
        ChatAddress chat = phone.chats().create(uniqueName("phone"), ChatSettings.group("Made on the phone", null)).chat();
        owner.client().sync().pull();
        owner.client().revokeSession(owner.identity(), phoneKey, true);

        TestUser reader = this.register("reader", this.remote);
        assertEquals(owner.address(), reader.client().boards().getState(board).getOwner());
        assertEquals(owner.address(), reader.client().chats().getState(chat).getOwner());

        // The account's log names the spaces only for whoever knows them already
        AccountSession revoked = owner.client().resolveOwnState().getSession(phoneKey);
        assertTrue(revoked.compromised());
        byte[] head = reader.client().boards().getState(board).getHash();
        assertTrue(revoked.spaceHeads().stream().anyMatch(name -> Arrays.equals(name, SpaceCryptography.logHead(board, 0, head))));
        assertFalse(revoked.spaceHeads().stream().anyMatch(name -> Arrays.equals(name, head)));
        assertEquals(List.of(phoneKey), owner.client().boards().entriesSignedBy(phoneKey, 0).stream().map(entry -> entry.signer()).toList());
    }

    @Test
    public void testPrivateChatKeepsWhatThePhoneWrote()
    {
        TestUser owner = this.register("owner", this.home);
        SocialboxClient phone = this.signIn(owner.identity());
        ChatAddress chat = phone.chats().createPrivate(this.home, ChatSettings.privateGroup("Made on the phone", null));
        phone.chats().send(chat, ChatContent.text("From the phone"), null);
        eventually(() ->
        {
            owner.client().sync().pull();
            return owner.client().chats().listSubscriptions();
        }, subscriptions -> subscriptions.stream().anyMatch(subscription -> subscription.chat().equals(chat)));
        owner.client().revokeSession(owner.identity(), phone.getIdentityKeyPair().publicKey(), true);

        TestUser reader = this.register("reader", this.remote);
        owner.client().chats().invite(chat, reader.address());
        reader.client().chats().acceptInvite(this.awaitMessage(reader, InboxMessageType.CHAT_INVITE));
        PrivateChatView view = reader.client().chats().readPrivate(chat);
        assertEquals(owner.address(), view.state().getOwner());

        ChatMessageView written = written(view.messages()).stream().filter(message -> "From the phone".equals(message.content().text())).findFirst().orElseThrow();
        assertEquals(AuthorStatus.UNCONFIRMED, written.author());
    }
}
