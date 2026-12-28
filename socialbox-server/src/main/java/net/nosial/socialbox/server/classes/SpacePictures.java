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

import net.nosial.socialbox.classes.SpaceRoles;
import net.nosial.socialbox.enums.PictureProblem;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceSettingsInterface;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.spaces.SpaceState;
import net.nosial.socialbox.server.classes.managers.PictureManager;

import java.util.List;
import java.util.Objects;

public final class SpacePictures
{
    /**
     * Refuses a new space that names a picture. It is set once the space exists.
     *
     * @param settings The settings the space is created with, may be null.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS.
     */
    public static void requireNone(SpaceSettingsInterface settings)
    {
        if(settings != null && settings.picture() != null)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A space's picture is set after it is created");
        }
    }

    /**
     * Checks the new picture the entries name, if any. Call before taking the space's lock, because it decodes the
     * image. The signer's permission is checked first, so nobody else makes the server decode anything.
     *
     * @param space The space's address.
     * @param state The space's state.
     * @param signer The account appending.
     * @param settings The settings of the entries, in order.
     * @param image The image sent with the entries, null if none.
     * @throws SocialboxException With FORBIDDEN, PICTURE_INVALID, FEATURE_DISABLED or RATE_LIMITED.
     */
    public static void verifyNew(String space, SpaceState<?, ?, ?> state, PeerAddress signer, List<? extends SpaceSettingsInterface> settings, byte[] image)
    {
        Picture current = PictureManager.get(space);
        Picture added = null;
        for(Picture picture : settings.stream().map(SpaceSettingsInterface::picture).filter(Objects::nonNull).toList())
        {
            if(Objects.equals(picture, current) || Objects.equals(picture, added))
            {
                continue;
            }

            if(added != null)
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "One call sets at most one new picture");
            }

            added = picture;
        }

        if(added == null)
        {
            if(image != null)
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "No entry names the image");
            }

            return;
        }

        if(!SpaceRoles.has(state, signer, SpacePermission.SETTINGS))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Not allowed to change the settings");
        }

        if(image == null || !added.matches(image))
        {
            throw PictureManager.refusal(PictureProblem.HASH);
        }

        PictureManager.requireValid(image);
    }

    /**
     * Makes the space's picture the one its settings name, inside the transaction that stores its entries.
     *
     * @param space The space's address.
     * @param picture The picture its settings now name, null for none.
     * @param image The checked image sent with the entries, null if none.
     */
    public static void apply(String space, Picture picture, byte[] image)
    {
        if(picture == null)
        {
            PictureManager.clear(space);
        }
        else if(!PictureManager.isCurrent(space, picture.pictureUuid(), picture.hash()))
        {
            if(image == null || !picture.matches(image))
            {
                throw PictureManager.refusal(PictureProblem.HASH);
            }

            PictureManager.set(space, picture, image);
        }
    }
}
