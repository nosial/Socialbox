package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.server.classes.Configuration;

import java.nio.file.Path;

/**
 * The {@code pictures} section, which sets how the server decodes display pictures before it publishes them
 * The sizes a picture may have are protocol properties ({@code limits.max_picture_size},
 * {@code limits.max_picture_dimension}, and for animations {@code limits.max_picture_frames},
 * {@code limits.max_picture_duration} and {@code limits.max_picture_pixels}); these are local and never advertised.
 * {@code decode_memory} must cover a picture of {@code max_picture_pixels} (about 64 MiB plus 12 bytes a pixel).
 * <p>
 * Every picture is decoded in full by libjxl's {@code djxl}, in a child process bounded by {@code prlimit} (address
 * space, CPU time, file size, open files) and a wall timeout, so a decoder fault can only end that process.
 *
 * @param enabled Whether accounts and spaces may publish pictures; when false the server refuses them.
 * @param djxlPath The {@code djxl} binary.
 * @param prlimitPath The {@code prlimit} binary.
 * @param workPath The directory decodes run in (each in a fresh private subdirectory).
 * @param maxDecodes How many decodes run at once; further ones wait briefly, then are refused as rate limited.
 * @param decodeTimeout The wall time one decode may take (ms).
 * @param decodeMemory The address space one decode may use (bytes); see {@code PictureDecoder.memoryFor}.
 */
public record PicturesConfiguration(boolean enabled, Path djxlPath, Path prlimitPath, Path workPath, int maxDecodes, long decodeTimeout, long decodeMemory)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static PicturesConfiguration load()
    {
        return new PicturesConfiguration(Configuration.getBoolean("pictures.enabled"), Path.of(Configuration.getString("pictures.djxl_path")),
                Path.of(Configuration.getString("pictures.prlimit_path")), Path.of(Configuration.getString("pictures.work_path")).toAbsolutePath(),
                Math.clamp(Configuration.getInt("pictures.max_decodes"), 1, 64), Math.clamp(Configuration.getLong("pictures.decode_timeout"), 1000, 60_000),
                Math.clamp(Configuration.getLong("pictures.decode_memory"), 64L * 1024 * 1024, 4L * 1024 * 1024 * 1024));
    }
}
