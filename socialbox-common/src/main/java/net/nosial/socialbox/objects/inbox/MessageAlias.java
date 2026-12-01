package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.enums.inbox.AliasRole;
import net.nosial.socialbox.objects.Alias;

/**
 * An alias of a message with the part it plays (inbox section 1).
 *
 * @param role The part.
 * @param alias The alias.
 */
public record MessageAlias(AliasRole role, Alias alias)
{
    /**
     * Returns whether the entry has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.role != null && this.alias != null && this.alias.isWellFormed();
    }
}
