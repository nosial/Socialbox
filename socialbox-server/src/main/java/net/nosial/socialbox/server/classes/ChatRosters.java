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

import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.chats.ChatRosterChange;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.enums.ServerLimit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class ChatRosters
{
    private static final Logger log = LoggerFactory.getLogger(ChatRosters.class);

    private static final Map<String, List<ChatRosterChange>> PENDING = new ConcurrentHashMap<>();
    private static final int BATCH = 100;

    private static volatile ScheduledExecutorService scheduler;

    /**
     * Starts signing the gathered changes every window.
     */
    public static synchronized void start()
    {
        if(scheduler != null)
        {
            return;
        }

        long window = Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_ROSTER_WINDOW);
        scheduler = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("socialbox-roster").daemon().factory());
        scheduler.scheduleWithFixedDelay(ChatRosters::flushAll, window, window, TimeUnit.MILLISECONDS);
    }

    /**
     * Stops, signing what is still gathered.
     */
    public static synchronized void stop()
    {
        if(scheduler != null)
        {
            scheduler.shutdownNow();
            scheduler = null;
        }

        flushAll();
    }

    /**
     * Gathers a join or leave that committed; it is signed with the others of its window.
     *
     * @param chat The chat.
     * @param change The change, signed by the member.
     */
    public static void record(ChatAddress chat, ChatRosterChange change)
    {
        int[] size = {0};
        PENDING.compute(chat.toString(), (ignored, changes) ->
        {
            List<ChatRosterChange> next = changes == null ? new ArrayList<>() : changes;
            next.add(change);
            size[0] = next.size();
            return next;
        });

        if(size[0] >= BATCH)
        {
            // A burst fills a batch before its window ends, so it is signed now rather than piling up
            ScheduledExecutorService current = scheduler;
            if(current != null)
            {
                current.execute(() -> flush(chat.toString()));
            }
        }
    }

    /**
     * Signs every chat's gathered changes.
     */
    public static void flushAll()
    {
        for(String chat : List.copyOf(PENDING.keySet()))
        {
            try
            {
                flush(chat);
            }
            catch(RuntimeException e)
            {
                log.error("Failed to sign the roster changes of {}", chat, e);
            }
        }
    }

    /**
     * Signs one chat's gathered changes, a batch at a time, each stored as a service message of the chat.
     *
     * @param chat The chat's address.
     */
    private static void flush(String chat)
    {
        List<ChatRosterChange> changes = PENDING.remove(chat);
        if(changes == null || changes.isEmpty())
        {
            return;
        }

        ChatAddress address = ChatAddress.parse(chat);
        for(int from = 0; from < changes.size(); from += BATCH)
        {
            try
            {
                ChatManager.storeRoster(address, List.copyOf(changes.subList(from, Math.min(changes.size(), from + BATCH))));
            }
            catch(RuntimeException e)
            {
                List<ChatRosterChange> unstored = new ArrayList<>(changes.subList(from, changes.size()));
                PENDING.merge(chat, unstored, (newer, older) ->
                {
                    older.addAll(newer);
                    return older;
                });
                throw e;
            }
        }
    }
}
