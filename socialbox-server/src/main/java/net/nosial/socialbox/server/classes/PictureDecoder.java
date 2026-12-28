/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.classes.configuration.PicturesConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

public final class PictureDecoder
{
    private static final Logger log = LoggerFactory.getLogger(PictureDecoder.class);

    private static final long SLOT_WAIT = 3_000;
    private static final long BASE_MEMORY = 64L * 1024 * 1024;
    private static final long MEMORY_PER_PIXEL = 12;
    private static volatile Semaphore slots;
    private static volatile boolean missing;

    /**
     * Returns whether this server publishes pictures, which takes the setting and the tools that decode them.
     *
     * @return True if it does.
     */
    public static boolean isEnabled()
    {
        return Configuration.getPicturesConfiguration().enabled() && !missing;
    }

    /**
     * Checks at startup that pictures can be decoded, meaning {@code djxl} and {@code prlimit} exist and run. Without
     * them pictures are off, so the server also runs on machines that have neither. Does nothing when pictures are
     * disabled.
     *
     * @throws IllegalStateException If the tools exist but do not work.
     */
    public static void checkAvailable()
    {
        PicturesConfiguration configuration = Configuration.getPicturesConfiguration();
        if(!configuration.enabled())
        {
            return;
        }

        missing = !Files.isExecutable(configuration.djxlPath()) || !Files.isExecutable(configuration.prlimitPath());
        if(missing)
        {
            log.warn("Display pictures are off, they need {} (libjxl-tools) and {} (util-linux). Install them, or set pictures.enabled to false",
                    configuration.djxlPath(), configuration.prlimitPath());
            return;
        }

        try
        {
            Files.createDirectories(configuration.workPath());
            Process process = new ProcessBuilder(configuration.djxlPath().toString(), "--version").redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            process.getOutputStream().close();
            if(!process.waitFor(10, TimeUnit.SECONDS) || process.exitValue() != 0)
            {
                process.destroyForcibly();
                throw new IllegalStateException(configuration.djxlPath() + " --version failed");
            }
        }
        catch(IOException e)
        {
            throw new IllegalStateException("Cannot run " + configuration.djxlPath() + ": " + e.getMessage(), e);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while checking " + configuration.djxlPath(), e);
        }
    }

