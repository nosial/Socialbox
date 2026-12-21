package net.nosial.socialbox.server.integration.hosts;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardEntry;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BoardHostTest extends SocialboxTestCase
{
    @Test
    public void testAccountsOfOtherDomainsRunABoard()
    {
        TestUser owner = this.register("owner", TestServers.COFFEE);
        TestUser john = this.register("john", TestServers.SUGAR);
        TestUser troll = this.register("troll", TestServers.TEAPOT);
        BoardAddress board = this.board(owner);

        BoardItemView post = john.client().boards().post(board, "From sugar", "A server without boards", List.of());
        assertTrue(owner.client().boards().verify(post));
        assertEquals(1, troll.client().boards().vote(board, post.item().itemUuid(), 1).upvotes());
        BoardItemView spam = troll.client().boards().post(board, "Spam", null, List.of());

        UUID spamItem = spam.item().itemUuid();
        assertThrows(SocialboxException.class, () -> john.client().boards().deleteItem(board, spam));
        assertError(StandardError.SPACE_LOG_INVALID, () -> john.client().boards().act(board, BoardEntryType.REMOVE_ITEM, null, spamItem));
        assertError(StandardError.SPACE_LOG_INVALID, () -> john.client().boards().ban(board, troll.address(), 0));
        // Only its author deletes a post; whoever runs the board removes it through the board's log
        owner.client().boards().act(board, BoardEntryType.REMOVE_ITEM, null, spamItem);
        assertTrue(john.client().boards().getItems(board, List.of(spamItem)).getFirst().removed());
        owner.client().boards().ban(board, troll.address(), 0);
        assertError(StandardError.FORBIDDEN, () -> troll.client().boards().post(board, "Again", null, List.of()));
    }

    @Test
    public void testNobodyPassesForAnother()
    {
        TestUser owner = this.register("owner", TestServers.COFFEE);
        TestUser mallory = this.register("mallory", TestServers.COFFEE);
        BoardAddress board = this.board(owner);

        assertRefused(StandardError.STANDING_INVALID, () -> this.track(SocialboxClient.builder().session(SessionIdentity.generate(owner.address()))
                .server(TestServers.MILK).connect()));
        BoardItemView real = owner.client().boards().post(board, "Genuine", null, List.of());
        SocialboxClient session = mallory.client().forDomain(TestServers.MILK);
        assertThrows(SocialboxException.class, () -> session.call(StandardMethod.BOARDS_SEND, Map.of("board", board, "item", real.item(), "content",
                real.content()), Object.class));
        BoardEntry forged = BoardEntry.create(new BoardAddress(uniqueName("forged"), TestServers.MILK), null, BoardEntryType.CREATE, owner.address(), null, null,
                null, BoardSettings.community("Forged", null), null, mallory.client().getSessionIdentity().signingKeyPair());
        assertThrows(SocialboxException.class, () -> session.call(StandardMethod.BOARDS_CREATE, Map.of("entry", forged), Object.class));
    }

    @Test
    public void testNotificationsReachEveryone()
    {
        TestUser owner = this.register("owner", TestServers.COFFEE);
        TestUser moderator = this.register("moderator", TestServers.MILK);
        TestUser john = this.register("john", TestServers.TEAPOT);
        BoardAddress board = this.board(owner);
        for(TestUser author : List.of(owner, moderator))
        {
            BoardItemView post = author.client().boards().post(board, "What do you think?", null, List.of());
            john.client().boards().comment(board, post, "Good");
            NotificationEntry entry = this.awaitNotification(author, threadOf(board, post));
            assertTrue(entry.isVerified(), String.valueOf(entry.entry().verification().reason()));
            assertEquals(PeerAddress.host(TestServers.MILK), entry.sender());
            assertEquals(List.of(john.address().toString()), names(entry));
        }
    }

    @Test
    public void testTheServerIsModerated()
    {
        TestUser owner = this.register("owner", TestServers.COFFEE);
        BoardAddress board = this.board(owner);
        UUID post = owner.client().boards().post(board, "Illegal", null, List.of()).item().itemUuid();
        SocialboxClient keeper = this.track(TestServers.administrator(TestServers.MILK));
        assertTrue(keeper.management().withholdItem(board, post));
        assertTrue(owner.client().boards().getItems(board, List.of(post)).stream().allMatch(view -> view.content() == null));
        assertError(StandardError.FEATURE_DISABLED, () -> owner.client().boards().createPrivate(TestServers.MILK, BoardSettings.community("Hidden", null)));
    }

    private BoardAddress board(TestUser owner)
    {
        BoardAddress board = new BoardAddress(uniqueName("milk"), TestServers.MILK);
        assertEquals(owner.address(), owner.client().boards().create(board, BoardSettings.community("Milk", null)).owner());
        return board;
    }
}
