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

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.enums.ServerLimit;

import java.util.List;
import java.util.Map;

public final class Announcements
{
    private static final String LAST = "announced";
    private static final int BATCH = 1_000;

    /**
     * Sends an announcement to every active local account that is no bot.
     *
     * @param title The title in plain text.
     * @param text The text in plain text.
     * @param record Records the announcement, in the transaction that claims it.
     * @throws SocialboxException With RATE_LIMITED if the last one is too recent.
     */
    public static void send(String title, String text, Runnable record)
    {
        DatabaseConnection.transaction(() ->
        {
            claim(System.currentTimeMillis());
            record.run();
        });
        NotificationCategory category = NotificationCategory.ACCOUNT_ANNOUNCEMENT;
        String after = "";
        List<String> usernames;
        do
        {
            usernames = DatabaseConnection.query("SELECT username FROM accounts WHERE status=? AND username>? ORDER BY username LIMIT ?",
                    resultSet -> resultSet.getString("username"), AccountStatus.ACTIVE, after, BATCH);
            for(String username : usernames)
            {
                after = username;
                if(!PeerAddress.isBotUsername(username))
                {
                    Notifications.notify(new PeerAddress(username, ServerIdentity.getDomain()), List.of(), category.getName(), category, title, text, null, null, null);
                }
            }
        }
        while(usernames.size() == BATCH);
    }

    /**
     * Takes the turn for an announcement. Two closer together than the notification window would share one message, and
     * the first one's text would be lost.
     *
     * @param now The current time (ms).
     * @throws SocialboxException With RATE_LIMITED if the last announcement is too recent.
     */
    private static void claim(long now)
    {
        long shortest = Configuration.getLimitsConfiguration().get(ServerLimit.NOTIFICATIONS_DELAY) + Configuration.getLimitsConfiguration().get(ServerLimit.NOTIFICATIONS_WINDOW);
        long interval = Math.max(shortest, Configuration.getLimitsConfiguration().get(ServerLimit.ANNOUNCEMENTS_INTERVAL));
        DatabaseConnection.update("INSERT IGNORE INTO database_metadata (name, value) VALUES (?, '0')", LAST);
        if(DatabaseConnection.update("UPDATE database_metadata SET value=? WHERE name=? AND CAST(value AS UNSIGNED)<=?", String.valueOf(now), LAST,
                now - interval) == 0)
        {
            long last = Long.parseLong(DatabaseConnection.getMetadata(LAST));
            throw new SocialboxException(StandardError.RATE_LIMITED, "The last announcement is too recent",
                    Map.of(SocialboxException.RETRY_AFTER, Math.max(1, (last + interval - now + 999) / 1000)));
        }
    }
}
