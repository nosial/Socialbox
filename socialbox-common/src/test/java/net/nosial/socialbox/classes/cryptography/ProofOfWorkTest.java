package net.nosial.socialbox.classes.cryptography;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ProofOfWorkTest
{
    @Test
    public void testSolveAndCheck()
    {
        byte[] challenge = Cryptography.randomBytes(32);
        long solution = ProofOfWork.solve(challenge, 14);
        assertTrue(ProofOfWork.check(challenge, solution, 14));
        assertTrue(ProofOfWork.check(challenge, solution, 0));
        assertFalse(ProofOfWork.check(Cryptography.randomBytes(32), solution, 14) && ProofOfWork.check(Cryptography.randomBytes(32), solution, 14));
        assertThrows(IllegalArgumentException.class, () -> ProofOfWork.solve(challenge, ProofOfWork.MAX_BITS + 1));
    }

    @Test
    public void testChallengesAreBound()
    {
        // Clients recompute these, so a server cannot have them work for a challenge of its choosing
        UUID session = UUID.randomUUID();
        assertArrayEquals(ProofOfWork.refillChallenge("coffee.com", session, 2), ProofOfWork.refillChallenge("coffee.com", session, 2));
        assertFalse(Arrays.equals(ProofOfWork.refillChallenge("coffee.com", session, 2), ProofOfWork.refillChallenge("coffee.com", session, 3)));
        assertFalse(Arrays.equals(ProofOfWork.refillChallenge("coffee.com", session, 2), ProofOfWork.refillChallenge("teapot.com", session, 2)));
        assertFalse(Arrays.equals(ProofOfWork.refillChallenge("coffee.com", session, 0), ProofOfWork.registrationChallenge("coffee.com", session)));
        assertFalse(Arrays.equals(ProofOfWork.registrationChallenge("coffee.com", session), ProofOfWork.registrationChallenge("coffee.com", UUID.randomUUID())));
    }
}
