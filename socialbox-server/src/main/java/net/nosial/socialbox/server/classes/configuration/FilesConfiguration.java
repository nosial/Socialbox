package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

import java.nio.file.Path;

/**
 * The {@code files} section, which sets where file chunks are stored and the local, unpublished protections of the
 * data plane.
 * Sizes, quotas and the per-account transfer cap are in {@link LimitsConfiguration}.
 *
 * @param storagePath The directory chunks are stored in.
 * @param maxTransfersPerAddress The most data plane requests one network address may have running at once.
 * @param accessCacheTtl How long a positive access decision is cached, in milliseconds. Revocations and deletions on
 *                       this server invalidate it at once; the TTL only bounds how long a decision may live at all.
 */
public record FilesConfiguration(Path storagePath, int maxTransfersPerAddress, long accessCacheTtl)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static FilesConfiguration load()
    {
        return new FilesConfiguration(Path.of(Configuration.getString("files.storage_path")).toAbsolutePath(),
                Configuration.getInt("files.max_transfers_per_address", 1, Integer.MAX_VALUE),
                Configuration.getLong("files.access_cache_ttl", 0, 60_000));
    }
}
