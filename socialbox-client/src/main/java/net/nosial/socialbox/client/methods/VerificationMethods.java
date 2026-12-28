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

package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardMethod;

public final class VerificationMethods extends AbstractMethods
{
    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public VerificationMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Answers the password challenge. Once the second factors are done, a client holding the identity file adds the
     * session to the account log right away.
     *
     * @param password The password, which is never sent. A signature with the key derived from it is.
     * @return True if correct, false if not.
     */
    public boolean passwordAuthentication(String password)
    {
        return this.continueSignIn(this.callAnswer(StandardMethod.VERIFICATION_AUTHENTICATE_PASSWORD,
                parameters("password", this.client.provePassword(StandardMethod.VERIFICATION_AUTHENTICATE_PASSWORD.getName(), password))));
    }

    /**
     * Answers the one-time password challenge. Once the second factors are done, a client holding the identity file
     * adds the session to the account log right away.
     *
     * @param code The one-time password.
     * @return True if correct, false if not.
     */
    public boolean otpAuthentication(String code)
    {
        return this.continueSignIn(this.callAnswer(StandardMethod.VERIFICATION_AUTHENTICATE_OTP, parameters("code", code)));
    }

    /**
     * Adds the session to the account log after a correct answer, if that is all that is left.
     *
     * @param accepted Whether the answer was correct.
     * @return The same value.
     */
    private boolean continueSignIn(boolean accepted)
    {
        if(accepted)
        {
            this.client.logSessionIfOnlyChallenge();
        }

        return accepted;
    }

    /**
     * Answers the invitation step of a registration, which comes before every other step.
     *
     * @param code The invitation code.
     * @return True if the code admits the account.
     */
    public boolean answerInvitation(String code)
    {
        return this.callAnswer(StandardMethod.VERIFICATION_ANSWER_INVITATION, parameters("code", code));
    }

    /**
     * Answers an extension challenge (core section 11.1), or, with no answer, asks whether a task done elsewhere
     * ({@link SessionFlag#VER_EXTERNAL_URL}) is finished.
     *
     * @param flag The extension challenge.
     * @param answer The answer, null to ask about a task done elsewhere.
     * @return True if the step is done.
     * @throws IllegalArgumentException If the flag is not an extension challenge.
     */
    public boolean answerChallenge(SessionFlag flag, String answer)
    {
        if(!flag.isExtension())
        {
            throw new IllegalArgumentException(flag.getName() + " is not an extension challenge");
        }

        return this.callAnswer(StandardMethod.VERIFICATION_ANSWER_CHALLENGE, answer == null ? parameters("flag", flag.getName()) :
                parameters("flag", flag.getName(), "answer", answer));
    }
}
