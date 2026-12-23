package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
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
        TestUser user = this.register("expiry", this.home);
        SocialboxClient a = user.client();
        SessionIdentity bIdentity = SessionIdentity.generate(user.address());
        a.settings().appendAccountLog(List.of(user.identity().addSession(a.resolveOwnState(), bIdentity)));
        SocialboxClient b = this.track(SocialboxClient.builder().session(bIdentity).connect());
        a.rotateRootSecret(List.of());
        b.requireKeyRing();

        b.maintainSessions();
        assertTrue(a.maintainSessions().isEmpty());

        a.sync().put(SyncMethods.SETTINGS, "session_lifetime", "259200000".getBytes(StandardCharsets.UTF_8));
        AccountState state = a.resolveOwnState();
        a.sync().put(SyncMethods.SESSIONS, bIdentity.signingKeyPair().publicKey().toString(),
                Codec.encode(Encoding.MSGPACK, backdated(user, bIdentity.signingKeyPair(), state.getHead(), 4 * 86_400_000L)));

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
        TestUser user = this.register("forged", this.remote);
        SocialboxClient a = user.client();
        SessionIdentity bIdentity = SessionIdentity.generate(user.address());
        a.settings().appendAccountLog(List.of(user.identity().addSession(a.resolveOwnState(), bIdentity)));
        a.rotateRootSecret(List.of());
        a.sync().put(SyncMethods.SETTINGS, "session_lifetime", "259200000".getBytes(StandardCharsets.UTF_8));
        AccountState state = a.resolveOwnState();

        Heartbeat forged = backdated(user, SigningKeyPair.generate(), state.getHead(), 0);
        a.sync().put(SyncMethods.SESSIONS, bIdentity.signingKeyPair().publicKey().toString(), Codec.encode(Encoding.MSGPACK,
                new Heartbeat(forged.address(), bIdentity.signingKeyPair().publicKey(), forged.label(), forged.lastActive(), forged.logSeq(),
                        forged.logHash(), forged.sync(), null, false, bIdentity.signingKeyPair().publicKey(), forged.signature())));
        assertTrue(a.maintainSessions().isEmpty());
    }

    private static Heartbeat backdated(TestUser user, SigningKeyPair session, AccountLogHead head, long age)
    {
        Heartbeat fresh = Heartbeat.create(user.address(), session, "Phone", head, java.util.List.of(), null, false);
        Heartbeat unsigned = new Heartbeat(fresh.address(), fresh.signingKey(), fresh.label(), fresh.lastActive() - age, fresh.logSeq(),
                fresh.logHash(), fresh.sync(), null, false, fresh.signer(), new byte[0]);
        return new Heartbeat(unsigned.address(), unsigned.signingKey(), unsigned.label(), unsigned.lastActive(), unsigned.logSeq(),
                unsigned.logHash(), unsigned.sync(), null, false, unsigned.signer(), session.sign(unsigned.tbs()));
    }
}
