package net.nosial.socialbox.enums.contacts;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum TrustScope implements NamedEnumInterface
{
    /**
     * The grantor verified the grantee and trusts it as a contact; a grantee can show it holds this.
     */
    CONTACT,

    /**
     * The grantee may open direct chats with the grantor without an invitation to accept, one per alias (bots).
     */
    CHATS,

    /**
     * The grant carries a contact reach pass, so the grantee may find the grantor, see its CONTACTS fields and write to
     * it while the grantor is not discoverable.
     */
    REACH
}
