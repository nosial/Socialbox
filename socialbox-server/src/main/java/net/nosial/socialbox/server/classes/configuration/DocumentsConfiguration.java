package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The {@code documents} section.
 *
 * @param path The directory with this server's own terms of service, privacy policy and community guidelines, null to
 *             serve the bundled ones.
 */
public record DocumentsConfiguration(Path path)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static DocumentsConfiguration load()
    {
        String path = Configuration.getString("documents.path");
        if(!path.isEmpty() && !Files.isDirectory(Path.of(path)))
        {
            // People would accept the bundled texts, which are not this server's
            throw new IllegalStateException("documents.path is not a directory");
        }

        return new DocumentsConfiguration(path.isEmpty() ? null : Path.of(path));
    }
}
