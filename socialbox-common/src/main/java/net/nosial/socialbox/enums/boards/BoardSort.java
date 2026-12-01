package net.nosial.socialbox.enums.boards;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum BoardSort implements NamedEnumInterface
{
    /**
     * Newest first (unknown orders count as this).
     */
    @JsonEnumDefaultValue
    NEW,

    /**
     * Highest score first.
     */
    TOP,

    /**
     * Pinned first, then by score weighed by age.
     */
    HOT
}
