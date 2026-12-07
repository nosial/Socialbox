package net.nosial.socialbox.enums.files;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * What a data plane transfer ticket allows.
 */
public enum TransferMode implements NamedEnumInterface
{
    /**
     * A mode this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Reading chunks with {@code GET /data}.
     */
    DOWNLOAD,

    /**
     * Writing chunks with {@code PUT /data}.
     */
    UPLOAD
}
