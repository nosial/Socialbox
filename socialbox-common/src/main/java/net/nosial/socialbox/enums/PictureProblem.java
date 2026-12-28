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

package net.nosial.socialbox.enums;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

public enum PictureProblem implements NamedEnumInterface
{
    /**
     * A reason this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * The bytes are not the image the picture names by its hash and size, or a new picture came without its bytes.
     */
    HASH,

    /**
     * The image is larger than {@code max_picture_size}, or empty.
     */
    SIZE,

    /**
     * The image is not a bare JPEG XL codestream.
     */
    FORMAT,

    /**
     * The image is not square (its width and height differ).
     */
    INCORRECT_SIZE,

    /**
     * The image is smaller than 64 pixels or larger than {@code max_picture_dimension}.
     */
    DIMENSIONS,

    /**
     * The image has more frames than {@code max_picture_frames}.
     */
    FRAMES,

    /**
     * One loop of the animation plays longer than {@code max_picture_duration}.
     */
    DURATION,

    /**
     * The image decodes to more pixels, over all its frames, than {@code max_picture_pixels}.
     */
    PIXELS,

    /**
     * The codestream carries a preview frame.
     */
    PREVIEW,

    /**
     * The header is well formed but the image does not decode.
     */
    UNDECODABLE
}
