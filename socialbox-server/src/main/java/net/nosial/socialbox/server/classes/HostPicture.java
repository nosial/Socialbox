package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.classes.managers.PictureManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class HostPicture
{
    private static final Logger log = LoggerFactory.getLogger(HostPicture.class);

    /**
     * Brings the host picture in line with the configuration.
     *
     * @throws IllegalStateException If the configured image cannot be read or is not a valid picture.
     */
    public static void sync()
    {
        PeerAddress host = PeerAddress.host(ServerIdentity.getDomain());
        Path configured = Configuration.getInstanceConfiguration().picture();
        if(configured == null || !Configuration.getPicturesConfiguration().enabled())
        {
            if(PictureManager.clear(host.toString()))
            {
                log.info("Removed the server's display picture");
            }

            return;
        }

        byte[] image;

        try
        {
            long size = Files.size(configured);
            if(size > ProtocolConstant.MAX_PICTURE_SIZE.getValue())
            {
                throw new IllegalStateException("instance.picture is larger than any display picture may be");
            }

            image = Files.readAllBytes(configured);
        }
        catch(IOException e)
        {
            throw new IllegalStateException("Cannot read instance.picture " + configured + ": " + e.getMessage(), e);
        }

        Picture current = PictureManager.get(host.toString());
        if(current != null && current.matches(image))
        {
            return;
        }

        PictureProblem problem = PictureManager.check(image);
        if(problem != null)
        {
            throw new IllegalStateException("instance.picture " + configured + " cannot be a display picture (" + problem.getName() + ")");
        }

        PictureManager.set(host.toString(), Pictures.describe(image, null), image);
        ServerIdentity.invalidate();
        log.info("Set the server's display picture from {}", configured);
    }
}
