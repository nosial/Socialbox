package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class VisitTest
{
    private static final PeerAddress ALICE = PeerAddress.parse("alice@coffee.com");
    private static final String TEAPOT = "teapot.com";

    @Test
    public void testAdmitsOnlyTheVisitedDomainAndTheSignersKey()
    {
        SigningKeyPair session = SigningKeyPair.generate();
        TypedKey key = session.publicKey();
        Visit visit = Visit.create(ALICE, TEAPOT, session);
        long now = visit.time();

        assertTrue(visit.admits(ALICE, key, TEAPOT, now));
        assertFalse(visit.admits(PeerAddress.parse("bob@coffee.com"), key, TEAPOT, now));
        assertFalse(visit.admits(ALICE, key, "kettle.com", now));
        assertFalse(visit.admits(ALICE, SigningKeyPair.generate().publicKey(), TEAPOT, now));

        // Whoever has a post of the session has its key, and still cannot make up a visit
        Visit forged = new Visit(ALICE, TEAPOT, now, key, SigningKeyPair.generate().sign(visit.tbs()));
        assertFalse(forged.admits(ALICE, key, TEAPOT, now));
        assertFalse(new Visit(ALICE, TEAPOT, now + 1, key, visit.signature()).admits(ALICE, key, TEAPOT, now));
        assertFalse(new Visit(null, null, now, null, null).admits(ALICE, key, TEAPOT, now));
    }

    @Test
    public void testEndsAfterItsLifetime()
    {
        SigningKeyPair session = SigningKeyPair.generate();
        Visit visit = Visit.create(ALICE, TEAPOT, session);
        long end = visit.time() + ProtocolConstant.VISIT_LIFETIME.getValue();
        long skew = ProtocolConstant.MAX_CLOCK_SKEW.getValue();

        assertTrue(visit.admits(ALICE, session.publicKey(), TEAPOT, end - 1));
        assertFalse(visit.admits(ALICE, session.publicKey(), TEAPOT, end));
        assertFalse(visit.admits(ALICE, session.publicKey(), TEAPOT, visit.time() - skew - 1));
        assertTrue(visit.isUsable(end - skew - 1));
        assertFalse(visit.isUsable(end - skew), "the visited server stops before the home server may refuse");
    }
}
