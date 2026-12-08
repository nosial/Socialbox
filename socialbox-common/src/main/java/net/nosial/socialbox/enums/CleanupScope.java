package net.nosial.socialbox.enums;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

import java.util.Arrays;
import java.util.List;

public enum CleanupScope implements NamedEnumInterface
{
    /**
     * A scope of a newer protocol minor: ignored.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Mail every active device acknowledged storing: the server forgets it (devices keep their copies).
     */
    INBOX,

    /**
     * Direct chat events every active device acknowledged storing, dropped from the relay.
     */
    DIRECT,

    /**
     * Sync tombstones every active device has listed past.
     */
    SYNC,

    /**
     * Orphaned files: uploads nobody continued for an hour, and uploads into public spaces that nothing references.
     */
    FILES;

    /**
     * Returns the scopes a server cleans up, every one but {@link #UNKNOWN}.
     *
     * @return The scopes.
     */
    public static List<CleanupScope> known()
    {
        return Arrays.stream(values()).filter(scope -> scope != UNKNOWN).toList();
    }
}
