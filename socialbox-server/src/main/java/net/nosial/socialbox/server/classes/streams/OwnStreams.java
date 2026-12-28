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

package net.nosial.socialbox.server.classes.streams;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.ArrayList;
import java.util.UUID;

final class OwnStreams
{
    /**
     * Returns the local account of a session, which only its own sessions may follow.
     *
     * @param session The session.
     * @return The account.
     */
    static UUID requireAccount(SessionRow session)
    {
        if(session.getAccountUuid() == null || !session.isAuthenticated())
        {
            throw new SocialboxException(StandardError.METHOD_NOT_ALLOWED, "Only an account's own sessions follow its streams");
        }

        return session.getAccountUuid();
    }

    /**
     * Turns a cursor page into an update page.
     *
     * @param stream The stream.
     * @param after The position read after.
     * @param page The cursor page.
     * @return The update page.
     */
    static UpdatePage page(String stream, long after, CursorPage<?> page)
    {
        return new UpdatePage(stream, after, new ArrayList<>(page.items()), page.reset() ? page.cursor() : Math.max(after, page.cursor()), page.more(),
                page.reset(), null, null);
    }
}
