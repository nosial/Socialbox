package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.ResolvedLink;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.boards.BoardItem;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatSettings;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = FunctionSet.INBOX, home = {FunctionSet.BOARDS, FunctionSet.CHATS}, privateSpaces = true)
public class PrivateLinksTest extends ChatTestSupport
{
    @Test
    public void testPrivateLinks()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.home);

        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Secret", null));
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        ChatMessage hello = alice.client().chats().send(chat, ChatContent.text("Members only"), null);
        Hotlink chatLink = Hotlink.parse(chat + "#" + hello.messageUuid());
        assertEquals("Members only", bob.client().links().resolve(chatLink).message().content().text());
        assertError(StandardError.FORBIDDEN, () -> carol.client().links().resolve(chatLink));
        assertNull(bob.client().links().resolve(Hotlink.item(chat, UUID.randomUUID())));
        alice.client().chats().deleteMessage(chat, hello.messageUuid());
        assertNull(bob.client().links().resolve(chatLink));

        BoardAddress board = alice.client().boards().createPrivate(this.home, BoardSettings.community("Club", null));
        BoardItem post = alice.client().boards().postPrivate(board, "Private post", null, List.of());
        alice.client().boards().invitePrivate(board, bob.address());
        bob.client().boards().acceptInvite(this.awaitMessage(bob, InboxMessageType.BOARD_INVITE));
        ResolvedLink resolved = bob.client().links().resolve(Hotlink.item(board, post.itemUuid()));
        assertEquals("Private post", resolved.post().content().title());
        assertError(StandardError.FORBIDDEN, () -> carol.client().links().resolve(Hotlink.item(board, post.itemUuid())));

        // The spaces themselves resolve for members only, from their sealed records
        assertEquals("Club", bob.client().links().resolve(Hotlink.of(board)).board().settings().title());
        assertEquals("Secret", bob.client().links().resolve(Hotlink.of(chat)).chat().settings().title());
        assertError(StandardError.FORBIDDEN, () -> carol.client().links().resolve(Hotlink.of(chat)));
    }

    @Test
    public void testOutsidersAndFormerMembers()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        TestUser carol = this.register("carol", this.third);
        ChatAddress chat = alice.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Secret", null));
        ChatAddress never = carol.client().chats().createPrivate(this.home, ChatSettings.privateGroup("Elsewhere", null));
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        ChatMessage before = alice.client().chats().send(chat, ChatContent.text("Before"), null);
        assertEquals("Before", bob.client().links().resolve(Hotlink.item(chat, before.messageUuid())).message().content().text());

        // An outsider gets the same answer for a real space, a real message in it and a space it was never part of
        SocialboxException real = assertThrows(SocialboxException.class, () -> carol.client().links().resolve(Hotlink.of(chat)));
        SocialboxException message = assertThrows(SocialboxException.class, () -> carol.client().links().resolve(Hotlink.item(chat,
                before.messageUuid())));
        SocialboxException foreign = assertThrows(SocialboxException.class, () -> bob.client().links().resolve(Hotlink.of(never)));
        assertEquals(real.getError(), message.getError());
        assertEquals(real.getError(), foreign.getError());

        alice.client().chats().removeMember(chat, bob.address(), false);
        ChatMessage after = alice.client().chats().send(chat, ChatContent.text("After"), null);
        ResolvedLink link;
        try
        {
            link = bob.client().links().resolve(Hotlink.item(chat, after.messageUuid()));
        }
        catch(SocialboxException e)
        {
            link = null;
        }

        assertTrue(link == null || link.message() == null, "a removed member read what came after");
    }
}
