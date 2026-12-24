package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.classes.ServerResolver;
import net.nosial.socialbox.client.classes.stores.MemoryHostKeyStore;
import net.nosial.socialbox.client.integration.support.Servers;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.RecoveryCode;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.enums.FunctionSet;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@Servers(home = FunctionSet.INBOX)
public class ClientOptionsTest extends SocialboxTestCase
{
    @Test
    public void testInboxWindow()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.home);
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
        IdentityFile identity = IdentityFile.generate(randomAddress("carol", this.remote));
        MemoryHostKeyStore own = new MemoryHostKeyStore();
        TestServers.invitationCode(this.remote);
        ServerResolver shared = ServerResolver.getDefault();
        shared.getHostKeyStore().setPinnedKeys(this.remote, List.of());
        this.track(SocialboxClient.builder().identity(identity).recoveryKey(RecoveryCode.generate().publicKey()).hostKeyStore(own).challengeHandler(registrationHandler(this.remote)).connect());
        assertFalse(own.getPinnedKeys(this.remote).isEmpty());
        assertEquals(List.of(), shared.getHostKeyStore().getPinnedKeys(this.remote));
    }
}
