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
    UNKNOWN("unknown"),

    /**
     * Mail every active device acknowledged storing: the server forgets it (devices keep their copies).
     */
    INBOX("inbox"),

    /**
     * Direct chat events every active device acknowledged storing, dropped from the relay.
     */
    DIRECT("direct"),

    /**
     * Sync tombstones every active device has listed past.
     */
    SYNC("sync"),

    /**
     * Orphaned files: uploads nobody continued for an hour, and uploads into public spaces that nothing references.
     */
    FILES("files");

    private final String name;

    /**
     * Creates a cleanup scope with the specified protocol name.
     *
     * @param name The protocol name of the cleanup scope.
     */
    CleanupScope(String name)
    {
        this.name = name;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getName()
    {
        return this.name;
    }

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
