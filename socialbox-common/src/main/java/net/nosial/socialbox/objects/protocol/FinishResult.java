package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.objects.SessionInfo;

/**
 * The body of the server's finish. It travels sealed either way, so nobody on the path learns why a session was refused.
 *
 * @param session The session, null if it was refused.
 * @param error Why it was refused, null otherwise.
 */
public record FinishResult(SessionInfo session, Failure error)
{
    /**
     * Why a session was refused.
     *
     * @param code The standard error's code.
     * @param message The message.
     * @param data Structured data, may be null.
     */
    public record Failure(int code, String message, Object data)
    {
    }
}
