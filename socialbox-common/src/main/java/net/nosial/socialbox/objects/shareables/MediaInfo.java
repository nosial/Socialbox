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

package net.nosial.socialbox.objects.shareables;

import net.nosial.socialbox.enums.shareables.MediaType;
import net.nosial.socialbox.objects.files.FileReference;

/**
 * How to render a file shared as media. Every value is a hint the sender declares: clients check the
 * file's bytes against its declared content type and decode only formats they allow, and a mismatch shows the file as
 * a plain file.
 *
 * @param type What the file is.
 * @param width The width in pixels, null if unknown.
 * @param height The height in pixels, null if unknown.
 * @param durationMs The duration of a video or recording, null if none.
 * @param preview A smaller rendering (a thumbnail, a poster frame), hosted where the file is; null if none.
 * @param placeholder A tiny inline rendering shown while loading (at most {@value #MAX_PLACEHOLDER} bytes), null if none.
 */
public record MediaInfo(MediaType type, Integer width, Integer height, Long durationMs, FileReference preview, byte[] placeholder)
{
    /**
     * The largest inline placeholder, in bytes.
     */
    public static final int MAX_PLACEHOLDER = 2_048;

    /**
     * The largest side of an image or video, in pixels.
     */
    public static final int MAX_DIMENSION = 65_535;

    /**
     * The largest preview, in bytes.
     */
    public static final long MAX_PREVIEW = 4L * 1024 * 1024;

    /**
     * Returns whether the description has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        boolean visual = this.type == MediaType.IMAGE || this.type == MediaType.VIDEO || this.type == MediaType.UNKNOWN;
        return this.type != null && (visual || (this.width == null && this.height == null)) &&
                (this.width == null || (this.width > 0 && this.width <= MAX_DIMENSION)) &&
                (this.height == null || (this.height > 0 && this.height <= MAX_DIMENSION)) &&
                (this.durationMs == null || (this.durationMs >= 0 && this.durationMs <= 1L << 40)) &&
                (this.placeholder == null || this.placeholder.length <= MAX_PLACEHOLDER) &&
                (this.preview == null || (this.preview.size() >= 0 && this.preview.size() <= MAX_PREVIEW));
    }
}
