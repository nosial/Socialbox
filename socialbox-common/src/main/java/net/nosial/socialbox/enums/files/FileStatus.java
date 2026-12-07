package net.nosial.socialbox.enums.files;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * The state of a file as its server holds it.
 */
public enum FileStatus implements NamedEnumInterface
{
    /**
     * A state this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Chunks are still being uploaded; only the owner sees the file.
     */
    UPLOADING,

    /**
     * Every chunk is stored; the file is immutable and can be downloaded by those with access.
     */
    COMPLETE,

    /**
     * The file was deleted (or its upload expired); it is gone for everyone.
     */
    DELETED
}
