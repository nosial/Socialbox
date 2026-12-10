package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.CodedEnumInterface;

public enum EnvelopeType implements CodedEnumInterface
{
    /**
     * Cap'n Proto RPC messages, in either direction. A client's are signed by the session identity.
     */
    MESSAGES(1),

    /**
     * The client's handshake finish, proving possession of the identity key.
     */
    FINISH(2);

    private final int code;

    EnvelopeType(int code)
    {
        this.code = code;
    }

    /**
     * Returns the type byte.
     *
     * @return The type byte.
     */
    @Override
    public int getCode()
    {
        return this.code;
    }
}
