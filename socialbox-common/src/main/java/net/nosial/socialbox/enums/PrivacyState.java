package net.nosial.socialbox.enums;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum PrivacyState implements NamedEnumInterface
{
    /**
     * Visible to anyone who may resolve the account through {@code peersResolve}.
     */
    PUBLIC,

    /**
     * Visible to the owner's contacts, the peers holding a contact reach pass with its trust grant.
     */
    CONTACTS,

    /**
     * Visible to the owner's own sessions (and their server, which may need it to operate) only.
     */
    PRIVATE;

    /**
     * Returns whether a field of this privacy is visible to peers other than the owner.
     *
     * @return True if the field is visible to others.
     */
    public boolean isPublic()
    {
        return this == PUBLIC;
    }
}
