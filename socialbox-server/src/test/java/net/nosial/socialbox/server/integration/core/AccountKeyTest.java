package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(FunctionSet.INBOX)
public class AccountKeyTest extends SocialboxTestCase
{
    @Test
    public void testNoKeyNoSignIn()
    {
        TestUser alice = this.register("alice", this.home);
        IdentityFile impostor = new IdentityFile(alice.address(), SigningKeyPair.generate(), System.currentTimeMillis());
        assertThrows(SocialboxException.class, () -> this.track(SocialboxClient.builder().identity(impostor).challengeHandler(challengeHandler(null,
                null)).connect()).getSelf());
    }

    @Test
    public void testRotation()
    {
        TestUser alice = this.register("alice", this.home);
        TestUser bob = this.register("bob", this.remote);
        bob.client().contacts().resolve(alice.address());
        IdentityFile old = alice.client().exportIdentity(alice.identity());

        IdentityFile rotated = alice.client().rotateAccountKey(alice.identity());
        assertEquals(rotated.accountKeyPair().publicKey(), alice.client().resolveOwnState().getAccountKey());

        assertThrows(SocialboxException.class, () -> this.track(SocialboxClient.builder().identity(old).challengeHandler(challengeHandler(null, null))
                .connect()).getSelf());
        SocialboxClient laptop = this.track(SocialboxClient.builder().identity(alice.client().exportIdentity(rotated))
                .challengeHandler(challengeHandler(null, null)).connect());
        assertTrue(laptop.getSessionState().authenticated());

        bob.client().contacts().resolve(alice.address());
        bob.client().inbox().send(MailDraft.mail(List.of(alice.address()), "After rotation", "Still works"));
        List<MailboxEntry> received = eventually(() -> alice.client().inbox().sync(), entries -> !entries.isEmpty());
        assertTrue(received.getFirst().verification().isVerified());
    }
}
