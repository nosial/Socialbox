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
        if(configured == null || !PictureDecoder.isEnabled())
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
