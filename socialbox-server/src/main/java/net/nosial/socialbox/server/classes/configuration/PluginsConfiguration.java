package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

import java.nio.file.Path;
import java.util.List;

/**
 * The {@code plugins} section. It names the directory the server looks for plugin jars in and the plugins it loads, in
 * the order their handlers run. Each plugin keeps its own settings under {@code plugins.<name>}.
 *
 * @param directory The directory of the plugin jars.
 * @param enabled The names of the plugins to load, in order.
 */
public record PluginsConfiguration(Path directory, List<String> enabled)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static PluginsConfiguration load()
    {
        return new PluginsConfiguration(Path.of(Configuration.getString("plugins.directory")), Configuration.getList("plugins.enabled"));
    }
}
