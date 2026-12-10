package net.nosial.socialbox.classes.cryptography;

import org.junit.jupiter.api.Test;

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
}
