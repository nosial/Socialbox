package net.nosial.socialbox.objects.accounts;

import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FactorAuthorizationTest
{
    private static final long WINDOW = 300_000L;

    /**
     * An approval holds for exactly the account, method, session and key it was made for, within the window.
     */
    @Test
    public void testApprovesOnlyWhatItNames()
    {
        PeerAddress address = PeerAddress.parse("john@example.org");
        UUID session = UUID.randomUUID();
        SigningKeyPair accountKey = SigningKeyPair.generate();
        FactorAuthorization authorization = FactorAuthorization.create(address, StandardMethod.SETTINGS_SET_PASSWORD, session, accountKey);
        long now = System.currentTimeMillis();

        assertTrue(authorization.approves(address, StandardMethod.SETTINGS_SET_PASSWORD, session, accountKey.publicKey(), now, WINDOW));
        assertFalse(authorization.approves(address, StandardMethod.SETTINGS_SET_OTP, session, accountKey.publicKey(), now, WINDOW));
        assertFalse(authorization.approves(address, StandardMethod.SETTINGS_SET_PASSWORD, UUID.randomUUID(), accountKey.publicKey(), now, WINDOW));
        assertFalse(authorization.approves(PeerAddress.parse("jane@example.org"), StandardMethod.SETTINGS_SET_PASSWORD, session, accountKey.publicKey(),
                now, WINDOW));
        assertFalse(authorization.approves(address, StandardMethod.SETTINGS_SET_PASSWORD, session, SigningKeyPair.generate().publicKey(), now, WINDOW));
        assertFalse(authorization.approves(address, StandardMethod.SETTINGS_SET_PASSWORD, session, accountKey.publicKey(), now + 2 * WINDOW, WINDOW));
    }

    /**
     * A session key signing in the account key's name is refused, because the signer must be the account key.
     */
    @Test
    public void testSessionKeyCannotForgeIt()
    {
        PeerAddress address = PeerAddress.parse("john@example.org");
        UUID session = UUID.randomUUID();
        SigningKeyPair accountKey = SigningKeyPair.generate();
        SigningKeyPair sessionKey = SigningKeyPair.generate();
        FactorAuthorization forged = FactorAuthorization.create(address, StandardMethod.SETTINGS_SET_PASSWORD, session, sessionKey);
        FactorAuthorization relabeled = new FactorAuthorization(address, forged.method(), session, forged.time(), accountKey.publicKey(), forged.signature());
        assertFalse(forged.approves(address, StandardMethod.SETTINGS_SET_PASSWORD, session, accountKey.publicKey(), System.currentTimeMillis(), WINDOW));
        assertFalse(relabeled.approves(address, StandardMethod.SETTINGS_SET_PASSWORD, session, accountKey.publicKey(), System.currentTimeMillis(), WINDOW));
    }
}
