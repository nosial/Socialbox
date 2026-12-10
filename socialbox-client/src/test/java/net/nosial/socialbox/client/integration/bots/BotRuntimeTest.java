package net.nosial.socialbox.client.integration.bots;

import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.client.classes.SocialboxBot;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.notifications.NotificationEntry;
import net.nosial.socialbox.enums.notifications.NotificationActionType;
import net.nosial.socialbox.enums.notifications.NotificationActionStyle;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatMessageView;
import net.nosial.socialbox.objects.chats.DirectChat;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BotRuntimeTest extends SocialboxTestCase
{
    @Test
    public void testEchoBot()
    {
        TestUser owner = this.register("owner", TestServers.COFFEE);
        TestUser alice = this.register("alice", TestServers.TEAPOT);
        String name = "Echo" + Long.toString(System.nanoTime() % 1_000_000_000L, 36) + "Bot";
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
}
