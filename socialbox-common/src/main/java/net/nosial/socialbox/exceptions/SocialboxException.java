package net.nosial.socialbox.exceptions;

import net.nosial.socialbox.enums.StandardError;

import java.util.Map;

/**
 * A protocol error, one of the {@link StandardError} codes. Its two subclasses say where it came from when it came.
 * A plain {@code SocialboxException} is a refusal raised on this side with the code the protocol gives it (a server
 * refusing a call, a client refusing to send what a server would refuse). Every one carries a code and optional
 * structured {@code data}; callers branch on the code. Local failures are not protocol errors: they are
 * {@link CryptographyException} (a seal or decoding failed), {@link VerificationException} (something is not genuine)
 * and the ordinary {@link IllegalArgumentException} and {@link java.io.IOException}.
 */
public class SocialboxException extends RuntimeException
{
    private final StandardError error;
    private final Object data;

    /**
     * Creates a new exception.
     *
     * @param error The standard error.
     * @param message The error message.
     */
    public SocialboxException(StandardError error, String message)
    {
        this(error, message, null, null);
    }

    /**
     * Creates a new exception with a cause.
     *
     * @param error The standard error.
     * @param message The error message.
     * @param cause The cause.
     */
    public SocialboxException(StandardError error, String message, Throwable cause)
    {
        this(error, message, null, cause);
    }

    /**
     * Creates a new exception with structured data.
     *
     * @param error The standard error.
     * @param message The error message.
     * @param data Structured data describing the error.
     */
    public SocialboxException(StandardError error, String message, Object data)
    {
        this(error, message, data, null);
    }

    /**
     * Creates a new exception with structured data and a cause.
     *
     * @param error The standard error.
     * @param message The error message.
     * @param data Optional structured data describing the error.
     * @param cause The cause, may be null.
     */
    public SocialboxException(StandardError error, String message, Object data, Throwable cause)
    {
        super(message, cause);
        this.error = error == null ? StandardError.UNKNOWN : error;
        this.data = data;
    }

    /**
     * Returns the standard error.
     *
     * @return The standard error.
     */
    public StandardError getError()
    {
        return this.error;
    }

    /**
     * Returns whether this error has the given code.
     *
     * @param error The code to compare with.
     * @return True if it matches.
     */
    public boolean is(StandardError error)
    {
        return this.error == error;
    }

    /**
     * Returns the structured error data, if any.
     *
     * @return The error data or null.
     */
    public Object getData()
    {
        return this.data;
    }

    /**
     * Returns one value of the structured data when the data is a map.
     *
     * @param name The key.
     * @return The value, or null.
     */
    public Object getData(String name)
    {
        return this.data instanceof Map<?, ?> map ? map.get(name) : null;
    }

    /**
     * Returns whether the failure was in the request itself rather than in one of its calls or locally.
     *
     * @return True for a transport error.
     */
    public boolean isTransport()
    {
        return false;
    }

    /**
     * Shorthand for an {@link StandardError#INTERNAL_SERVER_ERROR}: an unexpected failure on this side.
     *
     * @param message The message.
     * @param cause The cause.
     * @return The exception.
     */
    public static SocialboxException internal(String message, Throwable cause)
    {
        return new SocialboxException(StandardError.INTERNAL_SERVER_ERROR, message, cause);
    }

    /**
     * Shorthand for a refused limit or quota, carrying the limit so callers learn it.
     *
     * @param error {@link StandardError#LIMIT_EXCEEDED} or {@link StandardError#QUOTA_EXCEEDED}.
     * @param message The message.
     * @param limit The configured limit.
     * @return The exception.
     */
    public static SocialboxException limit(StandardError error, String message, long limit)
    {
        return new SocialboxException(error, message, Map.of("limit", limit));
    }
}
