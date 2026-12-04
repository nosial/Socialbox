package net.nosial.socialbox.client.interfaces;

import net.nosial.socialbox.objects.Challenge;

@FunctionalInterface
public interface ChallengeHandlerInterface
{
    /**
     * Answers a challenge.
     *
     * @param challenge The challenge, describing the input it needs.
     * @return The answer (for password inputs the plain password, which the client never sends as is), or null to
     *         skip an optional challenge or give up on a required one.
     */
    String answer(Challenge challenge);

    /**
     * Called with the outcome of an answer.
     *
     * @param challenge The challenge.
     * @param accepted Whether the server accepted the answer.
     */
    default void onResult(Challenge challenge, boolean accepted)
    {
    }
}
