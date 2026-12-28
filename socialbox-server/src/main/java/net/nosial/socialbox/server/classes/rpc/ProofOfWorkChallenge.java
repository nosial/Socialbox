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

package net.nosial.socialbox.server.classes.rpc;

import net.nosial.socialbox.classes.cryptography.ProofOfWork;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.objects.ChallengeInput;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.Map;

public final class ProofOfWorkChallenge
{
    /**
     * Returns the difficulty this server asks for, which is {@code registration.pow_bits}, or 0 when off.
     *
     * @return The bits.
     */
    public static int bits()
    {
        return Configuration.getRegistrationConfiguration().powBits();
    }

    /**
     * Returns the challenge of a session.
     *
     * @param session The session.
     * @return The challenge.
     */
    public static byte[] challenge(SessionRow session)
    {
        return ProofOfWork.registrationChallenge(ServerIdentity.getDomain(), session.getUuid());
    }

    /**
     * Describes the challenge to the client.
     *
     * @param session The session.
     * @param flag The flag.
     * @return The challenge.
     */
    public static Challenge describe(SessionRow session, SessionFlag flag)
    {
        return new Challenge(flag, flag.getMethod().getName(), Map.of("challenge", Base64Url.encode(challenge(session)), "bits", bits()),
                false, new ChallengeInput(flag.getInputType(), flag.getParameter(), null, null, null));
    }
}
