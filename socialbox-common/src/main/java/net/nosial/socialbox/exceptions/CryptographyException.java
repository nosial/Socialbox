package net.nosial.socialbox.exceptions;

/**
 * A local failure of cryptography or decoding: a seal that does not open (wrong key, wrong password, altered bytes), a
 * key or signature of the wrong shape, data that does not decode. It is not a protocol error and never crosses the
 * wire: a server that meets one on a client's input answers that call with a standard error instead.
 */
public class CryptographyException extends RuntimeException
{
    /**
     * Creates the exception.
     *
     * @param message What failed.
     */
    public CryptographyException(String message)
    {
        super(message);
    }

    /**
     * Creates the exception with a cause.
     *
     * @param message What failed.
     * @param cause The cause.
     */
    public CryptographyException(String message, Throwable cause)
    {
        super(message, cause);
    }
}
