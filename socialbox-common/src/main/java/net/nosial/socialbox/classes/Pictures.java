package net.nosial.socialbox.classes;

import net.nosial.socialbox.Protocol;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.server.ServerInfo;

import java.util.Locale;

public final class Pictures
{
    /**
     * Checks a picture's reference without its bytes.
     *
     * @param reference The reference.
     * @param expectedHost The domain the picture must be hosted on: the account's, the space's or the server's.
     * @param maxSize The hosting server's {@code max_picture_size}.
     * @return The problem, or null if the reference may be a picture.
     */
    public static PictureProblem checkReference(FileReference reference, String expectedHost, long maxSize)
    {
        if(reference == null || !reference.isWellFormed())
        {
            return PictureProblem.REFERENCE;
        }

        if(expectedHost == null || !reference.host().toLowerCase(Locale.ROOT).equals(expectedHost.toLowerCase(Locale.ROOT)))
        {
            return PictureProblem.HOST;
        }

        if(!Protocol.PICTURE_CONTENT_TYPE.equals(reference.contentType()))
        {
            return PictureProblem.CONTENT_TYPE;
        }

        if(reference.size() < 3 || reference.size() > maxSize || reference.size() >= reference.chunkSize())
        {
            return PictureProblem.SIZE;
        }

        return null;
    }

    /**
     * Checks the picture of a space's settings, as every member and the origin do when they replay its log: hosted on
     * the space's domain, of the right type, and within the protocol's bound on {@code max_picture_size} (the origin
     * applies its own, smaller value before it accepts the entry).
     *
     * @param picture The settings' picture, may be null.
     * @param spaceDomain The space's domain.
     * @return Why it is refused, null if there is no picture or it is acceptable.
     */
    public static String checkSpacePicture(FileReference picture, String spaceDomain)
    {
        if(picture == null)
        {
            return null;
        }

        PictureProblem problem = checkReference(picture, spaceDomain, ServerProperty.MAX_PICTURE_SIZE.getMaximum());
        return problem == null ? null : "The picture cannot be used (" + problem.getName() + ")";
    }

    /**
     * Checks a picture's reference against the information of the server hosting it.
     *
     * @param reference The reference.
     * @param host The hosting server's information.
     * @return The problem, or null if the reference may be a picture.
     */
    public static PictureProblem checkReference(FileReference reference, ServerInfo host)
    {
        return checkReference(reference, host.domain(), host.getProperty(ServerProperty.MAX_PICTURE_SIZE));
    }

    /**
     * Checks a picture's bytes by their header: a bare codestream, square, within the dimensions, no preview. This is
     * not a decode; it is what may be checked before one. An animation passes here: its frames and their durations
     * are in the frames themselves, so they are checked as it decodes ({@link #checkAnimation}).
     *
     * @param plaintext The picture's bytes.
     * @param maxDimension The hosting server's {@code max_picture_dimension}.
     * @return The problem, or null if the header may be a picture's.
     */
    public static PictureProblem checkImage(byte[] plaintext, long maxDimension)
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

        if(header.width() < ProtocolConstant.PICTURE_MIN_DIMENSION.getDefault() || header.width() > maxDimension)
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
     * @param maxFrames The hosting server's {@code max_picture_frames}.
     * @param maxDuration The hosting server's {@code max_picture_duration}.
     * @param maxPixels The hosting server's {@code max_picture_pixels}.
     * @return The problem, or null if the picture is within the limits.
     */
    public static PictureProblem checkAnimation(long frames, long duration, long width, long height, long maxFrames, long maxDuration, long maxPixels)
    {
        if(frames < 1 || duration < 0 || width < 1 || height < 1)
        {
            return PictureProblem.UNDECODABLE;
        }

        if(frames > 1 && frames > maxFrames)
        {
            return PictureProblem.FRAMES;
        }

        if(duration > maxDuration)
        {
            return PictureProblem.DURATION;
        }

        // Sides come from a header (at most 2^30 each), so their product fits; dividing keeps frames from overflowing it
        return frames > maxPixels / (width * height) ? PictureProblem.PIXELS : null;
    }

    /**
     * Checks what a picture decoded to against the information of the server hosting it, as a viewer does. Pixels over
     * all frames stay within the smaller of the server's limit and the protocol default, so a server's word never makes
     * a viewer decode more. A viewer may still show the first frame of a larger one.
     *
     * @param frames The frames (1 for a still).
     * @param duration One loop's duration in milliseconds (0 for a still).
     * @param width The width in pixels.
     * @param height The height in pixels.
     * @param host The hosting server's information.
     * @return The problem, or null if the picture is within the limits.
     */
    public static PictureProblem checkAnimation(long frames, long duration, long width, long height, ServerInfo host)
    {
        return checkAnimation(frames, duration, width, height, host.getProperty(ServerProperty.MAX_PICTURE_FRAMES),
                host.getProperty(ServerProperty.MAX_PICTURE_DURATION), viewerLimit(host, ServerProperty.MAX_PICTURE_PIXELS));
    }

    /**
     * Returns the limit a viewer should apply for the specified server property, capped at the protocol default.
     *
     * @param host The hosting server's information.
     * @param property The server property whose limit is being read.
     * @return The smaller of the server's advertised property value and the property's default value.
     */
    private static long viewerLimit(ServerInfo host, ServerProperty property)
    {
        return Math.min(host.getProperty(property), property.getDefault());
    }

    /**
     * Checks a picture's bytes against the information of the server hosting it.
     *
     * @param plaintext The picture's bytes.
     * @param host The hosting server's information.
     * @return The problem, or null if the header may be a picture's.
     */
    public static PictureProblem checkImage(byte[] plaintext, ServerInfo host)
    {
        return checkImage(plaintext, host.getProperty(ServerProperty.MAX_PICTURE_DIMENSION));
    }
}
