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

import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.server.classes.stores.StoreStream;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.enums.ServerLimit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Alerts
{
    private static final StoreStream<InboxItem> ALERTS = TransientStore.stream("alerts", InboxItem.class);

    /**
     * Holds an alert for an account's devices. The caller deduplicates and holds the mailbox's lock.
     *
     * @param accountUuid The account.
     * @param itemUuid The id the alert gets.
     * @param delivery The delivery.
     * @param origin The domain that delivered it, empty for an anonymous session.
     * @return Its position.
     */
    public static long add(UUID accountUuid, UUID itemUuid, Delivery delivery, String origin)
    {
        String owner = accountUuid.toString();
        long position = ALERTS.put(owner, itemUuid.toString(), new InboxItem(itemUuid, delivery.deliveryUuid(), delivery.generation(), delivery.key(),
                delivery.summary(), delivery.body().length, origin, System.currentTimeMillis(), 0, false, InboxCategory.ALERT, false, false,
                delivery.pass() == null ? null : delivery.pass().passUuid(), delivery.body(),
                delivery.pass() == null ? null : delivery.pass().scope()));
        int max = Configuration.getLimitsConfiguration().getInt(ServerLimit.ALERTS_MAX);
        while(ALERTS.count(owner) > max)
        {
            ALERTS.remove(owner, victim(ALERTS.after(owner, 0, Integer.MAX_VALUE), max));
        }

        return position;
    }

    /**
     * Returns the position of the alert that makes room, which is the oldest of the source holding the most if that is
     * over a quarter of the stream, otherwise the oldest of all.
     *
     * @param held The alerts of the stream, oldest first.
     * @param max How many the stream holds at most.
     * @return The position.
     */
    private static long victim(List<StoreStream.Entry<InboxItem>> held, int max)
    {
        Map<String, Integer> shares = new HashMap<>();
        held.forEach(entry -> shares.merge(source(entry.value()), 1, Integer::sum));
        Map.Entry<String, Integer> largest = shares.entrySet().stream().max(Comparator.comparingInt(Map.Entry::getValue)).orElseThrow();
        return held.stream().filter(entry -> largest.getValue() <= max / 4 || largest.getKey().equals(source(entry.value()))).findFirst()
                .orElseThrow().seq();
    }

    /**
     * Returns whose share an alert counts against, which is the pass of one that came from an anonymous session.
     *
     * @param alert The alert.
     * @return Its origin's domain, or a key of its pass.
     */
    private static String source(InboxItem alert)
    {
        return alert.origin().isEmpty() ? "/" + alert.passUuid() + "/" + alert.passScope() : alert.origin();
    }

    /**
     * Dismisses alerts for every device of the account. Unknown ones are ignored.
     *
     * @param accountUuid The account.
     * @param itemUuids The alerts.
     */
    public static void dismiss(UUID accountUuid, List<UUID> itemUuids)
    {
        String owner = accountUuid.toString();
        long now = System.currentTimeMillis();
        boolean changed = false;
        for(UUID itemUuid : itemUuids)
        {
            StoreStream.Entry<InboxItem> entry = ALERTS.get(owner, itemUuid.toString());
            if(entry == null || entry.value().deleted())
            {
                continue;
            }

            InboxItem alert = entry.value();
            ALERTS.put(owner, itemUuid.toString(), new InboxItem(itemUuid, alert.deliveryUuid(), 0, null, null, 0, alert.origin(), now, 0, true,
                    InboxCategory.ALERT, false));
            changed = true;
        }

        if(changed)
        {
            UpdateHub.changed(accountUuid, UpdateStreams.ALERTS, false);
        }
    }

    /**
     * Returns the position of the account's newest alert.
     *
     * @param accountUuid The account.
     * @return The position, 0 if none.
     */
    public static long head(UUID accountUuid)
    {
        return ALERTS.last(accountUuid.toString());
    }

    /**
     * Lists the alerts held after a position, tombstones included, with their bodies. What expired in between is
     * worth nothing to a device, so a position older than what is held is no reason to start over.
     *
     * @param accountUuid The account.
     * @param after The position.
     * @param limit The page size.
     * @return The page.
     */
    public static CursorPage<InboxItem> list(UUID accountUuid, long after, int limit)
    {
        String owner = accountUuid.toString();
        if(after > ALERTS.last(owner))
        {
            return new CursorPage<>(List.of(), 0, false, true);
        }

        long cutoff = cutoff();
        List<InboxItem> rows = new ArrayList<>();
        for(StoreStream.Entry<InboxItem> entry : ALERTS.after(owner, after, limit + 1, alert -> alert.received() >= cutoff))
        {
            InboxItem alert = entry.value();
            rows.add(new InboxItem(alert.itemUuid(), alert.deliveryUuid(), alert.generation(), alert.key(), alert.summary(), alert.bodySize(),
                    alert.origin(), alert.received(), entry.seq(), alert.deleted(), alert.category(), false, false, alert.passUuid(), alert.body(), alert.passScope()));
        }

        return CursorPage.of(rows, after, limit, InboxItem::modseq, alert -> 512L + (alert.deleted() ? 0 : alert.summary().length + alert.body().length),
                Configuration.getLimitsConfiguration().getPageBytes());
    }

    /**
     * Drops every alert of an account being erased.
     *
     * @param accountUuid The account.
     */
    public static void erase(UUID accountUuid)
    {
        String owner = accountUuid.toString();
        ALERTS.trim(owner, ALERTS.last(owner));
    }

    /**
     * Drops alerts and tombstones past their lifetime.
     *
     * @return How many were dropped.
     */
    public static int prune()
    {
        long cutoff = cutoff();
        int pruned = 0;
        for(String owner : ALERTS.owners())
        {
            for(StoreStream.Entry<InboxItem> entry : (Iterable<StoreStream.Entry<InboxItem>>) ALERTS.scan(owner, 0, Integer.MAX_VALUE, null)::iterator)
            {
                if(entry.value().received() >= cutoff)
                {
                    break;
                }

                ALERTS.remove(owner, entry.seq());
                pruned++;
            }
        }

        return pruned;
    }

    /**
     * Returns the time before which alerts are too old to show.
     *
     * @return The time (ms).
     */
    private static long cutoff()
    {
        return System.currentTimeMillis() - ProtocolConstant.ALERTS_LIFETIME.getValue();
    }
}
