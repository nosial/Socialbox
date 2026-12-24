package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum InputType implements NamedEnumInterface
{
    /**
     * No input; the user confirms (accepting a document) or acts elsewhere (opening a URL).
     */
    NONE,

    /**
     * Free text.
     */
    TEXT,

    /**
     * A password. The client never sends the password itself; it derives a signing key from it and sends the
     * public key to set it, or a signature over the session to answer for it.
     */
    PASSWORD,

    /**
     * A numeric one-time password from an authenticator app.
     */
    OTP
}
