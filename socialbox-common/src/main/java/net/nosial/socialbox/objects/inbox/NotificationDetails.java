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

package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.enums.boards.BoardItemType;
import net.nosial.socialbox.enums.spaces.SpaceRole;

import java.util.List;

/**
 * The values of what a notification's category says happened, so clients word it in their own language.
 *
 * @param role The role offered or given, null if none.
 * @param until When a ban or mute ends (ms), 0 for never.
 * @param itemType The type of board item it is about, null if none.
 * @param report The report it tells of, null if none.
 */
public record NotificationDetails(SpaceRole role, long until, BoardItemType itemType, ReportDetails report)
{
    /**
     * Returns the details of a role.
     *
     * @param role The role.
     * @return The details.
     */
    public static NotificationDetails role(SpaceRole role)
    {
        return new NotificationDetails(role, 0, null, null);
    }

    /**
     * Returns the details of a restriction's end.
     *
     * @param until When it ends (ms), 0 for never.
     * @return The details.
     */
    public static NotificationDetails until(long until)
    {
        return new NotificationDetails(null, until, null, null);
    }

    /**
     * Returns whether the details are within their bounds.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.until >= 0 && (this.report == null || this.report.isWellFormed());
    }

    /**
     * What a report's reviewers are told.
     *
     * @param reason The reported reason, by its name.
     * @param reporters The reporters counted so far.
     * @param note What the reporter wrote, null if nothing.
     * @param known What an outside report database knows of the subject.
     */
    public record ReportDetails(String reason, long reporters, String note, List<KnownEntity> known)
    {
        public static final int MAX_KNOWN = 10;

        public ReportDetails
        {
            known = known == null ? List.of() : List.copyOf(known);
        }

        private boolean isWellFormed()
        {
            return this.reason != null && this.reason.length() <= NotificationContent.MAX_CATEGORY && this.reporters >= 1 && this.known.size() <= MAX_KNOWN &&
                    (this.note == null || this.note.length() <= NotificationContent.MAX_TEXT);
        }
    }

    /**
     * What an outside report database knows of an account or a server.
     *
     * @param entity The account or the server, as the database names it.
     * @param blacklists The types of its active blacklistings, as the database names them.
     * @param suggested The action the database suggests, by its name there, null if none.
     */
    public record KnownEntity(String entity, List<String> blacklists, String suggested)
    {
        public KnownEntity
        {
            blacklists = blacklists == null ? List.of() : List.copyOf(blacklists);
        }
    }
}
