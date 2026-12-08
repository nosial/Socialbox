package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.objects.files.FileReference;

public interface SpaceSettingsInterface
{
    /**
     * Returns the space's Auto Cleanup, how long its content is kept (ms), 0 for forever.
     *
     * @return The cleanup.
     */
    long cleanup();

    /**
     * Returns whether the settings are well formed and within the protocol's limits.
     *
     * @return True if valid.
     */
    boolean isValid();

    /**
     * Returns the title.
     *
     * @return The title.
     */
    String title();

    /**
     * Returns the space's picture.
     *
     * @return The picture, null if none.
     */
    FileReference picture();

    /**
     * Returns whether accounts of other servers may take part.
     *
     * @return True if remote accounts are allowed.
     */
    boolean remote();

    /**
     * Writes the settings' signed bytes.
     *
     * @param writer The writer.
     * @return The writer.
     */
    LpWriter writeTo(LpWriter writer);
}
