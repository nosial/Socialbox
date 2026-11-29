package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;

/**
 * A proof of work (PROTOCOL.md section 5): find a {@code solution} such that
 * {@code H(label("SB proof-of-work") || lp(challenge) || int(solution))} starts with {@code bits} zero bits. Finding
 * one takes about {@code 2^bits} hashes; checking one takes a single hash. The challenge is bound to one session, so a
 * solution is good for that session only.
 */
public final class ProofOfWork
{
    /**
     * The most difficulty a client works for; a server asking more is refused rather than obeyed.
     */
    public static final int MAX_BITS = 28;

    private ProofOfWork()
    {
    }

    /**
     * Checks a solution.
     *
     * @param challenge The challenge.
     * @param solution The solution.
     * @param bits The difficulty.
     * @return True if it solves the challenge.
     */
    public static boolean check(byte[] challenge, long solution, int bits)
    {
        if(bits <= 0)
        {
            return true;
        }

        byte[] hash = Cryptography.hash(LpWriter.label(DomainLabel.PROOF_OF_WORK).lp(challenge).integer(solution).toByteArray());
        int remaining = bits;
        for(int i = 0; i < hash.length && remaining > 0; i++, remaining -= 8)
        {
            int mask = remaining >= 8 ? 0xFF : (0xFF << (8 - remaining)) & 0xFF;
            if((hash[i] & mask) != 0)
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Finds a solution.
     *
     * @param challenge The challenge.
     * @param bits The difficulty, at most {@link #MAX_BITS}.
     * @return The solution.
     * @throws IllegalArgumentException If the difficulty is beyond what a client works for.
     */
    public static long solve(byte[] challenge, int bits)
    {
        if(bits > MAX_BITS)
        {
            throw new IllegalArgumentException("The server asks for more work than a client does (" + bits + " bits)");
        }

        for(long solution = 0; ; solution++)
        {
            if(check(challenge, solution, bits))
            {
                return solution;
            }
        }
    }
}
