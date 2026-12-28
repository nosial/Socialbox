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

import net.nosial.socialbox.enums.CleanupScope;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.CleanupResult;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.managers.SyncManager;
import net.nosial.socialbox.server.objects.AccountRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public final class Cleanup
{
    private static final Logger log = LoggerFactory.getLogger(Cleanup.class);

    /**
     * Cleans up scopes of a local account.
     *
     * @param peer The account.
     * @param scopes The scopes, each once.
     * @return What each scope freed, and the usage afterwards.
     */
    public static CleanupResult account(AccountRow peer, List<CleanupScope> scopes)
    {
        List<CleanupResult.Freed> freed = new ArrayList<>(scopes.size());
        for(CleanupScope scope : scopes)
        {
            long[] result = {0, 0};
            try
            {
                result = switch(scope)
                {
                    case INBOX -> enabled(FunctionSet.INBOX) ? InboxManager.release(peer.uuid()) : result;
                    case DIRECT -> enabled(FunctionSet.CHATS) ? DirectChatManager.release(peer.uuid()) : result;
                    case SYNC -> new long[]{0, SyncManager.compact(peer.uuid(), false)};
                    case FILES -> enabled(FunctionSet.FILES) ? FileManager.releaseOrphans(peer.uuid()) : result;
                    case UNKNOWN -> result;
                };
            }
            catch(RuntimeException e)
            {
                log.error("Cleanup of {} for {} failed", scope.getName(), peer.uuid(), e);
            }

            freed.add(new CleanupResult.Freed(scope.getName(), result[0], result[1]));
        }

        return new CleanupResult(freed, Usage.local(peer.uuid(), peer.getAddress()));
    }

    /**
     * Returns whether this server runs a function set.
     *
     * @param set The function set.
     * @return True if it does.
     */
    private static boolean enabled(FunctionSet set)
    {
        return Configuration.getCapabilitiesConfiguration().isEnabled(set);
    }
}