    /**
     * Decodes a picture in full.
     *
     * @param codestream The picture's bytes.
     * @param width The width its header declares.
     * @param height The height its header declares.
     * @return Its frames and duration if it decodes to an image of those dimensions, null if it does not.
     * @throws SocialboxException With RATE_LIMITED (and {@code retry_after}) when every decode slot stays busy.
     */
    public static PngFrames.Info decode(byte[] codestream, long width, long height)
    {
        PicturesConfiguration configuration = Configuration.getPicturesConfiguration();
        Semaphore semaphore = slots(configuration);
        boolean acquired;
        try
        {
            acquired = semaphore.tryAcquire(SLOT_WAIT, TimeUnit.MILLISECONDS);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new SocialboxException(StandardError.RATE_LIMITED, "The server is busy checking pictures", Map.of(SocialboxException.RETRY_AFTER, 2));
        }

        if(!acquired)
        {
            throw new SocialboxException(StandardError.RATE_LIMITED, "The server is busy checking pictures", Map.of(SocialboxException.RETRY_AFTER, 2));
        }

        Path directory = null;
        try
        {
            directory = Files.createTempDirectory(Files.createDirectories(configuration.workPath()), "decode-",
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            Path input = directory.resolve("in.jxl");
            Path output = directory.resolve("out.png");
            Files.write(input, codestream, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return run(configuration, directory, input, output, width, height);
        }
        catch(IOException e)
        {
            throw SocialboxException.internal("Could not check the picture", e);
        }
        finally
        {
            semaphore.release();
            if(directory != null)
            {
                removeDirectory(directory);
            }
        }
    }

    /**
     * Runs the configured JPEG XL decoder in the given working directory under resource limits, writes the decoded PNG
     * output, and scans it for frame information.
     *
     * @param configuration The picture decoding configuration, including executable paths, timeout, and resource limits.
     * @param directory The working directory used for the decoder process.
     * @param input The input codestream path, resolved relative to the working directory by file name.
     * @param output The output PNG path, resolved relative to the working directory by file name.
     * @param width The expected decoded image width.
     * @param height The expected decoded image height.
     * @return The decoded PNG frame information, or null if decoding fails, times out, is interrupted, exceeds limits, or
     *         does not produce a valid output for the expected dimensions.
     * @throws IOException If starting the decoder, inspecting the output file, or reading the decoded output fails.
     */
    private static PngFrames.Info run(PicturesConfiguration configuration, Path directory, Path input, Path output, long width, long height) throws IOException
    {
        long maxPixels = ProtocolConstant.MAX_PICTURE_PIXELS.getValue();
        long maxFrames = Math.min(ProtocolConstant.MAX_PICTURE_FRAMES.getValue(), Math.max(1, maxPixels / (width * height)));
        long maxOutput = maxPixels * 4 + maxFrames * (height + 128) + (maxPixels * 4) / 1024 + 65_536;
        long cpuSeconds = Math.max(1, (configuration.decodeTimeout() + 999) / 1000);
        List<String> command = List.of(configuration.prlimitPath().toString(), "--as=" + configuration.decodeMemory(), "--cpu=" + cpuSeconds,
                "--fsize=" + maxOutput, "--nofile=64", "--core=0", "--", configuration.djxlPath().toString(), input.getFileName().toString(),
                output.getFileName().toString(), "--num_threads=1", "--bits_per_sample=8");
        ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile()).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().clear();
        Process process = builder.start();
        process.getOutputStream().close();
        try
        {
            if(!process.waitFor(configuration.decodeTimeout(), TimeUnit.MILLISECONDS))
            {
                process.destroyForcibly();
                process.waitFor(1, TimeUnit.SECONDS);
                return null;
            }
        }
        catch(InterruptedException e)
        {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            return null;
        }

        if(process.exitValue() != 0 || !Files.isRegularFile(output) || Files.size(output) > maxOutput)
        {
            return null;
        }

        try(InputStream stream = new BufferedInputStream(Files.newInputStream(output), 65_536))
        {
            return PngFrames.scan(stream, width, height);
        }
    }

    /**
     * Returns the address space a decode needs for a picture of the given pixels over all its frames.
     *
     * @param pixels The pixels.
     * @return The bytes.
     */
    public static long memoryFor(long pixels)
    {
        return BASE_MEMORY + MEMORY_PER_PIXEL * pixels;
    }

    /**
     * Returns the shared fair semaphore that limits how many picture decodes may run concurrently, creating it from the
     * configured maximum decode count on first use.
     *
     * @param configuration The picture decoding configuration that supplies the maximum number of concurrent decodes.
     * @return The shared decode slot semaphore.
     */
    private static Semaphore slots(PicturesConfiguration configuration)
    {
        Semaphore current = slots;
        if(current == null)
        {
            synchronized(PictureDecoder.class)
            {
                current = slots;
                if(current == null)
                {
                    current = new Semaphore(configuration.maxDecodes(), true);
                    slots = current;
                }
            }
        }

        return current;
    }

    /**
     * Removes the given directory and all files and subdirectories beneath it.
     * Deletion failures are logged as warnings and do not stop attempts to delete remaining paths.
     *
     * @param directory The directory to remove.
     */
    private static void removeDirectory(Path directory)
    {
        try(Stream<Path> paths = Files.walk(directory))
        {
            paths.sorted(Comparator.reverseOrder()).forEach(path ->
            {
                try
                {
                    Files.deleteIfExists(path);
                }
                catch(IOException e)
                {
                    log.warn("Could not remove {}", path);
                }
            });
        }
        catch(IOException e)
        {
            log.warn("Could not remove {}", directory);
        }
    }
}
