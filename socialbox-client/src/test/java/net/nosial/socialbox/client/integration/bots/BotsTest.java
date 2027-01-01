package net.nosial.socialbox.client.integration.bots;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.client.objects.BotUpdate;
import net.nosial.socialbox.client.objects.PeerAccess;
import net.nosial.socialbox.client.objects.SpaceAccess;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.enums.AccentColor;
import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.ChatCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.integration.support.ChatTestSupport;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.chats.DirectChatView;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.chats.ChatType;
import net.nosial.socialbox.enums.chats.ChatMessageType;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.ChatInvite;
import net.nosial.socialbox.objects.chats.ChatMessage;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.chats.DirectChatResult;
import net.nosial.socialbox.objects.chats.DirectEvent;
import net.nosial.socialbox.objects.inbox.MessageAlias;
import net.nosial.socialbox.enums.inbox.AliasRole;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;

import java.util.function.Consumer;
import java.util.concurrent.atomic.AtomicBoolean;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.objects.bots.BotRequirements;
import net.nosial.socialbox.client.classes.SocialboxBot;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.notifications.NotificationActionType;
import net.nosial.socialbox.enums.notifications.NotificationActionStyle;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.objects.boards.BoardSettings;
import net.nosial.socialbox.objects.chats.ChatSettings;

@Servers(value = {FunctionSet.INBOX, FunctionSet.CHATS}, home = {FunctionSet.BOARDS, FunctionSet.BOTS})
public class BotsTest extends ChatTestSupport
{
    private static final Alias JOHN = new Alias("john@telegram.org", "John", "telegram");

    @Test
    public void testForgedSealedAliasesAreDropped()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        DirectChat chat = alice.client().chats().startDirect(bob.address());
        bob.client().chats().acceptInvite(this.awaitMessage(bob, InboxMessageType.CHAT_INVITE));
        DirectChat active = eventually(() ->
        {
            alice.client().chats().syncDirect();
            return alice.client().chats().direct(chat.chatUuid()).chat();
        }, current -> DirectChat.ACTIVE.equals(current.state()));

