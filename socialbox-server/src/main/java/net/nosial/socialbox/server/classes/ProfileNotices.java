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

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.objects.AccountRow;

import java.util.UUID;

public final class ProfileNotices
{
    /**
     * Announces a change of an account's profile, once the current transaction committed. Call it in the transaction of the
     * change, so none is left without its notice.
     *
     * @param accountUuid The account.
     * @param privacy Who may see what changed.
     */
    public static void changed(UUID accountUuid, PrivacyState privacy)
    {
        AccountRow account = AccountManager.getAccount(accountUuid);
        if(account == null)
        {
            return;
        }

        if(privacy != PrivacyState.PRIVATE)
        {
            int isPublic = privacy == PrivacyState.PUBLIC ? 1 : 0;
            DatabaseConnection.update("""
                    INSERT INTO account_state (account_uuid, profile_modseq, contact_modseq)
                    VALUES (?, ?, 1)
                    ON DUPLICATE KEY UPDATE profile_modseq=profile_modseq+VALUES(profile_modseq), contact_modseq=contact_modseq+1
                    """, accountUuid, isPublic);
            UpdateHub.changedAfterCommit(topic(UpdateStreams.CONTACT_PREFIX, account.getAddress()));
            if(privacy == PrivacyState.PUBLIC)
            {
                UpdateHub.changedAfterCommit(topic(UpdateStreams.PROFILE_PREFIX, account.getAddress()));
            }
        }

        DatabaseConnection.afterCommit(new OwnNotice(accountUuid, EventType.PROFILE_CHANGED));
    }

    /**
     * Tells an account's own sessions that its settings changed, once the current transaction committed.
     *
     * @param accountUuid The account.
     */
    public static void settingsChanged(UUID accountUuid)
    {
        DatabaseConnection.afterCommit(new OwnNotice(accountUuid, EventType.SETTINGS_CHANGED));
    }

    /**
     * Ends whatever follows an account's profile, once the current transaction committed, after a pass or its being
     * discoverable may have stopped counting. Whoever still may follow it subscribes again. Call it after the caches that
     * decide who may are dropped.
     *
     * @param address The account.
     */
    public static void end(PeerAddress address)
    {
        DatabaseConnection.afterCommit(new End(address));
    }

    /**
     * Returns the topic that wakes a profile stream.
     *
     * @param prefix The stream's prefix.
     * @param address The account.
     * @return The topic.
     */
    public static String topic(String prefix, PeerAddress address)
    {
        return prefix + address;
    }

    private record OwnNotice(UUID accountUuid, EventType type) implements Runnable
    {
        @Override
        public void run()
        {
            EventJournal.publish(this.accountUuid, this.type, null);
        }
    }

    private record End(PeerAddress address) implements Runnable
    {
        @Override
        public void run()
        {
            UpdateHub.end(topic(UpdateStreams.PROFILE_PREFIX, this.address));
            UpdateHub.end(topic(UpdateStreams.CONTACT_PREFIX, this.address));
        }
    }
}
