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

package net.nosial.socialbox.server.enums;

import java.util.List;

public enum DatabaseTable
{
    DATABASE_METADATA("database_metadata.sql"),
    ACCOUNTS("accounts.sql"),
    ACCOUNT_LOG("account_log.sql"),
    ACCOUNT_LOG_VOID("account_log_void.sql"),
    ACCOUNT_RECEIPTS("account_receipts.sql"),
    PEER_INFORMATION("peer_information.sql"),
    AUTHENTICATION_FACTORS("authentication_factors.sql"),
    ACCOUNT_STATE("account_state.sql"),
    SESSIONS("sessions.sql"),
    SYNC_RECORDS("sync_records.sql"),
    SESSION_KEYS("session_keys.sql"),
    HOST_KEYS("host_keys.sql"),
    ACCOUNT_PINS("account_pins.sql"),
    FILES("files.sql"),
    FILE_GRANTS("file_grants.sql"),
    BOARDS("boards.sql"),
    SPACE_LOG("space_log.sql"),
    SPACE_SIGNERS("space_signers.sql"),
    BOARD_ITEMS("board_items.sql"),
    BOARD_VOTES("board_votes.sql"),
    BOARD_WATCHERS("board_watchers.sql"),
    SPACES("spaces.sql"),
    SPACE_EPOCHS("space_epochs.sql"),
    SPACE_RECORDS("space_records.sql"),
    SPACE_SLOTS("space_slots.sql"),
    NOTIFICATION_MUTES("notification_mutes.sql"),
    CHATS("chats.sql"),
    CHAT_MEMBERS("chat_members.sql"),
    CHAT_MESSAGES("chat_messages.sql"),
    CHAT_REACTIONS("chat_reactions.sql"),
    DIRECT_CHATS("direct_chats.sql"),
    ROOT_CHAIN("root_chain.sql"),
    CONTAINER_REFS("container_refs.sql"),
    PICTURES("pictures.sql"),
    BOTS("bots.sql"),
    BLOCKS("blocks.sql"),
    GRANT_REVOCATIONS("grant_revocations.sql"),
    TRANSPARENCY_EPOCHS("transparency_epochs.sql"),
    TRANSPARENCY_HEADS("transparency_heads.sql"),
    MANAGEMENT_LOG("management_log.sql"),
    ACCOUNT_ERASURES("account_erasures.sql"),
    NAME_HOLDS("name_holds.sql"),
    INVITATIONS("invitations.sql"),
    INVITATION_CLAIMS("invitation_claims.sql"),
    INVITATION_COUNTS("invitation_counts.sql"),
    SERVER_BLOCKS("server_blocks.sql"),
    ADMINISTRATORS("administrators.sql");

    private final String resource;

    DatabaseTable(String resource)
    {
        this.resource = resource;
    }

    /**
     * Returns the resource path of the table definition.
     *
     * @return The resource path.
     */
    public String getResourcePath()
    {
        return "/database/" + this.resource;
    }

    /**
     * Returns the table's name, which its definition file is named after.
     *
     * @return The name.
     */
    public String getTableName()
    {
        return this.resource.substring(0, this.resource.length() - ".sql".length());
    }

    /**
     * Returns the tables in creation order.
     *
     * @return The ordered tables.
     */
    public static List<DatabaseTable> getOrderedTables()
    {
        return List.of(values());
    }
}
