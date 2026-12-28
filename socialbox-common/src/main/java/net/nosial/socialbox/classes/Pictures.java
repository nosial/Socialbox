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

package net.nosial.socialbox.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.SyncCryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.Picture;

public final class Pictures
{
    /**
     * Checks the picture of a space's settings, as every member and the origin do when they replay its log. It is well
     * formed, and only a private space's picture carries a key.
     *
     * @param picture The settings' picture, may be null.
     * @param privateSpace Whether the space is private.
     * @return Why it is refused, null if there is no picture or it is acceptable.
     */
    public static String checkSpacePicture(Picture picture, boolean privateSpace)
    {
        return picture == null || (picture.isWellFormed() && (picture.key() != null) == privateSpace) ? null : "The picture is malformed";
    }

    /**
     * Returns whether a picture may be an alias's, which is small and never sealed. Many of them show in one list, so
     * they are held to tighter bounds than the pictures of accounts and spaces.
     *
     * @param picture The picture.
     * @return True if it may.
     */
    public static boolean isAliasPicture(Picture picture)
    {
        return picture.isWellFormed() && picture.key() == null && picture.size() <= ProtocolConstant.MAX_ALIAS_PICTURE_SIZE.getValue();
    }

    /**
     * Checks an alias picture's bytes by their header, as {@link #checkImage} does, within the bounds of alias pictures,
     * which are stills.
     *
     * @param image The image.
     * @return The problem, or null if the header may be an alias picture's.
     */
    public static PictureProblem checkAliasImage(byte[] image)
    {
        if(image == null || image.length < 3 || image.length > ProtocolConstant.MAX_ALIAS_PICTURE_SIZE.getValue())
        {
            return PictureProblem.SIZE;
        }

        PictureProblem problem = checkImage(image);
        if(problem != null)
        {
            return problem;
        }

        JxlHeader.Info header = JxlHeader.parse(image);
        return header.width() > ProtocolConstant.MAX_ALIAS_PICTURE_DIMENSION.getValue() ? PictureProblem.DIMENSIONS : header.animated() ? PictureProblem.FRAMES : null;
    }

    /**
     * Names an image as a new picture.
     *
     * @param image The image.
     * @param key The key it is sealed with, for a private space; null otherwise.
     * @return The picture, under a new identifier.
     */
    public static Picture describe(byte[] image, byte[] key)
    {
        return new Picture(Uuids.generate(), Cryptography.hash(image), image.length, key);
    }

    /**
     * Seals a private space's picture under its own key, padded.
     *
     * @param picture The picture, with its key.
     * @param image The image.
     * @return The sealed image its origin holds.
     */
    public static byte[] seal(Picture picture, byte[] image)
    {
        return Cryptography.seal(picture.key(), SyncCryptography.pad(image), aad(picture));
    }

    /**
     * Opens a private space's picture.
     *
     * @param picture The picture, with its key.
     * @param sealed The sealed image.
     * @return The image.
     */
    public static byte[] open(Picture picture, byte[] sealed)
    {
        return SyncCryptography.unpad(Cryptography.unseal(picture.key(), sealed, aad(picture)));
    }

    /**
     * Binds a sealed picture to its identifier.
     */
    private static byte[] aad(Picture picture)
    {
        return LpWriter.label(DomainLabel.PICTURE).uuid(picture.pictureUuid()).toByteArray();
    }

    /**
     * Checks a picture's bytes by their header: a bare codestream, square, within the dimensions, no preview. This is
     * not a decode; it is what may be checked before one. An animation passes here: its frames and their durations
     * are in the frames themselves, so they are checked as it decodes ({@link #checkAnimation}).
     *
     * @param plaintext The picture's bytes.
     * @return The problem, or null if the header may be a picture's.
     */
    public static PictureProblem checkImage(byte[] plaintext)
    {
        JxlHeader.Info header = JxlHeader.parse(plaintext);
        if(header == null)
        {
            return PictureProblem.FORMAT;
        }

        if(header.width() != header.height())
        {
            return PictureProblem.INCORRECT_SIZE;
        }

        if(header.width() < ProtocolConstant.PICTURE_MIN_DIMENSION.getDefault() || header.width() > ProtocolConstant.MAX_PICTURE_DIMENSION.getValue())
        {
            return PictureProblem.DIMENSIONS;
        }

        return header.preview() ? PictureProblem.PREVIEW : null;
    }

    /**
     * Checks what a picture decoded to: its frames, one loop's duration and its pixels over all frames. Whoever decodes
     * a picture (the hosting server before it publishes it, a client before it shows it) counts frames as it decodes
     * and stops past these limits.
     *
     * @param frames The frames (1 for a still).
     * @param duration One loop's duration in milliseconds (0 for a still).
     * @param width The width in pixels.
     * @param height The height in pixels.
     * @return The problem, or null if the picture is within the limits.
     */
    public static PictureProblem checkAnimation(long frames, long duration, long width, long height)
    {
        if(frames < 1 || duration < 0 || width < 1 || height < 1)
        {
            return PictureProblem.UNDECODABLE;
        }

        if(frames > 1 && frames > ProtocolConstant.MAX_PICTURE_FRAMES.getValue())
        {
            return PictureProblem.FRAMES;
        }

        if(duration > ProtocolConstant.MAX_PICTURE_DURATION.getValue())
        {
            return PictureProblem.DURATION;
        }

        // Sides come from a header (at most 2^30 each), so their product fits; dividing keeps frames from overflowing it
        return frames > ProtocolConstant.MAX_PICTURE_PIXELS.getValue() / (width * height) ? PictureProblem.PIXELS : null;
    }
}
