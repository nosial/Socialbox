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

package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.PictureDecoder;

import java.nio.file.Path;

/**
 * The {@code pictures} section, which sets how the server decodes display pictures before it publishes them. What a
 * picture may be is fixed by the protocol ({@code max_picture_size} and the constants beside it).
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
 * @param decodeMemory The address space one decode may use (bytes), at least what the largest picture needs ({@link PictureDecoder#memoryFor}).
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
                Configuration.getInt("pictures.max_decodes", 1, 64), Configuration.getLong("pictures.decode_timeout", 1000, 60_000),
                Configuration.getLong("pictures.decode_memory", PictureDecoder.memoryFor(ProtocolConstant.MAX_PICTURE_PIXELS.getValue()), 4L * 1024 * 1024 * 1024));
    }
}
