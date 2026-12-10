package net.nosial.socialbox;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.exceptions.VerificationException;
import org.junit.jupiter.api.function.Executable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public final class ErrorAssert
{
    /**
     * Asserts that the executable throws a {@link SocialboxException} with the given code.
     *
     * @param error The expected code.
     * @param executable The code to run.
     * @return The exception.
     */
    public static SocialboxException assertError(StandardError error, Executable executable)
    {
        SocialboxException e = assertThrows(SocialboxException.class, executable);
        assertEquals(error, e.getError(), e.getMessage());
        return e;
    }

    /**
     * Asserts that the executable fails a local check with the given reason.
     *
     * @param reason The expected reason.
     * @param executable The code to run.
     * @return The exception.
     */
    public static VerificationException assertVerification(VerificationException.Reason reason,
                                                           Executable executable)
    {
        var e = assertThrows(VerificationException.class, executable);
        assertEquals(reason, e.getReason(), e.getMessage());
        return e;
    }

    /**
     * Asserts that the executable fails to decrypt or decode.
     *
     * @param executable The code to run.
     * @return The exception.
     */
    public static CryptographyException assertCryptography(Executable executable)
    {
        return assertThrows(CryptographyException.class, executable);
    }

    /**
     * Asserts that the server refuses to establish a session, for the given reason.
     *
     * @param reason The expected reason.
     * @param executable The code to run.
     * @return The exception.
     */
    public static TransportException assertRefused(StandardError reason, Executable executable)
    {
        var e = assertThrows(TransportException.class, executable);
        assertEquals(StandardError.HANDSHAKE_REFUSED, e.getError(), e.getMessage());
        assertEquals(reason, e.getReason(), e.getMessage());
        return e;
    }
}
