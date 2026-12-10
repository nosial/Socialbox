package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.ResolvedLink;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.StandardError;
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

public class PrivateLinksTest extends ChatTestSupport
{
    @Test
    public void testPrivateLinks()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        TestUser carol = this.register("carol", TestServers.COFFEE);

        ChatAddress chat = alice.client().chats().createPrivate(TestServers.COFFEE, ChatSettings.privateGroup("Secret", null));
        alice.client().chats().invite(chat, bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        ChatMessage hello = alice.client().chats().send(chat, ChatContent.text("Members only"), null);
        Hotlink chatLink = Hotlink.parse(chat + "#" + hello.messageUuid());
        assertEquals("Members only", bob.client().links().resolve(chatLink).message().content().text());
        assertError(StandardError.FORBIDDEN, () -> carol.client().links().resolve(chatLink));
        assertNull(bob.client().links().resolve(Hotlink.item(chat, UUID.randomUUID())));
        alice.client().chats().deleteMessage(chat, hello.messageUuid());
        assertNull(bob.client().links().resolve(chatLink));

        BoardAddress board = alice.client().boards().createPrivate(TestServers.COFFEE, BoardSettings.community("Club", null));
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
}
