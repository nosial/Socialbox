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

import net.nosial.socialbox.enums.inbox.InboxCategory;

/**
 * Which categories of incoming messages an account accepts. These are server-side properties of the account, like its
 * profile fields. Its server refuses deliveries of a category turned off ({@code RECIPIENT_REJECTED}) before storing
 * anything, and every session of the account sees the same settings. {@link InboxCategory#SYSTEM} messages are always
 * accepted, and the account's own copies of what it sends are never refused.
 * <p>
 * Where accepted messages are filed, and which senders are blocked, are the account's sealed preferences, which no
 * server sees.
 *
 * @param message Whether regular mail is accepted.
 * @param share Whether shared things (files, contacts, spaces) are accepted.
 * @param invitation Whether invitations are accepted.
 * @param notification Whether notifications are accepted.
 * @param retention How long mail every active device of the account archived stays on the server (ms); 0 keeps it until
 *                  deleted (within quota).
 * @param bots Whether mail from bots is accepted; refused before anything is stored when off.
 */
public record InboxSettings(boolean message, boolean share, boolean invitation, boolean notification, long retention, boolean bots)
{
    public static final long DEFAULT_RETENTION = 30L * 86_400_000;
    public static final InboxSettings DEFAULT = new InboxSettings(true, true, true, true);

    /**
     * Creates settings with the default retention.
     *
     * @param message Whether regular mail is accepted.
     * @param share Whether shared things (files, contacts, spaces) are accepted.
     * @param invitation Whether invitations are accepted.
     * @param notification Whether notifications are accepted.
     */
    public InboxSettings(boolean message, boolean share, boolean invitation, boolean notification)
    {
        this(message, share, invitation, notification, DEFAULT_RETENTION, true);
    }

    /**
     * Settings that accept bots.
     *
     * @param message Whether mail is accepted.
     * @param share Whether shared things are accepted.
     * @param invitation Whether invitations are accepted.
     * @param notification Whether notifications are accepted.
     * @param retention How long archived mail stays (ms).
     */
    public InboxSettings(boolean message, boolean share, boolean invitation, boolean notification, long retention)
    {
        this(message, share, invitation, notification, retention, true);
    }

    /**
     * Returns whether a category is accepted.
     *
     * @param category The category.
     * @return True if accepted; unknown categories never are.
     */
    public boolean accepts(InboxCategory category)
    {
        return switch(category)
        {
            case MESSAGE -> this.message;
            case SHARE -> this.share;
            case INVITATION -> this.invitation;
            case NOTIFICATION -> this.notification;
            case SYSTEM, ALERT -> true;
            case UNKNOWN -> false;
        };
    }

    /**
     * Returns the settings as a bit set over the switchable categories, as servers store them.
     *
     * @return The bits.
     */
    public int toBits()
    {
        return (this.message ? 1 : 0) | (this.share ? 2 : 0) | (this.invitation ? 4 : 0) | (this.notification ? 8 : 0) | (this.bots ? 0 : 16);
    }

    /**
     * Returns settings from their bit set.
     *
     * @param bits The bits.
     * @return The settings.
     */
    public static InboxSettings fromBits(int bits)
    {
        return fromBits(bits, DEFAULT_RETENTION);
    }

    /**
     * Returns the settings of a bit set and a retention.
     *
     * @param bits The bits.
     * @param retention How long archived mail stays (ms), 0 until deleted.
     * @return The settings.
     */
    public static InboxSettings fromBits(int bits, long retention)
    {
        return new InboxSettings((bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0, retention, (bits & 16) == 0);
    }
}
