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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.Delivery;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

public final class StrangerCaps
{
    private static final Cache<String, AtomicInteger> COUNTS = Caffeine.newBuilder().maximumSize(2_000_000).expireAfterWrite(Duration.ofDays(1)).build();
    private static final Cache<String, Boolean> COUNTED = Caffeine.newBuilder().maximumSize(2_000_000).expireAfterWrite(Duration.ofDays(1)).build();

    /**
     * Counts a delivery against its pair's allowance.
     *
     * @param sender The sending account.
     * @param delivery The delivery.
     * @return Why it is refused, or null if it may go.
     */
    public static String check(PeerAddress sender, Delivery delivery)
    {
        int limit = switch(delivery.category() == null ? InboxCategory.UNKNOWN : delivery.category())
        {
            case INVITATION -> Configuration.getInboxConfiguration().invitationsPerPairPerDay();
            case NOTIFICATION, ALERT -> Configuration.getInboxConfiguration().notificationsPerPairPerDay();
            default -> 0;
        };
        if(limit <= 0 || sender.equals(delivery.recipient()) || sender.isHost())
        {
            return null;
        }

        String counted = sender + "/" + delivery.recipient() + "/" + delivery.deliveryUuid();
        if(COUNTED.asMap().putIfAbsent(counted, Boolean.TRUE) != null)
        {
            return null;
        }

        String key = delivery.category().getName() + "/" + sender + "/" + delivery.recipient();
        AtomicInteger counter = COUNTS.get(key, ignored -> new AtomicInteger());
        if(counter.incrementAndGet() > limit)
        {
            counter.decrementAndGet();
            COUNTED.invalidate(counted);
            return String.format("%s already sent %s %d %s messages today", sender, delivery.recipient(), limit, delivery.category().getName());
        }

        return null;
    }
}
