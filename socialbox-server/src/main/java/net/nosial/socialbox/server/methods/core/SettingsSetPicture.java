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

package net.nosial.socialbox.server.methods.core;

import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.annotations.RpcMethod;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ProfileNotices;
import net.nosial.socialbox.server.classes.managers.PictureManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;
import net.nosial.socialbox.server.interfaces.MethodInterface;

@RateLimit(scope = RateLimitScope.ACCOUNT, permits = 10, seconds = 60)
@RpcMethod(StandardMethod.SETTINGS_SET_PICTURE)
public final class SettingsSetPicture implements MethodInterface<CoreMethods.SettingsSetPicture, Picture>
{
    @Override
    public Picture execute(RequestContext context, CoreMethods.SettingsSetPicture parameters)
    {
        PictureManager.requireValid(parameters.image());
        Picture picture = Pictures.describe(parameters.image(), null);
        DatabaseConnection.transaction(() ->
        {
            PictureManager.set(context.getAddress().toString(), picture, parameters.image());
            ProfileNotices.changed(context.requireAccount().uuid(), PrivacyState.PUBLIC);
        });
        return picture;
    }
}
