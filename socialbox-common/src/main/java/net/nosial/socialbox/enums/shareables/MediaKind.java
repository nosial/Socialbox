package net.nosial.socialbox.enums.shareables;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum MediaKind implements NamedEnumInterface
{
    /**
     * A kind of a newer protocol minor; shown as a plain file.
     */
    @JsonEnumDefaultValue
    UNKNOWN("unknown"),

    /**
     * A still image.
     */
    IMAGE("image"),

    /**
     * A video.
     */
    VIDEO("video"),

    /**
     * A sound or music recording.
     */
    AUDIO("audio");

    private final String name;

    MediaKind(String name)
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
}
