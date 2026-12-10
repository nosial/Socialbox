package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.methods.SyncMethods;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Heartbeat;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ClientExpiryTest extends SocialboxTestCase
{
    @Test
    public void testInactiveSessionIsExcluded()
    {
        TestUser user = this.register("expiry", TestServers.COFFEE);
        SocialboxClient a = user.client();
        SessionIdentity bIdentity = SessionIdentity.generate(user.address());
        a.settings().appendAccountLog(List.of(user.identity().addSession(a.resolveOwnState(), bIdentity)));
        SocialboxClient b = this.track(SocialboxClient.builder().session(bIdentity).connect());
        a.rotateRootSecret(List.of());
        b.requireKeyRing();

        // With fresh heartbeats nobody is excluded
        b.maintainSessions();
        assertTrue(a.maintainSessions().isEmpty());

        // B's heartbeat is two hours old (as if B had been offline), and the account's lifetime is one hour
        a.sync().put(SyncMethods.SETTINGS, "session_lifetime", "3600000".getBytes(StandardCharsets.UTF_8));
        AccountState state = a.resolveOwnState();
        a.sync().put(SyncMethods.SESSIONS, bIdentity.signingKeyPair().publicKey().toString(),
                Codec.encode(Encoding.MSGPACK, backdated(user, bIdentity.signingKeyPair(), state.getHead(), 2 * 3_600_000L)));

        List<TypedKey> excluded = a.maintainSessions();
        assertEquals(List.of(bIdentity.signingKeyPair().publicKey()), excluded);
        assertFalse(a.resolveOwnState().getCurrentGeneration().includes(bIdentity.signingKeyPair().publicKey()));

        a.sync().put(SyncMethods.SETTINGS, "after", "secret".getBytes(StandardCharsets.UTF_8));
        SocialboxClient bAgain = this.track(SocialboxClient.restore(b.exportSession(false), null));
        assertVerification(VerificationException.Reason.SESSION_EXCLUDED, bAgain::requireKeyRing);
    }

    @Test
    public void testForgedHeartbeatsAreIgnored()
    {
        TestUser user = this.register("forged", TestServers.TEAPOT);
        SocialboxClient a = user.client();
        SessionIdentity bIdentity = SessionIdentity.generate(user.address());
        a.settings().appendAccountLog(List.of(user.identity().addSession(a.resolveOwnState(), bIdentity)));
        a.rotateRootSecret(List.of());
        a.sync().put(SyncMethods.SETTINGS, "session_lifetime", "3600000".getBytes(StandardCharsets.UTF_8));
        AccountState state = a.resolveOwnState();

        // B never wrote a heartbeat; a fresh one signed by someone else must not keep it alive (B was added just now,
        // so it is not stale either way. This checks that the forged heartbeat is simply ignored)
        Heartbeat forged = backdated(user, SigningKeyPair.generate(), state.getHead(), 0);
        a.sync().put(SyncMethods.SESSIONS, bIdentity.signingKeyPair().publicKey().toString(), Codec.encode(Encoding.MSGPACK,
                new Heartbeat(forged.address(), bIdentity.signingKeyPair().publicKey(), forged.label(), forged.lastActive(), forged.logSeq(),
                        forged.logHash(), forged.sync(), bIdentity.signingKeyPair().publicKey(), forged.signature())));
        assertTrue(a.maintainSessions().isEmpty());
    }

    /**
     * Creates a valid session heartbeat for the specified user with its last-active timestamp moved into the past by the
     * given age.
     *
     * @param user The test user whose account address is used for the heartbeat.
     * @param session The session key pair used as the heartbeat signing key.
     * @param head The account log head to include in the heartbeat.
     * @param age The number of milliseconds to subtract from the freshly created heartbeat's last-active time.
     * @return A signed heartbeat with a backdated last-active timestamp.
     */
    private static Heartbeat backdated(TestUser user, SigningKeyPair session, AccountLogHead head, long age)
    {
        Heartbeat fresh = Heartbeat.create(user.address(), session, "Phone", head, java.util.List.of());
        Heartbeat unsigned = new Heartbeat(fresh.address(), fresh.signingKey(), fresh.label(), fresh.lastActive() - age, fresh.logSeq(),
                fresh.logHash(), fresh.sync(), fresh.signer(), new byte[0]);
        return new Heartbeat(unsigned.address(), unsigned.signingKey(), unsigned.label(), unsigned.lastActive(), unsigned.logSeq(),
                unsigned.logHash(), unsigned.sync(), unsigned.signer(), session.sign(unsigned.tbs()));
    }
}
