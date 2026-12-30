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

import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.UsageEntry;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.managers.PictureManager;
import net.nosial.socialbox.server.classes.managers.SyncManager;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class Usage
{
    /**
     * Reports a local account's usage, covering its stores, its files (with what it uploaded into each container), and
     * the public spaces of this server it owns.
     *
     * @param accountUuid The account.
     * @param address Its address.
     * @return The entries.
     */
    public static List<UsageEntry> local(UUID accountUuid, PeerAddress address)
    {
        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        List<UsageEntry> entries = new ArrayList<>();
        long[] sync = SyncManager.usage(accountUuid);
        entries.add(new UsageEntry("sync", sync[1], limits.get(ServerLimit.SYNC_MAX_BYTES), sync[0], limits.get(ServerLimit.SYNC_MAX_RECORDS)));
        if(enabled(FunctionSet.FILES))
        {
            Long[] files = DatabaseConnection.queryOne("SELECT files, files_bytes FROM account_state WHERE account_uuid=?",
                    resultSet -> new Long[]{resultSet.getLong("files"), resultSet.getLong("files_bytes")}, accountUuid);
            entries.add(new UsageEntry("files", files == null ? 0 : files[1], limits.get(ServerLimit.FILES_MAX_BYTES), files == null ? 0 : files[0],
                    limits.get(ServerLimit.FILES_MAX_FILES)));
            entries.addAll(DatabaseConnection.query("""
                    SELECT container, COUNT(*) AS files, IFNULL(SUM(sealed_size), 0) AS bytes
                    FROM files
                    WHERE owner_account_uuid=? AND container IS NOT NULL AND status<>'deleted'
                    GROUP BY container
                    ORDER BY container LIMIT 1000
                    """, resultSet -> new UsageEntry("files/" + resultSet.getString("container"), resultSet.getLong("bytes"), 0, resultSet.getLong("files"), 0),
                    accountUuid));
        }

        if(enabled(FunctionSet.INBOX))
        {
            long[] inbox = InboxManager.usage(accountUuid);
            entries.add(new UsageEntry("inbox", inbox[1], limits.get(ServerLimit.INBOX_MAX_BYTES), inbox[0], limits.get(ServerLimit.INBOX_MAX_ITEMS)));
        }

        if(enabled(FunctionSet.CHATS))
        {
            entries.add(new UsageEntry("direct", DirectChatManager.bytes(accountUuid), limits.get(ServerLimit.CHATS_RELAY_MAX_BYTES), 0, 0));
        }

        if(address != null && address.isBot())
        {
            long[] pictures = PictureManager.aliasUsage(address);
            entries.add(new UsageEntry("pictures", pictures[1], limits.get(ServerLimit.BOTS_MAX_PICTURE_BYTES), pictures[0], 0));
        }

        entries.addAll(owned(address));
        return entries;
    }

    /**
     * Reports the public spaces of this server an account owns and the bytes each is charged (files uploaded by other
     * domains for boards; messages and such files for group chats). Accounts of every domain may ask, for their own
     * spaces.
     *
     * @param address The account.
     * @return The entries.
     */
    public static List<UsageEntry> owned(PeerAddress address)
    {
        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        List<UsageEntry> entries = new ArrayList<>();
        if(address == null)
        {
            return entries;
        }

        if(enabled(FunctionSet.BOARDS))
        {
            entries.addAll(DatabaseConnection.query("SELECT address, bytes, posts FROM boards WHERE owner=? ORDER BY address LIMIT 1000", resultSet ->
                    new UsageEntry(resultSet.getString("address"), resultSet.getLong("bytes"), limits.get(ServerLimit.BOARDS_MAX_BYTES),
                            resultSet.getLong("posts"), 0), address));
        }

        if(enabled(FunctionSet.CHATS))
        {
            entries.addAll(DatabaseConnection.query("SELECT address, bytes FROM chats WHERE owner=? ORDER BY address LIMIT 1000", resultSet ->
                    new UsageEntry(resultSet.getString("address"), resultSet.getLong("bytes"), limits.get(ServerLimit.CHATS_MAX_HISTORY_BYTES), 0, 0),
                    address));
        }

        return entries;
    }

    /**
     * Reports a private space's usage, for its administrators and owner (who prove their key).
     *
     * @param space The space's address.
     * @param board Whether it is a board (otherwise a group chat).
     * @return The entry.
     */
    public static UsageEntry space(String space, boolean board)
    {
        Long bytes = DatabaseConnection.queryOne("SELECT bytes FROM spaces WHERE address=?", resultSet -> resultSet.getLong("bytes"), space);
        long limit = Configuration.getLimitsConfiguration().get(board ? ServerLimit.BOARDS_MAX_PRIVATE_BYTES : ServerLimit.CHATS_MAX_HISTORY_BYTES);
        return new UsageEntry(space, bytes == null ? 0 : bytes, limit, 0, 0);
    }

    /**
     * Returns whether the given function set is enabled in the current capabilities configuration.
     *
     * @param set The function set to check.
     * @return true if the function set is enabled; false otherwise.
     */
    private static boolean enabled(FunctionSet set)
    {
        return Configuration.getCapabilitiesConfiguration().isEnabled(set);
    }
}
