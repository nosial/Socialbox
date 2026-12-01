package net.nosial.socialbox.enums.chats;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum ChatContentType implements NamedEnumInterface
{
    /**
     * A type this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Text with optional formatting.
     */
    TEXT,

    /**
     * One or more files with an optional caption.
     */
    FILE,

    /**
     * Images, video or audio with an optional caption, shown inline.
     */
    MEDIA
}
