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
import net.nosial.socialbox.classes.SpaceRoles;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceStateInterface;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.spaces.JoinRequest;
import net.nosial.socialbox.server.classes.stores.StoreMap;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class JoinRequests
{
    private static final Logger log = LoggerFactory.getLogger(JoinRequests.class);
    private static final StoreMap<JoinRequest> REQUESTS = TransientStore.map("join_requests", JoinRequest.class);

    /**
     * Records a request.
     *
     * @param space The space.
     * @param state Its state.
     * @param inviteOnly Whether it takes members by invitation only.
     * @param requester The account that asks.
     * @param note Its note, may be null.
     * @param category The notification category.
     * @param name The space's title.
     */
    public static void request(SpaceAddressInterface space, SpaceStateInterface state, boolean inviteOnly, PeerAddress requester, String note, NotificationCategory category, String name)
    {
        if(state.isPrivate())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Ask a member of a private space instead");
        }

        if(note != null && note.length() > JoinRequest.MAX_NOTE)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "The note is too long");
        }

        if(state.getBannedBy(requester) != null)
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Banned accounts cannot ask to join");
        }

        if(!inviteOnly || state.roleOf(requester) != SpaceRole.VISITOR || state.getInvited().contains(requester))
        {
            throw new SocialboxException(StandardError.CONFLICT, "Join directly: the space is open, or the account is a member or invited");
        }

        long now = System.currentTimeMillis();
        int max = Configuration.getLimitsConfiguration().getInt(ServerLimit.SPACE_MAX_REQUESTS);
        long expires = now + Configuration.getLimitsConfiguration().get(ServerLimit.JOIN_REQUEST_LIFETIME);
        boolean added;
        synchronized(REQUESTS)
        {
            Map<String, JoinRequest> open = REQUESTS.list(space.toString());
            added = !open.containsKey(requester.toString());
            if(added)
            {
                // Fair to every domain, so none holds more than its share of the queue, so accounts made in bulk on one
                // server cannot push out the requests of everyone else; past its share a domain waits
                Map<String, Long> byDomain = new HashMap<>();
                open.values().forEach(request -> byDomain.merge(request.address().domain(), 1L, Long::sum));
                long share = Math.max(25, max / 4);
                if(byDomain.getOrDefault(requester.domain(), 0L) >= share)
                {
                    throw new SocialboxException(StandardError.QUOTA_EXCEEDED, "Too many accounts of " + requester.domain() + " are waiting to join; " +
                            "try again later", Map.of("limit", share, SocialboxException.RETRY_AFTER, 3600L));
                }

                if(open.size() >= max)
                {
                    // A full queue makes room by dropping the oldest request of the domain that holds the most
                    String busiest = byDomain.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
                    open.values().stream().filter(request -> request.address().domain().equals(busiest)).min(Comparator.comparingLong(JoinRequest::created))
                            .ifPresent(oldest -> REQUESTS.remove(space.toString(), oldest.address().toString()));
                }
            }

            REQUESTS.put(space.toString(), requester.toString(), new JoinRequest(requester, note,
                    added ? now : open.get(requester.toString()).created()), expires);
        }

        if(added)
        {
            notifyManagers(space, state, requester, category, name);
        }
    }

    /**
     * Lists a space's requests, oldest first, for an account that manages its members.
     *
     * @param space The space.
     * @param state Its state.
     * @param caller The account that asks.
     * @param page The page, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<JoinRequest> list(SpaceAddressInterface space, SpaceStateInterface state, PeerAddress caller, int page, int size)
    {
        requireManager(state, caller);
        List<JoinRequest> rows = REQUESTS.list(space.toString()).values().stream().sorted(Comparator.comparingLong(JoinRequest::created))
                .skip((long) (Math.max(1, page) - 1) * size).limit(size + 1L).toList();
        boolean more = rows.size() > size;
        return new Page<>(more ? List.copyOf(rows.subList(0, size)) : rows, Math.max(1, page), more);
    }

    /**
     * Dismisses a request without inviting.
     *
     * @param space The space.
     * @param state Its state.
     * @param caller The account that dismisses.
     * @param requester The account that asked.
     * @return True if there was such a request.
     */
    public static boolean dismiss(SpaceAddressInterface space, SpaceStateInterface state, PeerAddress caller, PeerAddress requester)
    {
        requireManager(state, caller);
        return resolved(space, requester);
    }

    /**
     * Forgets a request once it was answered, when the account was invited, joined, banned or left.
     *
     * @param space The space.
     * @param account The account.
     * @return True if there was such a request.
     */
    public static boolean resolved(SpaceAddressInterface space, PeerAddress account)
    {
        return account != null && REQUESTS.remove(space.toString(), account.toString());
    }

    /**
     * Refuses an account that may not manage members.
     *
     * @param state The space's state.
     * @param caller The account, null if the session has none.
     * @throws SocialboxException With FORBIDDEN if it may not.
     */
    private static void requireManager(SpaceStateInterface state, PeerAddress caller)
    {
        if(caller == null || !SpaceRoles.has(state, caller, SpacePermission.MEMBERS))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Only those who manage members see requests to join");
        }
    }

    /**
     * Tells the owner and the administrators who manage members.
     *
     * @param space The space.
     * @param state Its state.
     * @param requester Who asks to join.
     * @param category The notification's category.
     * @param name The space's name.
     */
    private static void notifyManagers(SpaceAddressInterface space, SpaceStateInterface state, PeerAddress requester, NotificationCategory category, String name)
    {
        try
        {
            Set<PeerAddress> managers = new LinkedHashSet<>();
            if(state.getOwner() != null)
            {
                managers.add(state.getOwner());
            }

            state.getAdmins().forEach((admin, permissions) ->
            {
                if(permissions.contains(SpacePermission.MEMBERS))
                {
                    managers.add(admin);
                }
            });

            Hotlink link = Hotlink.of(space);
            for(PeerAddress manager : managers)
            {
                Notifications.notify(manager, new ArrayList<>(List.of(requester)), space.toString(), category, name, null, link,
                        List.of(NotificationAction.open()), null);
            }
        }
        catch(RuntimeException e)
        {
            log.warn("Failed to notify the managers of {} of a request to join", space, e);
        }
    }
}
