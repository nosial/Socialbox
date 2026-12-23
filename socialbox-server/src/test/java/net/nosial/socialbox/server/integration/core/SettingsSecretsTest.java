package net.nosial.socialbox.server.integration.core;

import java.util.Map;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.contacts.ContactLink;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SettingsSecretsTest extends SocialboxTestCase
{
    @Test
    public void testOtpLifecycle()
    {
        TestUser user = this.register("otp", this.home);
        String uri = user.client().settings().setOtp(null);
        byte[] secret = otpSecret(uri);
        assertError(StandardError.CONFLICT, () -> user.client().settings().setOtp(null));
        assertTrue(this.signIn(user.identity(), null, secret).getSessionInfo().authenticated());

        String next = Totp.generate(secret, System.currentTimeMillis() / 1000L + Totp.PERIOD);
        String wrong = next.equals("000000") ? "111111" : "000000";
        assertError(StandardError.INCORRECT_ANSWER, () -> user.client().settings().deleteOtp(Totp.generate(secret, System.currentTimeMillis() / 1000L - Totp.PERIOD), null));
        assertError(StandardError.INCORRECT_ANSWER, () -> user.client().settings().deleteOtp(wrong, null));
        assertError(StandardError.INCORRECT_ANSWER, () -> user.client().settings().deleteOtp(Totp.generate(Totp.generateSecret()), null));
        assertTrue(user.client().settings().deleteOtp(next, null));
        assertError(StandardError.NOT_FOUND, () -> user.client().settings().deleteOtp(next, null));
        assertTrue(this.signIn(user.identity()).getSessionInfo().authenticated());

        byte[] renewed = otpSecret(user.client().settings().setOtp(null));
        assertFalse(Arrays.equals(secret, renewed), "the secret was reused");
    }

    @Test
    public void testOtpNeedsThePassword()
    {
        TestUser user = this.register("both", this.remote);
        assertTrue(user.client().settings().setPassword("correct horse"));
        assertThrowsClean(() -> user.client().settings().setOtp(null));
        assertThrowsClean(() -> user.client().settings().setOtp("wrong horse"));
        byte[] secret = otpSecret(user.client().settings().setOtp("correct horse"));

        assertThrowsClean(() -> user.client().settings().deleteOtp(Totp.generate(secret), "wrong horse"));
        assertTrue(user.client().settings().deleteOtp(Totp.generate(secret), "correct horse"));
        assertTrue(this.signIn(user.identity(), "correct horse", null).getSessionInfo().authenticated());
    }

    @Test
    public void testReachKeys()
    {
        TestUser bob = this.registerHidden("bob", this.third);
        TestUser carol = this.register("carol", this.fourth);
        for(byte[] key : List.of(new byte[0], new byte[5], new byte[31], new byte[33], new byte[4096]))
        {
            assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> bob.client().call(StandardMethod.SETTINGS_SET_REACH, Map.of("key", key), Boolean.class));
        }

        assertFalse(bob.client().settings().getReach().discoverable());
        bob.client().settings().setDiscoverable(true);
        assertTrue(bob.client().settings().getReach().discoverable());
        bob.client().settings().setDiscoverable(false);
        assertFalse(bob.client().settings().getReach().discoverable());

        ContactLink link = bob.client().contacts().createLink();
        assertEquals(bob.address(), carol.client().resolvePeer(bob.address(), link.pass()).address());
        byte[] before = bob.client().settings().getReach().key();
        assertTrue(bob.client().settings().setReachKey(null));
        assertNotEquals(Arrays.toString(before), Arrays.toString(bob.client().settings().getReach().key()));
        assertError(StandardError.PEER_NOT_FOUND, () -> carol.client().resolvePeer(bob.address(), link.pass()));
    }

    @Test
    public void testOnlyTheAccountChangesSecrets()
    {
        TestUser user = this.register("owner", this.home);
        SocialboxClient visitor = this.register("visitor", this.remote).client().forDomain(this.home);
        SocialboxClient anonymous = this.anonymous(this.home, TransportType.TCP);
        for(SocialboxClient caller : List.of(visitor, anonymous))
        {
            assertThrowsClean(() -> caller.settings().setPassword("intruder password"));
            assertThrowsClean(() -> caller.settings().setOtp(null));
            assertThrowsClean(() -> caller.settings().getReach());
            assertThrowsClean(() -> caller.settings().setDiscoverable(false));
            assertThrowsClean(() -> caller.settings().setReachKey(null));
        }

        assertTrue(user.client().settings().getReach().discoverable());
        assertTrue(user.client().settings().setPassword("owner password"));
    }

    private SocialboxClient signIn(IdentityFile identity, String password, byte[] otp)
    {
        return this.track(SocialboxClient.builder().identity(identity).challengeHandler(challengeHandler(password, otp)).connect());
    }

    private static void assertThrowsClean(Executable call)
    {
        SocialboxException e = assertThrows(SocialboxException.class, call);
        assertFalse(Set.of(StandardError.INTERNAL_SERVER_ERROR, StandardError.SERVER_ERROR, StandardError.UNKNOWN).contains(e.getError()), e.getMessage());
    }
}
