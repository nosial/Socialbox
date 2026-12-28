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

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.classes.managers.SessionKeyManager;
import net.nosial.socialbox.server.classes.managers.SessionManager;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.managers.InvitationManager;
import net.nosial.socialbox.server.classes.managers.SyncManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

public final class Maintenance
{
    private static final Logger log = LoggerFactory.getLogger(Maintenance.class);
    private static volatile ScheduledExecutorService scheduler;

    /**
     * Starts the periodic cleanup.
     */
    public static synchronized void start()
    {
        if(scheduler != null)
        {
            return;
        }

        scheduler = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("socialbox-maintenance").daemon().factory());
        long interval = Configuration.getMaintenanceConfiguration().interval();
        scheduler.scheduleWithFixedDelay(Maintenance::cleanup, Math.min(interval, 60_000L), interval, TimeUnit.MILLISECONDS);
    }

    /**
     * Stops the periodic cleanup.
     */
    public static synchronized void stop()
    {
        if(scheduler != null)
        {
            scheduler.shutdownNow();
            scheduler = null;
        }
    }

    /**
     * Runs one cleanup pass. Every step runs on its own. One that fails is logged and the rest still run, so a single
     * broken step never lets garbage pile up everywhere else.
     */
    public static void cleanup()
    {
        ServerIdentity.warnBeforeExpiry();
        boolean files = Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.FILES);
        boolean inbox = Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.INBOX);
        boolean chats = Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.CHATS);
        boolean boards = Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.BOARDS);

        Map<String, Integer> removed = new LinkedHashMap<>();
        step(removed, "events", true, EventJournal::prune);
        step(removed, "expired alerts", inbox, Alerts::prune);
        step(removed, "sessions", true, SessionManager::prune);
        step(removed, "sync tombstones", true, SyncManager::purgeTombstones);
        step(removed, "key boxes of expired sessions", true, SessionKeyManager::dropExpiredBoxes);
        step(removed, "expired temporary entries", TransientStore.isOpen(), () -> TransientStore.get().purgeExpired());
        step(removed, "deleted files", files, FileStorage::collectGarbage);
        step(removed, "mailbox tombstones", inbox, InboxManager::purgeTombstones);
        step(removed, "expired mail", inbox, InboxManager::expire);
        step(removed, "expired or finished notifications", true, Notifications::purge);
        step(removed, "old notification unsubscriptions", true, Notifications::purgeMutes);
        step(removed, "direct chat events every device stored", chats, DirectChatManager::purge);
        step(removed, "chat messages past the history limit", chats, ChatManager::prune);
        step(removed, "chat messages past Auto Cleanup", chats, ChatManager::cleanup);
        step(removed, "board threads past Auto Cleanup", boards, BoardManager::cleanup);
        step(removed, "private records past Auto Cleanup", chats || boards, PrivateSpaceManager::cleanup);
        step(removed, "key slots of private spaces", chats || boards, PrivateSpaceManager::cleanupKeys);
        step(removed, "files nothing referenced", files, ContainerRefs::sweep);
        step(removed, "accounts erased as they asked", true, AccountErasure::runDue);
        step(removed, "ended name holds of erased accounts", true, AccountErasure::purgeHolds);
        step(removed, "ended invitations and abandoned registrations", true, InvitationManager::purge);

        removed.values().removeIf(count -> count == 0);
        if(!removed.isEmpty())
        {
            log.info("Cleanup removed {}", String.join(", ", removed.entrySet().stream().map(entry -> entry.getValue() + " " + entry.getKey()).toList()));
        }
    }

    /**
     * Runs one step of the maintenance. One that fails does not keep the others from running.
     *
     * @param removed Takes what the step removed.
     * @param name The step's name.
     * @param enabled Whether the step applies to this server.
     * @param step Runs the step and returns how much it removed.
     */
    private static void step(Map<String, Integer> removed, String name, boolean enabled, IntSupplier step)
    {
        if(!enabled)
        {
            return;
        }

        try
        {
            removed.put(name, step.getAsInt());
        }
        catch(RuntimeException e)
        {
            log.error("Cleanup of {} failed", name, e);
        }
    }
}
