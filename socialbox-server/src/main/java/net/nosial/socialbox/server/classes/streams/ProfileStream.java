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
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ProfileNotices;
import net.nosial.socialbox.server.classes.Reach;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.interfaces.UpdateStreamProviderInterface;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ProfileStream implements UpdateStreamProviderInterface
{
    @Override
    public boolean accepts(String stream)
    {
        return UpdateStreams.isProfile(stream);
    }

    @Override
    public String open(SessionRow session, UpdateCursor cursor, String method)
    {
        PeerAddress address = address(cursor.stream());
        boolean contact = isContact(cursor.stream());
        Reach.require(session, address, contact ? Reach.Access.CONTACTS : Reach.Access.PUBLIC, cursor.pass(), null, null);
        return ProfileNotices.topic(contact ? UpdateStreams.CONTACT_PREFIX : UpdateStreams.PROFILE_PREFIX, address);
    }

    @Override
    public long head(SessionRow session, String stream)
    {
        return this.heads(session, List.of(stream)).get(stream);
    }

    @Override
    public Map<String, Long> heads(SessionRow session, List<String> streams)
    {
        Map<String, UUID> accounts = new HashMap<>();
        for(String stream : streams)
        {
            AccountRow account = AccountManager.getAccountByUsername(address(stream).username());
            if(account != null)
            {
                accounts.put(stream, account.uuid());
            }
        }

        Map<UUID, long[]> positions = new HashMap<>();
        if(!accounts.isEmpty())
        {
            DatabaseConnection.query("SELECT account_uuid, profile_modseq, contact_modseq FROM account_state WHERE account_uuid IN (" +
                    DatabaseConnection.placeholders(accounts.size()) + ")", resultSet -> positions.put(DatabaseConnection.uuid(resultSet, "account_uuid"),
                    new long[]{resultSet.getLong("profile_modseq"), resultSet.getLong("contact_modseq")}), accounts.values().stream().map(UUID::toString).toArray());
        }

        Map<String, Long> heads = new HashMap<>();
        for(String stream : streams)
        {
            long[] position = positions.get(accounts.get(stream));
            heads.put(stream, position == null ? 0L : position[isContact(stream) ? 1 : 0]);
        }

        return heads;
    }

    @Override
    public UpdatePage read(SessionRow session, String stream, long after, int limit, Set<String> types)
    {
        return this.reads(session, Map.of(stream, after), limit, types).getFirst();
    }

    @Override
    public List<UpdatePage> reads(SessionRow session, Map<String, Long> after, int limit, Set<String> types)
    {
        Map<String, Long> heads = this.heads(session, List.copyOf(after.keySet()));
        List<UpdatePage> pages = new ArrayList<>(after.size());
        after.forEach((stream, position) ->
        {
            long head = heads.get(stream);
            // The time stays out, as it would tell a follower that was away when the account was in use
            List<Object> items = head > position ? List.of(new Event(head, EventType.PROFILE_CHANGED, null, 0)) : List.of();
            // A position beyond the head is one of an earlier account of this name
            pages.add(new UpdatePage(stream, position, items, head, false, head < position, null, null));
        });
        return pages;
    }

    /**
     * Returns whether a stream follows a contact.
     *
     * @param stream The stream.
     * @return True for a contact's stream, false for a profile's.
     */
    private static boolean isContact(String stream)
    {
        return stream.startsWith(UpdateStreams.CONTACT_PREFIX);
    }

    /**
     * Returns the account a stream follows.
     *
     * @param stream The stream.
     * @return The account's address.
     */
    private static PeerAddress address(String stream)
    {
        return PeerAddress.parse(stream.substring(isContact(stream) ? UpdateStreams.CONTACT_PREFIX.length() : UpdateStreams.PROFILE_PREFIX.length()));
    }
}
