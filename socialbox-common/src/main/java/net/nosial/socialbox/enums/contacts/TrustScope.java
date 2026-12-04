package net.nosial.socialbox.enums.contacts;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * What a trust grant lets its grantee do (section 14). Grants carry scopes by name, so a scope a client does not know
 * is kept, signed, and simply not acted on.
 */
public enum TrustScope implements NamedEnumInterface
{
    /**
     * The grantor verified the grantee and trusts it as a contact; a grantee can show it holds this.
     */
    CONTACT,

    /**
     * The grantee may open direct chats with the grantor without an invitation to accept, one per alias (bots).
     */
    CHATS
}
