/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.classes.cryptography;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;

import java.util.UUID;

public final class ProofOfWork
{
    public static final int MAX_BITS = 28;

    /**
     * Returns a registration's challenge, bound to the server's domain and one session, so a client
     * checks it rather than working for whatever a server sends.
     *
     * @param domain The server's domain.
     * @param session The session.
     * @return The challenge.
     */
    public static byte[] registrationChallenge(String domain, UUID session)
    {
        return Cryptography.hash(LpWriter.label(DomainLabel.PROOF_OF_WORK).str(domain).uuid(session).toByteArray());
    }

    /**
     * Returns a refill's challenge, bound to the server's domain, one session and how many refills the
     * session used, so each solution works once.
     *
     * @param domain The server's domain.
     * @param session The session.
     * @param used The refills the session used.
     * @return The challenge.
     */
    public static byte[] refillChallenge(String domain, UUID session, long used)
    {
        return Cryptography.hash(LpWriter.label(DomainLabel.REFILL).str(domain).uuid(session).integer(used).toByteArray());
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
