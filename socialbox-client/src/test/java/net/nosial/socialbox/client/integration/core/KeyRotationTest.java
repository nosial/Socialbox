package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.SessionFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import net.nosial.socialbox.client.objects.IdentityFile;

public class KeyRotationTest extends SocialboxTestCase
{
    private static final String NOTES = "test.notes";

    @Test
    public void testRevokeWithOfflineSession()
    {
        TestUser user = this.register("rotate", this.home);
        SocialboxClient a = user.client();
        SocialboxClient b = this.signIn(user.identity());
        SocialboxClient c = this.signIn(user.identity());
        TypedKey cKey = c.getIdentityKeyPair().publicKey();

        // Include the new sessions in a generation of their own
        a.rotateRootSecret(List.of());
        AccountState state = a.resolveOwnState();
        assertEquals(2, state.getCurrentGeneration().number());
        assertTrue(state.getCurrentGeneration().includes(b.getIdentityKeyPair().publicKey()));
        assertTrue(state.getCurrentGeneration().includes(cKey));

        a.sync().put(NOTES, "before", "old".getBytes(StandardCharsets.UTF_8));

        // B goes offline without keeping its root secrets
        SessionFile offline = b.exportSession(false);
        b.close();

        long cursor = a.sync().list(0, null).cursor();
        a.revokeSession(user.identity(), cKey);
        assertTrue(a.sync().list(cursor, null).items().isEmpty(), "A rotation never rewrites the store");

        state = a.resolveOwnState();
        assertEquals(3, state.getCurrentGeneration().number());
        assertFalse(state.getCurrentGeneration().includes(cKey));
        a.sync().put(NOTES, "after", "new".getBytes(StandardCharsets.UTF_8));
        assertEquals(3, a.sync().list(cursor, null).items().getFirst().generation());

        // B returns and catches up with one box
        SocialboxClient returned = this.track(SocialboxClient.restore(offline, null));
        assertEquals("old", new String(returned.sync().get(NOTES, "before"), StandardCharsets.UTF_8));
        assertEquals("new", new String(returned.sync().get(NOTES, "after"), StandardCharsets.UTF_8));
        assertEquals(3, returned.requireKeyRing().getGeneration());

        // C lost its channels and cannot come back
        SocialboxException cutOff = assertThrows(SocialboxException.class, c::ping);
        assertTrue(cutOff.getError() == StandardError.SESSION_EXPIRED || cutOff.getError() == StandardError.SESSION_NOT_FOUND);
    }

    @Test
    public void testSessionRotationAndExclusion()
    {
        TestUser user = this.register("exclude", this.remote);
        SocialboxClient a = user.client();
        SessionIdentity phoneKeys = SessionIdentity.generate(user.address());
        SessionIdentity tabletKeys = SessionIdentity.generate(user.address());
        a.settings().appendAccountLog(List.of(user.identity().addSession(a.resolveOwnState(), phoneKeys)));
        a.settings().appendAccountLog(List.of(user.identity().addSession(a.resolveOwnState(), tabletKeys)));
        a.rotateRootSecret(List.of());

        // Devices that never held the identity file
        SocialboxClient phone = this.track(SocialboxClient.builder().session(phoneKeys).connect());
        SocialboxClient tablet = this.track(SocialboxClient.builder().session(tabletKeys).connect());
        phone.sync().put(NOTES, "shared", new byte[]{1});
        tablet.requireKeyRing();

        // The phone excludes the tablet, signing the generation with its own session key
        phone.rotateRootSecret(List.of(tabletKeys.signingKeyPair().publicKey()));
        assertEquals(phoneKeys.signingKeyPair().publicKey(), a.resolveOwnState().getCurrentGeneration().signer());
        assertEquals(new String(new byte[]{1}), new String(a.sync().get(NOTES, "shared")));

        assertVerification(VerificationException.Reason.SESSION_EXCLUDED, tablet::requireKeyRing);
    }

    @Test
    public void testExportedKeySignsIn()
    {
        TestUser alice = this.register("alice", this.home);
        IdentityFile exported = IdentityFile.fromBytes(alice.client().exportIdentity(alice.identity()).export("passphrase"), "passphrase");
        assertFalse(exported.hostKeys().isEmpty());
        assertTrue(exported.logHead().seq() >= 0);

        SocialboxClient laptop = this.track(SocialboxClient.builder().identity(exported).challengeHandler(challengeHandler(null, null)).connect());
        assertTrue(laptop.getSessionState().authenticated());
        assertEquals(alice.address(), laptop.getSelf().address());
    }

    @Test
    public void testInvalidRevocations()
    {
        TestUser user = this.register("badrevoke", this.home);
        TestUser other = this.register("other", this.home);
        IdentityFile forger = IdentityFile.generate(user.address());
        assertVerification(VerificationException.Reason.LOG_INVALID, () -> user.client().settings().revokeSession(forger,
                user.client().getSessionIdentity().signingKeyPair().publicKey()));
        assertVerification(VerificationException.Reason.LOG_INVALID, () -> user.client().settings().revokeSession(user.identity(),
                other.client().getSessionIdentity().signingKeyPair().publicKey()));
        assertTrue(user.client().ping());
        assertTrue(other.client().ping());
    }
}