        // Sealed past the client's own rules, straight to the relay
        ChatContent forgedContent = ChatContent.text("As John").withAlias(JOHN);
        ChatMessage forged = ChatMessage.create(ChatMessage.direct(chat.chatUuid()), alice.address(), ChatMessageType.MESSAGE, null, null, forgedContent,
                alice.client().getIdentityKeyPair());
        ChatEnvelope envelope = ChatCryptography.seal(active.current().key(), chat.chatUuid(), active.current().epoch(), new DirectEvent(forged,
                forgedContent));
        alice.client().call(StandardMethod.CHATS_SEND_DIRECT, Map.of("envelopes", List.of(envelope)), DirectChatResult[].class);
        alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("Plain"), null);

        DirectChatView view = eventually(() ->
        {
            bob.client().chats().syncDirect();
            return bob.client().chats().direct(chat.chatUuid());
        }, current -> current.messages().stream().anyMatch(message -> message.content() != null && "Plain".equals(message.content().text())));
        assertTrue(view.messages().stream().noneMatch(message -> message.content() != null && message.content().alias() != null));

        // An invitation to a "bridged" chat from someone who is no bot is void
        ChatInvite invite = new ChatInvite(ChatType.DIRECT, null, Uuids.generate(), ChatCryptography.generateKey(), 1, null, null, null, null,
                SpaceRole.MEMBER, null, alice.address(), JOHN, null);
        alice.client().inbox().send(new MailDraft(InboxMessageType.CHAT_INVITE, List.of(bob.address()), null, null, "Chat", null,
                Codec.toMap(invite), null, null, null, null, null));
        OpenedMessage forgedInvite = eventually(() ->
        {
            bob.client().inbox().sync();
            return bob.client().inbox().listEntries().stream().filter(entry -> entry.summary() != null && entry.summary().type() == InboxMessageType.CHAT_INVITE &&
                    alice.address().equals(entry.summary().from())).map(entry -> bob.client().inbox().open(entry)).filter(message ->
                    Objects.equals(invite.chatUuid(), bob.client().chats().readInvite(message) == null ? null : bob.client().chats().readInvite(message).chatUuid()))
                    .findFirst().orElse(null);
        }, Objects::nonNull);
        assertFalse(bob.client().chats().answersItself(forgedInvite));
        assertError(StandardError.FORBIDDEN, () -> bob.client().chats().acceptInvite(forgedInvite));
    }

    @Test
    public void testUpdates(@TempDir Path directory)
    {
        TestUser owner = this.register("owner", this.home);
        TestUser alice = this.register("alice", this.home);
        BotCreated created = owner.client().bots().create(uniqueName("Update") + "Bot", "Updates");
        owner.client().bots().update(created.bot().address(), List.of(BotFeature.INBOX, BotFeature.GROUPS, BotFeature.ADMIN));
        owner.client().bots().setRequirements(created.bot().address(), new BotRequirements(List.of(SpacePermission.PIN, SpacePermission.BAN), List.of("chats")));
        ChatAddress chat = alice.client().chats().create(uniqueName("updates"), ChatSettings.group("Updates", null)).chat();
        alice.client().chats().invite(chat, created.bot().address(), SpaceRole.ADMIN, List.of(SpacePermission.PIN));
        List<BotUpdate> updates = new CopyOnWriteArrayList<>();
        AtomicBoolean failed = new AtomicBoolean();
        Consumer<BotUpdate> handler = update ->
        {
            if(update.command() != null && failed.compareAndSet(false, true))
            {
                throw new IllegalStateException("Asked again");
            }

            updates.add(update);
        };

        ChatMessage command;
        try(SocialboxBot bot = SocialboxBot.builder(created.key()).history(directory).onUpdate(handler).build())
        {
            bot.start();
            // It accepts the invitation by itself
            SpaceAccess access = eventually(() -> bot.accessTo(chat), current -> current.role() == SpaceRole.ADMIN);
            assertEquals(List.of(SpacePermission.PIN), access.permissions());
            assertEquals(List.of(SpacePermission.BAN), access.missing());
            PeerAccess stranger = bot.accessTo(alice.address());
            assertNull(stranger.status());
            assertEquals(List.of("chats"), stranger.missing());
            bot.refresh();
            command = alice.client().chats().send(chat, ChatContent.text("/echo hi"), null);
            BotUpdate update = eventually(() -> updates.stream().filter(item -> BotUpdate.CHAT_MESSAGE.equals(item.type())).findFirst().orElse(null), Objects::nonNull);
            assertTrue(failed.get());
            assertEquals(chat, update.chat());
            assertEquals(new BotUpdate.Command("echo", "hi"), update.command());
            alice.client().chats().edit(chat, command.messageUuid(), ChatContent.text("Changed"));
            eventually(() -> updates, all -> all.stream().anyMatch(item -> BotUpdate.CHAT_EDITED.equals(item.type())));
        }

        alice.client().chats().send(chat, ChatContent.text("While it was gone"), null);
        alice.client().inbox().send(MailDraft.mail(List.of(created.bot().address()), "Hi", "Mail"));
        updates.clear();
        try(SocialboxBot bot = SocialboxBot.builder(created.key()).history(directory).onUpdate(handler).build())
        {
            bot.start();
            eventually(() -> updates, all -> all.stream().anyMatch(item -> BotUpdate.CHAT_MESSAGE.equals(item.type()) &&
                    "While it was gone".equals(item.message().content().text())));
            eventually(() -> updates, all -> all.stream().anyMatch(item -> item.mail() != null && "Hi".equals(item.mail().subject())));
        }
    }

    @Test
    public void testGroupMessages()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser alice = this.register("alice", this.home);
        BotCreated created = owner.client().bots().create(uniqueName("Group") + "Bot", "Groups");
        owner.client().bots().update(created.bot().address(), List.of(BotFeature.INBOX, BotFeature.GROUPS, BotFeature.ADMIN));
        ChatAddress chat = alice.client().chats().create(uniqueName("groups"), ChatSettings.group("Groups", null)).chat();
        alice.client().chats().invite(chat, created.bot().address(), SpaceRole.ADMIN, List.of(SpacePermission.PIN));
        List<String> heard = new CopyOnWriteArrayList<>();
        try(SocialboxBot bot = SocialboxBot.builder(created.key()).onChatMessage(message -> heard.add(message.text()))
                .onCommand("echo", command -> command.reply(command.arguments())).build())
        {
            bot.start();
            eventually(() -> bot.accessTo(chat), current -> current.role() == SpaceRole.ADMIN);
            bot.refresh();
            alice.client().chats().send(chat, ChatContent.text("Hello"), null);
            alice.client().chats().send(chat, ChatContent.text("/echo hi"), null);
            eventually(() -> heard, received -> received.contains("Hello"));
            eventually(() -> alice.client().chats().listHistory(chat, null, 10), messages -> messages.stream().anyMatch(message -> message.message() != null &&
                    created.bot().address().equals(message.message().author()) && "hi".equals(message.content().text())));
        }
    }

    @Test
    public void testBridgeSeesWhereToRelay()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser alice = this.register("alice", this.remote);
        BotCreated created = owner.client().bots().create(uniqueName("Relay") + "Bot", "Relay");
        List<List<MessageAlias>> received = new CopyOnWriteArrayList<>();
        try(SocialboxBot bot = SocialboxBot.builder(created.key()).onMail(mail -> received.add(mail.message().message().aliases())).build())
        {
            bot.start();
            alice.client().inbox().send(MailDraft.mail(List.of(created.bot().address()), "RE: Hi", "Hello John")
                    .withAliases(List.of(new MessageAlias(AliasRole.TO, JOHN), new MessageAlias(AliasRole.FROM, JOHN))));
            eventually(() -> received, list -> !list.isEmpty());
            assertEquals(List.of(new MessageAlias(AliasRole.TO, JOHN)), received.getFirst());
        }
    }

    @Test
    public void testEchoBot()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser alice = this.register("alice", this.remote);
        String name = uniqueName("Echo") + "Bot";
        BotCreated created = owner.client().bots().create(name, "Echo");
        List<String> mail = new CopyOnWriteArrayList<>();
        List<String> answers = new CopyOnWriteArrayList<>();

        try(SocialboxBot bot = SocialboxBot.builder(created.key())
                .onCommand("echo", command -> command.reply(command.arguments()))
                .onMail(message -> mail.add(message.text()))
                .onNotificationResponse(response ->
                {
                    answers.add(response.action());
                    response.reply("You chose " + response.action());
                })
                .build())
        {
            bot.start();

            alice.client().inbox().send(MailDraft.mail(List.of(created.bot().address()), "Hi", "/echo hello there"));
            MailboxEntry reply = eventually(() -> alice.client().inbox().sync().stream()
                    .filter(entry -> entry.summary() != null && created.bot().address().equals(entry.summary().from())).findFirst().orElse(null),
                    entry -> entry != null);
            assertEquals("hello there", alice.client().inbox().open(reply).mail().text());

            alice.client().inbox().send(MailDraft.mail(List.of(created.bot().address()), "Other", "/echo:otherbot@coffee.com nope"));
            alice.client().inbox().send(MailDraft.mail(List.of(created.bot().address()), "Note", "Just saying"));
            eventually(() -> mail, received -> received.contains("Just saying"));
            assertTrue(mail.stream().noneMatch(text -> text.contains("nope")));

            DirectChat chat = alice.client().chats().startDirect(created.bot().address());
            eventually(() ->
            {
                alice.client().chats().syncDirect();
                return alice.client().chats().direct(chat.chatUuid()).chat().state();
            }, DirectChat.ACTIVE::equals);
            alice.client().chats().sendDirect(chat.chatUuid(), ChatContent.text("/ECHO direct"), null);
            ChatMessageView answer = eventually(() ->
            {
                alice.client().chats().syncDirect();
                return alice.client().chats().direct(chat.chatUuid()).messages().stream()
                        .filter(message -> created.bot().address().equals(message.message().author())).findFirst().orElse(null);
            }, message -> message != null);
            assertEquals("direct", answer.content().text());

            UUID thread = UUID.randomUUID();
            bot.notify(alice.address(), new NotificationContent("bot.question", "Subscribe?", "Daily news", 1, null, true,
                    List.of(new NotificationAction("yes", "Yes", NotificationActionStyle.PRIMARY, NotificationActionType.RESPOND, null))), thread);
            NotificationEntry asked = eventually(() ->
            {
                alice.client().notifications().sync();
                return alice.client().notifications().listEntries().stream().filter(entry -> created.bot().address().equals(entry.sender()))
                        .findFirst().orElse(null);
            }, entry -> entry != null);
            assertTrue(asked.isVerified());
            alice.client().notifications().act(asked, asked.content().getAction("yes"));
            eventually(() -> answers, received -> received.contains("yes"));
            eventually(() ->
            {
                alice.client().inbox().sync();
                return alice.client().inbox().listEntries().stream().filter(entry -> entry.summary() != null &&
                        created.bot().address().equals(entry.summary().from()) && entry.summary().type() == InboxMessageType.MAIL)
                        .filter(entry -> "You chose yes".equals(alice.client().inbox().open(entry).mail().text())).findFirst().orElse(null);
            }, entry -> entry != null);
        }
    }

    @Test
    public void testButtons()
    {
        TestUser owner = this.register("owner", this.home);
        TestUser alice = this.register("alice", this.remote);
        TestUser carol = this.register("carol", this.home);
        String name = uniqueName("Menu") + "Bot";
        BotCreated created = owner.client().bots().create(name, "Menu");
        PeerAddress address = created.bot().address();
        List<String> presses = new CopyOnWriteArrayList<>();

        try(SocialboxBot bot = SocialboxBot.builder(created.key())
                .onButtonPress(press ->
                {
                    presses.add(press.presser().username() + ":" + press.action());
                    press.edit("You chose <b>" + Markup.escape(press.action()) + "</b>");
                })
                .build())
        {
            bot.start();
            DirectChat chat = alice.client().chats().startDirect(address);
            eventually(() ->
            {
                alice.client().chats().syncDirect();
                return alice.client().chats().direct(chat.chatUuid()).chat().state();
            }, DirectChat.ACTIVE::equals);

            String keyboard = "Pick one<p>" + Markup.button("yes", AccentColor.GREEN, "<b>Yes</b>") + " " + Markup.button("no", AccentColor.RED, "No") + "</p>";
            ChatMessage sent = bot.getClient().chats().sendDirect(chat.chatUuid(), new ChatContent(keyboard, null, null, null, null, null, 0, null), null);
            ChatMessageView shown = eventually(() ->
            {
                alice.client().chats().syncDirect();
                return alice.client().chats().direct(chat.chatUuid()).messages().stream()
                        .filter(message -> message.message().messageUuid().equals(sent.messageUuid())).findFirst().orElse(null);
            }, message -> message != null);
            List<Markup.Node> body = shown.content().body(shown.message().author());
            assertTrue(body.stream().anyMatch(node -> node instanceof Markup.Element paragraph && paragraph.children().stream()
                    .anyMatch(child -> child instanceof Markup.Element button && button.name().equals("button") && "yes".equals(button.attribute("action")))));
            assertTrue(Markup.render(keyboard, TextFormat.RICH, null, alice.address()).stream()
                    .noneMatch(node -> node instanceof Markup.Element paragraph && paragraph.children().stream()
                            .anyMatch(child -> child instanceof Markup.Element button && button.name().equals("button"))));

            byte[] shownHash = shown.message().contentSha256();
            assertTrue(carol.client().bots().press(address, "no", sent.messageUuid(), chat.chatUuid(), null, shownHash));
            assertTrue(alice.client().bots().press(address, "no", sent.messageUuid(), chat.chatUuid(), null, new byte[32]));

            assertTrue(alice.client().bots().press(address, "yes", sent.messageUuid(), chat.chatUuid(), null, shownHash));
            eventually(() ->
            {
                alice.client().chats().syncDirect();
                return alice.client().chats().direct(chat.chatUuid()).messages().stream()
                        .filter(message -> message.message().messageUuid().equals(sent.messageUuid())).findFirst()
                        .map(message -> message.content().text()).orElse("");
            }, "You chose <b>yes</b>"::equals);
            assertEquals(List.of(alice.address().username() + ":yes"), presses);

            assertThrows(IllegalArgumentException.class, () -> alice.client().bots().press(alice.address(), "yes", sent.messageUuid(), null, null, null));
            assertThrows(SocialboxException.class, () -> alice.client().bots().press(address, "yes", sent.messageUuid(), chat.chatUuid(), "#lounge@coffee.com", shownHash));
            assertThrows(SocialboxException.class, () -> alice.client().bots().press(new PeerAddress("nonebot", address.domain()), "yes", sent.messageUuid(), null, null, null));

            assertTrue(alice.client().bots().press(PeerAddress.host(address.domain()), "menu", sent.messageUuid(), null, null, null));
        }
    }

    @Test
    public void testBotClientCreatesNoSpaces()
    {
        TestUser owner = this.register("owner", this.home);
        BotCreated created = owner.client().bots().create(uniqueName("maker") + "bot", null);
        owner.client().bots().update(created.bot().address(), List.of(BotFeature.GROUPS, BotFeature.BOARDS));
        SocialboxClient bot = this.track(SocialboxClient.builder().bot(created.key()).connect());

        assertError(StandardError.FORBIDDEN, () -> bot.chats().createPrivate(this.home, ChatSettings.group("Bots", null)));
        assertError(StandardError.FORBIDDEN, () -> bot.boards().createPrivate(this.home, BoardSettings.community("Bots", null)));
        assertError(StandardError.FORBIDDEN, () -> bot.chats().create(uniqueName("botgroup"), ChatSettings.group("Bots", null)));
        assertError(StandardError.FORBIDDEN, () -> bot.boards().create(uniqueName("botboard"), BoardSettings.community("Bots", null)));
    }
}
