package net.nosial.socialbox.enums.contacts;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum GrantStatus implements NamedEnumInterface
{
    /**
     * Signed by an active session of the grantor, current and not revoked.
     */
    VALID,

    /**
     * The grantor revoked it; the check carries the signed revocation.
     */
    REVOKED,

    /**
     * Past its expiry.
     */
    EXPIRED,

    /**
     * Malformed, not signed by an active session of the grantor, or not about the grantor's server's account.
     */
    @JsonEnumDefaultValue
    INVALID
}
