package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.classes.cryptography.ContentSignature;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.SignatureStatus;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RemotePeerTest extends SocialboxTestCase
{
    @Test
    public void testSignInToForeignServer()
    {
        for(String home : TestServers.ALL)
        {
            TestUser john = this.register("john", home);
            for(String foreign : TestServers.ALL)
            {
                if(foreign.equals(home))
                {
                    continue;
                }

                SocialboxClient remote = this.track(SocialboxClient.builder().session(john.client().getSessionIdentity()).server(foreign).connect());
                assertEquals(john.address(), remote.getSessionInfo().address());
                assertTrue(remote.getSessionInfo().flags().isEmpty());
                assertTrue(remote.getSessionInfo().authenticated());
                assertEquals(john.address(), remote.getSelf().address());
                assertEquals(foreign, remote.getServer().information().domain());

                TestUser alice = this.register("alice", foreign);
                assertEquals(alice.address(), remote.resolvePeer(alice.address()).address());
                assertError(StandardError.METHOD_NOT_ALLOWED, () -> remote.settings().listInformationFields());
            }
        }
    }

    @Test
    public void testVerifiableSignatures()
    {
        TestUser john = this.register("john", TestServers.COFFEE);
        TestUser observer = this.register("observer", TestServers.TEAPOT);
        SessionIdentity session = john.client().getSessionIdentity();
        TypedKey key = session.signingKeyPair().publicKey();

        byte[] post = "Hello from john@coffee.com".getBytes(StandardCharsets.UTF_8);
        long time = System.currentTimeMillis();
        byte[] signature = ContentSignature.sign(john.address(), session.signingKeyPair(), post, time);

        assertEquals(SignatureStatus.VERIFIED, observer.client().verifySignature(john.address(), key, signature,
                Cryptography.hash(post), time).status());
        assertEquals(SignatureStatus.INVALID, observer.client().verifySignature(john.address(), key, signature,
                Cryptography.hash("Tampered".getBytes(StandardCharsets.UTF_8)), time).status());
        assertEquals(SignatureStatus.INVALID, observer.client().verifySignature(john.address(), key, signature,
                Cryptography.hash(post), time + 1).status());

        SocialboxClient laptop = this.signIn(john.identity());
        laptop.settings().revokeSession(john.identity(), key, true);
        assertEquals(SignatureStatus.REVOKED, observer.client().verifySignature(john.address(), key, signature,
                Cryptography.hash(post), time).status());
    }

    @Test
    public void testHomeServerAndLogVouchForSessions()
    {
        TestUser john = this.register("john", TestServers.COFFEE);

        SessionIdentity unlisted = SessionIdentity.generate(john.address());
        assertRefused(StandardError.STANDING_INVALID, () -> this.track(SocialboxClient.builder().session(unlisted).server(TestServers.TEAPOT).connect()));

        SessionIdentity phone = SessionIdentity.generate(john.address());
        john.client().settings().appendAccountLog(List.of(john.identity().addSession(john.client().resolveAccountState(john.address()), phone)));
        assertTrue(this.track(SocialboxClient.builder().session(phone).server(TestServers.TEAPOT).connect()).ping());

        john.client().settings().revokeSession(john.identity(), phone.signingKeyPair().publicKey());
        assertRefused(StandardError.SESSION_NOT_ACTIVE, () -> this.track(SocialboxClient.builder().session(phone).server(TestServers.TEAPOT).connect()));

        IdentityFile stranger = IdentityFile.generate(randomAddress("stranger", TestServers.COFFEE));
        assertRefused(StandardError.STANDING_INVALID, () -> this.track(SocialboxClient.builder().identity(stranger).server(TestServers.TEAPOT).connect()));

        IdentityFile mallory = IdentityFile.generate(randomAddress("mallory", TestServers.MALLORY));
        assertRefused(StandardError.RESOLUTION_FAILED, () -> this.track(SocialboxClient.builder().identity(mallory).server(TestServers.TEAPOT).connect()));
    }
}
