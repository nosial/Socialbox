package net.nosial.socialbox.enums.contacts;

import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * What an entry of an account's relationship lists does (section 14). Blocks and unblocks form the block list; revokes
 * form the separate grant revocation list.
 */
public enum RelationshipEntryType implements NamedEnumInterface
{
    /**
     * Blocks the address a tag blinds.
     */
    BLOCK,

    /**
     * Lifts the block of the address a tag blinds.
     */
    UNBLOCK,

    /**
     * Revokes a trust grant.
     */
    REVOKE;

    /**
     * Returns whether the entry belongs to the block list (or else to the revocation list).
     *
     * @return True for block and unblock.
     */
    public boolean isBlockList()
    {
        return this != REVOKE;
    }
}
