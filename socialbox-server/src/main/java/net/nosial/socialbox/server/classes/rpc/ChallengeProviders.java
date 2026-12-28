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

import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.enums.InputType;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.objects.ChallengeInput;
import net.nosial.socialbox.server.classes.Plugins;
import net.nosial.socialbox.server.interfaces.ChallengeProviderInterface;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class ChallengeProviders
{
    private static final Map<SessionFlag, ChallengeProviderInterface> PROVIDERS = Map.of(SessionFlag.VER_PROOF_OF_WORK, ProofOfWorkChallenge::describe);
    private static final ChallengeProviderInterface DEFAULT_PROVIDER = ChallengeProviders::describe;

    /**
     * Returns the challenges a session has left.
     *
     * @param session The session.
     * @return The challenges.
     */
    public static List<Challenge> getChallenges(SessionRow session)
    {
        List<Challenge> challenges = new ArrayList<>();
        for(SessionFlag flag : session.getFlags())
        {
            if(flag.isChallenge())
            {
                ChallengeProviderInterface provider = Plugins.getChallengeProvider(flag);
                challenges.add((provider == null ? PROVIDERS.getOrDefault(flag, DEFAULT_PROVIDER) : provider).getChallenge(session, flag));
            }
        }

        return challenges;
    }

    /**
     * Describes a flag from its metadata. Plugins that describe a flag can start from this.
     *
     * @param session The session.
     * @param flag The flag.
     * @return The challenge.
     */
    public static Challenge describe(SessionRow session, SessionFlag flag)
    {
        Map<String, Object> parameters = flag.getField() != null ? Map.of("field", flag.getField().getName()) :
                flag.isExtension() ? Map.of("flag", flag.getName()) : Map.of();
        Integer length = flag.getInputType() == InputType.OTP ? Totp.DIGITS : null;
        ChallengeInput input = new ChallengeInput(flag.getInputType(), flag.getParameter(), length, null, null);
        return new Challenge(flag, flag.getMethod() == null ? null : flag.getMethod().getName(), parameters, false, input);
    }
}
