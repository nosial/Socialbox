package net.nosial.socialbox.exceptions;

import net.nosial.socialbox.enums.StandardError;

/**
 * A hard request error: the request as a whole did not go through. It is raised for a connection that fails or
 * drops, and for an error the server sends outside the sealed response (an HTTP status with the
 * {@code Socialbox-Error} header, or an error frame): handshake, envelope, session, transport and batch failures.
 * None of the request's calls were processed. These errors are unauthenticated hints from the network.
 */
public class TransportException extends SocialboxException
{
    private final int httpStatus;
    private final Long retryAfter;
    private final Long ref;

    /**
     * Creates a transport error for a server that cannot be reached.
     *
     * @param message The message.
     */
    public TransportException(String message)
    {
        this(StandardError.SERVER_UNAVAILABLE, message, null, null, 0, null, null);
    }

    /**
     * Creates a transport error for a server that cannot be reached.
     *
     * @param message The message.
     * @param cause The cause.
     */
    public TransportException(String message, Throwable cause)
    {
        this(StandardError.SERVER_UNAVAILABLE, message, null, cause, 0, null, null);
    }

    /**
     * Creates a transport error with a code.
     *
     * @param error The code.
     * @param message The message.
     */
    public TransportException(StandardError error, String message)
    {
        this(error, message, null, null, 0, null, null);
    }

    /**
     * Creates a transport error with a code and a cause.
     *
     * @param error The code.
     * @param message The message.
     * @param cause The cause.
     */
    public TransportException(StandardError error, String message, Throwable cause)
    {
        this(error, message, null, cause, 0, null, null);
    }

    /**
     * Creates a transport error with everything the wire told.
     *
     * @param error The code.
     * @param message The message.
     * @param data Structured data, may be null.
     * @param cause The cause, may be null.
     * @param httpStatus The HTTP status it came with, 0 when none.
     * @param retryAfter Seconds to wait before retrying, null when none.
     * @param ref The sequence number of the request it refers to, null when none.
     */
    public TransportException(StandardError error, String message, Object data, Throwable cause, int httpStatus, Long retryAfter, Long ref)
    {
        super(error, message, data, cause);
        this.httpStatus = httpStatus;
        this.retryAfter = retryAfter;
        this.ref = ref;
    }

    /**
     * Returns the HTTP status it came with.
     *
     * @return The status, 0 when none.
     */
    public int getHttpStatus()
    {
        return this.httpStatus;
    }

    /**
     * Returns how long to wait before retrying.
     *
     * @return Seconds, or null.
     */
    @Override
    public Long getRetryAfter()
    {
        return this.retryAfter != null ? this.retryAfter : super.getRetryAfter();
    }

    /**
     * Returns the sequence number of the request this error answers.
     *
     * @return The reference, or null for a connection-wide error.
     */
    public Long getRef()
    {
        return this.ref;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isTransport()
    {
        return true;
    }

    /**
     * Returns why the server refused a session ({@link StandardError#HANDSHAKE_REFUSED}): the standard error in
     * {@code data.reason}, for example {@link StandardError#NAME_TAKEN} or {@link StandardError#REGISTRATION_DISABLED}.
     *
     * @return The reason, or null for any other error.
     */
    public StandardError getReason()
    {
        if(this.getError() != StandardError.HANDSHAKE_REFUSED || !(this.getData("reason") instanceof Number code))
        {
            return null;
        }

        for(StandardError error : StandardError.values())
        {
            if(error.getCode() == code.intValue())
            {
                return error;
            }
        }

        return StandardError.UNKNOWN;
    }
}
