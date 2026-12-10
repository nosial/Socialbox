package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardMethod;

/**
 * The sign-in challenges, which are the password and one-time password second factors. A wrong answer returns false.
 */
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
     * @param password The password, sent as the password authenticator.
     * @return True if correct, false if not.
     */
    public boolean passwordAuthentication(String password)
    {
        return this.continueSignIn(this.callAnswer(StandardMethod.VERIFICATION_AUTHENTICATE_PASSWORD,
                parameters("password", this.client.authenticator(password))));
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
}
