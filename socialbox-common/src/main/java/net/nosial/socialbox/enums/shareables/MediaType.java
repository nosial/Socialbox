package net.nosial.socialbox.enums.shareables;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum MediaType implements NamedEnumInterface
{
    /**
     * A type of a newer protocol minor; shown as a plain file.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * A still image.
     */
    IMAGE,

    /**
     * A video.
     */
    VIDEO,

    /**
     * Music or a sound recording.
     */
    AUDIO,

    /**
     * A recorded voice note, shown as a bubble whose waveform the receiving client draws from the audio.
     */
    VOICE;
}
