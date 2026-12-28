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
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogEntry;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.transparency.TransparencyProof;
import net.nosial.socialbox.objects.methods.CoreMethods;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.stores.StoreQueue;
import net.nosial.socialbox.server.classes.stores.StoreQueue.Item;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.objects.AccountRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

public final class MoveDelivery
{
    private static final Logger log = LoggerFactory.getLogger(MoveDelivery.class);

    private static final long LIFETIME = 90L * 86_400_000;
    static final StoreQueue<Departure> OUTBOUND = TransientStore.queue("move_outbound", Departure.class);
    private static final Outbox.Worker WORKER = new Outbox.Worker("socialbox-move-delivery", MoveDelivery::run);

    /**
     * An account that left another server.
     *
     * @param address Its address there.
     * @param entries The entries that prove it.
     * @param receipts The override receipts that go with them.
     * @param attempts The attempts made.
     * @param expires When it is given up.
     */
    public record Departure(PeerAddress address, List<AccountLogEntry> entries, List<TransparencyProof> receipts, int attempts, long expires)
    {
    }

    /**
     * Starts the worker.
     */
    public static void start()
    {
        WORKER.start(Configuration.getFederationConfiguration().maxDomainsInFlight(), Configuration.getFederationConfiguration().deliveryInterval());
    }

    /**
     * Stops the worker; what is in flight is retried after its lease.
     */
    public static void stop()
    {
        WORKER.stop();
    }

    /**
     * Tells the previous home of an account that arrived here with its log. Does nothing for an account created here.
     *
     * @param account The account, active here.
     */
    public static void queueArrival(AccountRow account)
    {
        AccountState state = AccountLogManager.getState(account);
        List<AccountState.HeldAddress> addresses = state.getAddresses();
        if(addresses.size() > 1)
        {
            queue(addresses.get(addresses.size() - 2).address(), AccountLogManager.getEntries(account.uuid(),
                    state.getSeq() - CoreMethods.AccountsAppendLog.MAX_ENTRIES, CoreMethods.AccountsAppendLog.MAX_ENTRIES), List.of());
        }
    }

    /**
     * Tells another server that an account left it.
     *
     * @param address The account's address there.
     * @param entries The entries that prove it.
     * @param receipts The override receipts that go with them, for a server that took a thief's entries dated back.
     */
    public static void queue(PeerAddress address, List<AccountLogEntry> entries, List<TransparencyProof> receipts)
    {
        long now = System.currentTimeMillis();
        OUTBOUND.put(address.domain(), address.toString(), new Departure(address, List.copyOf(entries), List.copyOf(receipts), 0, now + LIFETIME), now);
        WORKER.wake();
    }

    /**
     * Runs the worker, claiming and delivering what is in the outbound queue.
     */
    private static void run()
    {
        WORKER.dispatch(OUTBOUND.claim(System.currentTimeMillis(), Outbox.LEASE, Outbox.CLAIM_BATCH, (domain, key) -> WORKER.isFree(key)),
                StoreQueue.Item::key, StoreQueue.Item::owner, (domain, items) -> items.forEach(MoveDelivery::deliver));
    }

    /**
     * Delivers a departure to its previous home.
     *
     * @param item The item.
     */
    private static void deliver(Item<Departure> item)
    {
        Departure departure = item.value();
        try
        {
            Federation.withExternal(item.owner(), client -> client.settings().appendAccountLog(departure.address(), departure.entries(), List.of(), null, departure.receipts()));
            OUTBOUND.remove(item.owner(), item.key());
        }
        catch(RuntimeException e)
        {
            SocialboxException refusal = e instanceof SocialboxException failure ? failure : null;
            boolean refused = refusal != null && (refusal.is(StandardError.PEER_NOT_FOUND) || refusal.is(StandardError.ACCOUNT_LOG_INVALID));
            long next = System.currentTimeMillis() + Outbox.backoff(departure.attempts() + 1, refusal == null ? null : refusal.getRetryAfter());
            if(refused || next > departure.expires())
            {
                log.warn("{} did not take the move of {}: {}", item.owner(), departure.address(), e.getMessage());
                OUTBOUND.remove(item.owner(), item.key());
                return;
            }

            OUTBOUND.put(item.owner(), item.key(), new Departure(departure.address(), departure.entries(), departure.receipts(), departure.attempts() + 1, departure.expires()), next);
        }
    }
}
