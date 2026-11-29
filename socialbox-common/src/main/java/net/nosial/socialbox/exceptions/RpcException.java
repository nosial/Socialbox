package net.nosial.socialbox.exceptions;

import net.nosial.socialbox.enums.StandardError;

/**
 * A standard error answering one RPC call, read from inside the sealed response.
 */
public class RpcException extends SocialboxException
{
    private final String method;

    /**
     * Creates an RPC error.
     *
     * @param error The code.
     * @param message The message.
     * @param data Structured data, may be null.
     * @param method The method that was called, may be null.
     */
    public RpcException(StandardError error, String message, Object data, String method)
    {
        super(error, message, data);
        this.method = method;
    }

    /**
     * Returns the method whose call failed.
     *
     * @return The method name, or null.
     */
    public String getMethod()
    {
        return this.method;
    }

    /**
     * Returns how long to wait before calling again, for a {@code RATE_LIMITED} answer.
     *
     * @return Seconds, or null.
     */
    public Long getRetryAfter()
    {
        return this.getData("retry_after") instanceof Number number ? number.longValue() : null;
    }
}
