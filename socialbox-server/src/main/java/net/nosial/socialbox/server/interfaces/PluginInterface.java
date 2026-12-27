package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.server.classes.PluginRegistry;

public interface PluginInterface
{
    /**
     * Returns the plugin's name, as {@code plugins.enabled} names it and as its settings are keyed
     * ({@code plugins.<name>.*}). Lowercase letters, digits and underscores.
     *
     * @return The name.
     */
    String getName();

    /**
     * Loads the plugin once at startup, after the database and stores are open and before the server accepts
     * connections. The plugin registers its handlers here; the registry refuses registrations after this returns.
     *
     * @param registry The registry.
     */
    void load(PluginRegistry registry);

    /**
     * Stops the plugin when the server stops, before the stores and the database close. Plugins stop in the reverse
     * order they were loaded in.
     */
    default void stop()
    {
    }
}
