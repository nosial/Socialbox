package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.objects.Challenge;
import net.nosial.socialbox.server.objects.SessionRow;

public interface ChallengeProviderInterface
{
    /**
     * Returns the challenge of a flag for a session.
     *
     * @param session The session.
     * @param flag The flag.
     * @return The challenge description.
     */
    Challenge getChallenge(SessionRow session, SessionFlag flag);
}
