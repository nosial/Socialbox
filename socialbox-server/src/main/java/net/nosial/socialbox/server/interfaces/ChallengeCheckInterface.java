package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.server.objects.SessionRow;

@FunctionalInterface
public interface ChallengeCheckInterface
{
    /**
     * Checks an answer.
     *
     * @param session The session answering, which has the flag pending.
     * @param answer The answer, never null.
     * @return True if the answer is right.
     */
    boolean check(SessionRow session, String answer);
}
