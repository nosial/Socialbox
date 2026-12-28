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

package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.enums.inbox.SharedCategory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Where each category of incoming message is filed, a record of the sealed {@code inbox.preferences} collection, so every
 * session of the account files alike and no server learns it. A message without a state record of its own lives in
 * the folder its contact's rule names, or else the folder of its category; moving it records its own state.
 *
 * @param routing The folder of each category, by category name; categories left out go to their default folder.
 */
public record InboxPreferences(Map<String, UUID> routing)
{
    public static final InboxPreferences DEFAULT = new InboxPreferences(Map.of());
    private static final String SHARED_PREFIX = "share:";

    /**
     * Normalizes the map.
     */
    public InboxPreferences
    {
        routing = routing == null ? Map.of() : Map.copyOf(routing);
    }

    /**
     * Returns the folder a category is filed in.
     *
     * @param category The category.
     * @return The folder id.
     */
    public UUID folderFor(InboxCategory category)
    {
        UUID folder = category == null ? null : this.routing.get(category.getName());
        return folder != null ? folder : defaultFolder(category);
    }

    /**
     * Returns these preferences with one category filed elsewhere.
     *
     * @param category The category.
     * @param folderUuid The folder, null for the category's default.
     * @return The new preferences.
     */
    public InboxPreferences withRoute(InboxCategory category, UUID folderUuid)
    {
        Map<String, UUID> routing = new LinkedHashMap<>(this.routing);
        if(folderUuid == null || folderUuid.equals(defaultFolder(category)))
        {
            routing.remove(category.getName());
        }
        else
        {
            routing.put(category.getName(), folderUuid);
        }

        return new InboxPreferences(routing);
    }

    /**
     * Returns the folder a shared category is filed in, which is the folder the account chose for it, otherwise Shared.
     *
     * @param category The shared category.
     * @return The folder.
     */
    public UUID folderForShared(SharedCategory category)
    {
        UUID folder = category == null ? null : this.routing.get(SHARED_PREFIX + category.getName());
        return folder != null ? folder : MailFolder.SHARED;
    }

    /**
     * Returns these preferences with a shared category filed in a folder of the account's (for example a subfolder
     * of Shared for files); null files it in Shared again.
     *
     * @param category The shared category.
     * @param folderUuid The folder, null for Shared.
     * @return The preferences.
     */
    public InboxPreferences withSharedRoute(SharedCategory category, UUID folderUuid)
    {
        Map<String, UUID> routing = new LinkedHashMap<>(this.routing);
        if(folderUuid == null || MailFolder.SHARED.equals(folderUuid))
        {
            routing.remove(SHARED_PREFIX + category.getName());
        }
        else
        {
            routing.put(SHARED_PREFIX + category.getName(), folderUuid);
        }

        return new InboxPreferences(routing);
    }

    /**
     * Returns the default folder for an inbox category.
     *
     * @param category The category, or null for the inbox.
     * @return The default folder id for the category.
     */
    public static UUID defaultFolder(InboxCategory category)
    {
        if(category == null)
        {
            return MailFolder.INBOX;
        }

        return switch(category)
        {
            case NOTIFICATION -> MailFolder.NOTIFICATIONS;
            case INVITATION -> MailFolder.INVITATIONS;
            case SHARE -> MailFolder.SHARED;
            default -> MailFolder.INBOX;
        };
    }
}
