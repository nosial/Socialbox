package net.nosial.socialbox.interfaces;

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
}
