package net.nosial.socialbox.client.integration.bots;

import static org.junit.jupiter.api.Assertions.assertThrows;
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
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.client.classes.SocialboxBot;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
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

            // A command by mail is answered in the same thread
            alice.client().inbox().send(MailDraft.mail(List.of(created.bot().address()), "Hi", "/echo hello there"));
            MailboxEntry reply = eventually(() -> alice.client().inbox().sync().stream()
                    .filter(entry -> entry.summary() != null && created.bot().address().equals(entry.summary().from())).findFirst().orElse(null),
                    entry -> entry != null);
            assertEquals("hello there", alice.client().inbox().open(reply).mail().text());

            // Other mail reaches the mail handler; a command for another bot is not this bot's
            alice.client().inbox().send(MailDraft.mail(List.of(created.bot().address()), "Other", "/echo:otherbot@coffee.com nope"));
            alice.client().inbox().send(MailDraft.mail(List.of(created.bot().address()), "Note", "Just saying"));
            eventually(() -> mail, received -> received.contains("Just saying"));
            assertTrue(mail.stream().noneMatch(text -> text.contains("nope")));

            // The bot accepts a direct chat and answers commands in it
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

            // The bot asks through a notification; alice's answer reaches its response handler, which replies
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
