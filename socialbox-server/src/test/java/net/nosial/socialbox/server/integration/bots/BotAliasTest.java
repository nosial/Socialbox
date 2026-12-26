package net.nosial.socialbox.server.integration.bots;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.SocialboxBot;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.chats.DirectChatView;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.enums.contacts.TrustScope;
import net.nosial.socialbox.enums.inbox.AliasRole;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardContent;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.inbox.MessageAlias;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(value = {FunctionSet.INBOX, FunctionSet.CHATS}, home = {FunctionSet.BOARDS, FunctionSet.BOTS})
public class BotAliasTest extends ChatTestSupport
{
    private static final Alias JOHN = new Alias("john@telegram.org", "John", "telegram");
    private static final Alias JANE = new Alias("jane@telegram.org", "Jane", "telegram");

    @Test
    public void testRegularAccountsSpeakForNoAlias()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);

        ChatAddress chat = alice.client().chats().create(uniqueName("alias"), ChatSettings.group("Aliases", null)).chat();
        assertError(StandardError.FORBIDDEN, () -> alice.client().chats().send(chat, ChatContent.text("As John").withAlias(JOHN), null));
        alice.client().chats().send(chat, ChatContent.text("As myself"), null);

        BoardAddress board = alice.client().boards().create(uniqueName("alias"), BoardSettings.community("Aliases", null)).board();
        assertError(StandardError.FORBIDDEN, () -> alice.client().boards().post(board, BoardContent.of("As John", "Hi", null).withAlias(JOHN)));

        assertError(StandardError.FORBIDDEN, () -> alice.client().chats().startDirect(bob.address(), JOHN));

        alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Bridged", "From elsewhere")
                .withAliases(List.of(new MessageAlias(AliasRole.FROM, JOHN))));
        OpenedMessage opened = this.awaitMessage(bob, InboxMessageType.MAIL);
        assertEquals(alice.address(), opened.message().from());
        assertEquals("From elsewhere", opened.mail().text());
        assertTrue(opened.message().aliases().isEmpty());
    }

    @Test
    public void testBotsSpeakForAliases()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser bob = this.register("bob", this.remote);
        BotCreated created = owner.client().bots().create(botName("bridge"), "Bridge");
        PeerAddress address = created.bot().address();
        owner.client().bots().update(address, List.of(BotFeature.GROUPS, BotFeature.INBOX, BotFeature.ADMIN));
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());
        ChatAddress chat = owner.client().chats().create(uniqueName("bridge"), ChatSettings.group("Bridge", null)).chat();
        owner.client().chats().invite(chat, address, SpaceRole.ADMIN, List.of(SpacePermission.PIN));
        bot.chats().join(chat);

        assertError(StandardError.FORBIDDEN, () -> bot.chats().send(chat, ChatContent.text("As John").withAlias(JOHN), null));
        owner.client().bots().update(address, List.of(BotFeature.GROUPS, BotFeature.INBOX, BotFeature.ADMIN, BotFeature.ALIASES));
        ChatMessage sent = eventually(() -> bot.chats().send(chat, ChatContent.text("As John").withAlias(JOHN), null), Objects::nonNull, 20_000L);

        ChatMessageView seen = owner.client().chats().listHistory(chat, null, 20).stream().filter(view -> !view.isService() && Objects.equals(view.message().messageUuid(),
                sent.messageUuid())).findFirst().orElseThrow();
        assertEquals(address, seen.message().author());
        assertEquals(JOHN, seen.content().alias());

        bot.inbox().send(MailDraft.mail(List.of(bob.address()), "Bridged", "From John").withAliases(List.of(new MessageAlias(AliasRole.FROM, JOHN))));
        OpenedMessage mail = this.awaitMessage(bob, InboxMessageType.MAIL);
        assertEquals(address, mail.message().from());
        assertEquals(List.of(new MessageAlias(AliasRole.FROM, JOHN)), mail.message().aliases());
    }

    @Test
    public void testTrustedBotOpensAliasChats()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser carol = this.register("carol", this.home);
        TestUser dave = this.register("dave", this.remote);
        BotCreated created = owner.client().bots().create(botName("relay"), "Relay");
        PeerAddress address = created.bot().address();
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());

        for(TestUser user : List.of(carol, dave))
        {
            assertError(StandardError.FORBIDDEN, () -> bot.chats().startDirect(user.address(), JOHN));
            this.trust(user, bot, address);

            DirectChat john = bot.chats().startDirect(user.address(), JOHN);
            DirectChat jane = bot.chats().startDirect(user.address(), JANE);
            assertEquals(DirectChat.ACTIVE, john.state());
            assertEquals(DirectChat.ACTIVE, jane.state());
            assertNotEquals(john.chatUuid(), jane.chatUuid());
            assertEquals(john.chatUuid(), bot.chats().startDirect(user.address(), JOHN).chatUuid());
            assertEquals(john.chatUuid(), bot.chats().startDirect(user.address(), new Alias(JOHN.address(), "Johnny", JOHN.network())).chatUuid(),
                    "A new name is the same identity");
            bot.chats().sendDirect(john.chatUuid(), ChatContent.text("Hello from John").withAlias(JOHN), null);

            List<OpenedMessage> invitations = eventually(() ->
            {
                user.client().inbox().sync();
                return user.client().inbox().listEntries().stream().filter(entry -> entry.summary() != null && entry.summary().type() ==
                        InboxMessageType.CHAT_INVITE && address.equals(entry.summary().from())).map(entry -> user.client().inbox().open(entry)).toList();
            }, list -> list.size() >= 2);
            for(OpenedMessage invitation : invitations)
            {
                assertTrue(user.client().chats().isTrustedInvite(invitation));
                assertTrue(user.client().chats().answersItself(invitation));
                user.client().chats().answer(invitation, true);
            }

            DirectChatView view = eventually(() ->
            {
                user.client().chats().syncDirect();
                return user.client().chats().direct(john.chatUuid());
            }, current -> current != null && current.messages().stream().anyMatch(message -> message.content() != null &&
                    "Hello from John".equals(message.content().text())));
            assertEquals(JOHN, view.chat().alias());
            ChatMessageView hello = view.messages().stream().filter(message -> message.content() != null && "Hello from John".equals(
                    message.content().text())).findFirst().orElseThrow();
            assertEquals(address, hello.message().author());
            assertEquals(JOHN, hello.content().alias());
            assertEquals(2, user.client().chats().listDirectChatsWith(address).size());
        }
    }

    @Test
    public void testBotsApproachOnlyWhoWroteFirst()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser carol = this.register("carol", this.home);
        TestUser dave = this.register("dave", this.remote);
        BotCreated created = owner.client().bots().create(botName("polite"), "Polite");
        PeerAddress address = created.bot().address();
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());

        for(TestUser user : List.of(carol, dave))
        {
            assertError(StandardError.FORBIDDEN, () -> bot.chats().startDirect(user.address()));

            // The first mail hands the bot a grant that lets it write back, which is no trust
            user.client().inbox().send(MailDraft.mail(List.of(address), "Hi", "Write to me"));
            eventually(() ->
            {
                bot.inbox().sync();
                return bot.contacts().held(user.address());
            }, Objects::nonNull);
            assertFalse(bot.contacts().isTrustedBy(user.address()));
            assertError(StandardError.FORBIDDEN, () -> bot.chats().startDirect(user.address(), JOHN));

            DirectChat chat = bot.chats().startDirect(user.address());
            assertEquals(DirectChat.PENDING, chat.state());
            OpenedMessage invitation = this.awaitMessage(user, InboxMessageType.CHAT_INVITE);
            assertFalse(user.client().chats().isTrustedInvite(invitation));
            assertTrue(user.client().chats().invitationStatus(invitation).isOpen());

            user.client().contacts().revoke(address);
            assertFalse(user.client().chats().invitationStatus(invitation).isOpen(), "The grant is gone");
        }
    }

    @Test
    public void testUntrustedBotsAreRefused()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser carol = this.register("carol", this.home);
        TestUser dave = this.register("dave", this.remote);
        BotCreated created = owner.client().bots().create(botName("ghost"), "Ghost");
        PeerAddress address = created.bot().address();
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());

        for(TestUser user : List.of(carol, dave))
        {
            assertFalse(bot.contacts().isTrustedBy(user.address()));
            this.trust(user, bot, address);
            assertTrue(user.client().contacts().revoke(address));
            assertError(StandardError.FORBIDDEN, () -> bot.chats().startDirect(user.address(), JOHN));
            assertFalse(bot.contacts().isTrustedBy(user.address()));
        }

        this.trust(carol, bot, address);
        owner.client().bots().update(address, List.of(BotFeature.DIRECT_CHATS, BotFeature.INBOX));
        eventually(() ->
        {
            try
            {
                bot.chats().startDirect(carol.address(), JANE);
                return null;
            }
            catch(SocialboxException e)
            {
                return e.getError();
            }
        }, error -> error == StandardError.FORBIDDEN, 20_000L);
    }

    @Test
    public void testBotAdministratorPostsWithAlias()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser reader = this.register("reader", this.remote);
        BotCreated created = owner.client().bots().create(botName("news"), "News");
        PeerAddress address = created.bot().address();
        BoardAddress board = owner.client().boards().create(uniqueName("news"), BoardSettings.community("News", null)).board();
        try(SocialboxBot runtime = SocialboxBot.builder(created.key()).acceptSpaces(space -> false).build())
        {
            runtime.start();
            assertError(StandardError.FORBIDDEN, () -> runtime.postAs(board, null, "Plain", "Not an administrator"));
            assertError(StandardError.FORBIDDEN, () -> runtime.getClient().boards().resolve(board));
            assertError(StandardError.FORBIDDEN, () -> runtime.getClient().updates().poll(List.of(UpdateCursor.of(
                    board.toString(), null)), null, null));
            assertNotNull(reader.client().boards().resolve(board));

            owner.client().boards().invite(board, address, List.of(SpacePermission.POST));
            assertNotNull(runtime.getClient().boards().resolve(board));
            runtime.getClient().boards().join(board);
            runtime.getClient().updates().poll(List.of(UpdateCursor.of(board.toString(), null)), null, null);
            BoardItemView post = runtime.postAs(board, JOHN, "From John", "Bridged news");
            assertEquals(address, post.item().author());

            BoardItemView seen = reader.client().boards().getItems(board, List.of(post.item().itemUuid())).getFirst();
            assertEquals(JOHN, seen.content().alias());
            assertTrue(reader.client().boards().verify(seen));
        }
    }

    private void trust(TestUser user, SocialboxClient bot, PeerAddress address)
    {
        user.client().contacts().grant(address, List.of(TrustScope.CONTACT, TrustScope.CHATS), 0);
        eventually(() ->
        {
            List<MailboxEntry> ignored = bot.inbox().sync();
            return bot.contacts().held(user.address());
        }, grant -> grant != null && grant.has(TrustScope.CHATS));
        assertNotNull(bot.contacts().held(user.address()));
        assertTrue(bot.contacts().isTrustedBy(user.address()));
    }

    private static String botName(String prefix)
    {
        return uniqueName(prefix) + "bot";
    }
}
