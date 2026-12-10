package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.client.classes.stores.MemoryHostKeyStore;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

public class ClientOptionsTest extends SocialboxTestCase
{
    @Test
    public void testInboxWindow()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        TestUser bob = this.register("bob", TestServers.COFFEE);
        for(int i = 0; i < 5; i++)
        {
            alice.client().inbox().send(MailDraft.mail(List.of(bob.address()), "Mail " + i, "Text " + i));
        }

        eventually(() ->
        {
            bob.client().inbox().sync();
            return bob.client().inbox().listEntries();
        }, entries -> entries.size() == 5);

        SocialboxClient windowed = this.track(SocialboxClient.builder().identity(bob.identity()).inboxWindow(3).timeout(Duration.ofSeconds(10))
                .connect());
        assertEquals(10_000L, windowed.getTimeout());
        windowed.inbox().sync();
        List<String> subjects = windowed.inbox().listEntries().stream().map(entry -> entry.summary().subject()).toList();
        assertEquals(List.of("Mail 4", "Mail 3", "Mail 2"), subjects);
    }

    @Test
    public void testOwnHostKeyStore()
    {
        IdentityFile identity = IdentityFile.generate(randomAddress("carol", TestServers.TEAPOT));
        MemoryHostKeyStore own = new MemoryHostKeyStore();
        ServerResolver shared = ServerResolver.getDefault();
        shared.getHostKeyStore().setPinnedKeys(TestServers.TEAPOT, List.of());
        this.track(SocialboxClient.builder().identity(identity).hostKeyStore(own).challengeHandler(challengeHandler(null, null)).connect());
        assertFalse(own.getPinnedKeys(TestServers.TEAPOT).isEmpty());
        assertEquals(List.of(), shared.getHostKeyStore().getPinnedKeys(TestServers.TEAPOT));
    }
}
