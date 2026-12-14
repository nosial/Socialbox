package net.nosial.socialbox.server.integration.chats;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.ChatTestSupport;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatChanges;
import net.nosial.socialbox.objects.chats.ChatContent;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.updates.UpdatePage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class RosterPushTest extends ChatTestSupport
{
;

    @Test
    public void testJoinedChatsArePushedWithoutSubscribing() throws Exception
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.TEAPOT);
        ChatAddress chat = alice.client().chats().create(uniqueName("auto"), ChatSettings.group("Auto", null)).chat();
        bob.client().chats().join(chat);
        SocialboxClient remote = bob.client().forDomain(TestServers.COFFEE);
        List<UpdatePage> pushed = new CopyOnWriteArrayList<>();
        remote.addUpdateListener(pushed::add);

        dropConnection(remote);
        assertTrue(remote.reconnect());
        bob.client().chats().resolve(chat);
        alice.client().chats().send(chat, ChatContent.text("Pushed by itself"), null);
        eventually(() -> pushed, pages -> pages.stream().anyMatch(page -> chat.toString().equals(page.stream()) && !page.items().isEmpty() &&
                Codec.convert(page.items().getFirst(), ChatChanges.class).messages().stream().anyMatch(message -> message.content() != null &&
                        "Pushed by itself".equals(message.content().text()))));
    }
}
