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

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.objects.chats.DirectPull;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.UpdateHub;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.interfaces.UpdateStreamProviderInterface;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.ArrayList;
import java.util.Set;

public final class DirectStream implements UpdateStreamProviderInterface
{
    @Override
    public boolean accepts(String stream)
    {
        return UpdateStreams.DIRECT.equals(stream);
    }

    @Override
    public String open(SessionRow session, UpdateCursor cursor, String method)
    {
        return UpdateHub.topic(UpdateStreams.DIRECT, OwnStreams.requireAccount(session));
    }

    @Override
    public long head(SessionRow session, String stream)
    {
        return DirectChatManager.head(OwnStreams.requireAccount(session));
    }

    @Override
    public UpdatePage read(SessionRow session, String stream, long after, int limit, Set<String> types)
    {
        DirectPull pull = DirectChatManager.pull(OwnStreams.requireAccount(session), after, limit);
        return new UpdatePage(stream, after, new ArrayList<>(pull.envelopes()), Math.max(after, pull.cursor()), pull.more(), false, pull.floor(), null);
    }
}
