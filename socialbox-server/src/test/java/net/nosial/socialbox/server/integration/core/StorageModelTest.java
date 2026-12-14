package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.chats.PrivateChatView;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.SpaceJoin;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.inbox.InboxSettings;
import net.nosial.socialbox.objects.portable.MailFileInterface;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class StorageModelTest extends SocialboxTestCase
{
    private static final long SHORT = 2_000;

    @Test
    public void testMailHeldUntilArchived()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        InboxSettings current = bob.client().inbox().getSettings();
        bob.client().inbox().setSettings(new InboxSettings(current.message(), current.share(), current.invitation(), current.notification(), SHORT));
        SocialboxClient laptop = this.signIn(bob.identity());
        alice.client().inbox().send(new MailDraft(InboxMessageType.MAIL, List.of(bob.address()), null, null, "Keep me", "Until archived", null,
                null, null, null, null, null));
        eventually(() -> bob.client().inbox().sync(), entries -> !entries.isEmpty());

        List<MailFileInterface> archived = new ArrayList<>();
        assertEquals(1, bob.client().inbox().archive(archived::add, false));
        assertTrue(archived.getFirst().check());
        sleep(7_000);
        assertFalse(laptop.inbox().sync().isEmpty());

        assertEquals(1, laptop.inbox().archive(file -> { }, false));
        eventually(() -> laptop.inbox().sync(), List::isEmpty);
    }

    @Test
    public void testBoardCleanup()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        BoardSettings settings = new BoardSettings("Short lived", null, SpacePosting.EVERYONE, true, true, true, true, false, SHORT);
        BoardAddress board = alice.client().boards().create(uniqueName("brief"), settings).board();
        BoardItemView fleeting = alice.client().boards().post(board, "Fleeting", "Gone soon", List.of());
        BoardItemView pinned = alice.client().boards().post(board, "Pinned", "Stays", List.of());
        alice.client().boards().act(board, BoardEntryType.PIN, null, pinned.item().itemUuid());
        eventually(() -> alice.client().boards().getItems(board, List.of(fleeting.item().itemUuid())), List::isEmpty);
        assertEquals(1, alice.client().boards().getItems(board, List.of(pinned.item().itemUuid())).size());
    }

    @Test
    public void testChatCleanup()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        ChatSettings brief = new ChatSettings("Brief", null, SpacePosting.MEMBERS, SpaceJoin.OPEN, true, true, 0, true, true, true, SHORT);
        ChatAddress chat = alice.client().chats().create(uniqueName("brief"), brief).chat();
        alice.client().chats().send(chat, ChatContent.text("Soon gone"), null);
        eventually(() -> alice.client().chats().listHistory(chat, null, 10), List::isEmpty);

        ChatSettings secret = new ChatSettings("Secret brief", null, SpacePosting.MEMBERS, SpaceJoin.INVITE, true, true, 0, true, false, true, SHORT);
        ChatAddress group = alice.client().chats().createPrivate(TestServers.COFFEE, secret);
        alice.client().chats().send(group, ChatContent.text("Sealed and soon gone"), null);
        assertEquals(1, alice.client().chats().readPrivate(group).messages().size());
        sleep(8_000);
        SocialboxClient laptop = this.signIn(alice.identity());
        PrivateChatView later = laptop.chats().readPrivate(group);
        assertTrue(later.messages().isEmpty());
        assertEquals(alice.address(), later.state().getOwner());
    }

    private static void sleep(long millis)
    {
        try
        {
            Thread.sleep(millis);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
    }
}
