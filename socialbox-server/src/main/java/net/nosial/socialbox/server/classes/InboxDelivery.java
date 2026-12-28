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

import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.CodedEnumInterface;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.InboxReceipt;
import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.server.classes.configuration.FederationConfiguration;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

public final class InboxDelivery
{
    private static final Logger log = LoggerFactory.getLogger(InboxDelivery.class);

    private static final Outbox.Worker WORKER = new Outbox.Worker("socialbox-inbox-delivery", InboxDelivery::run);

    /**
     * Starts the worker.
     */
    public static void start()
    {
        FederationConfiguration configuration = Configuration.getFederationConfiguration();
        WORKER.start(configuration.maxDomainsInFlight(), configuration.deliveryInterval());
    }

    /**
     * Stops the worker. Deliveries in flight finish or are retried after their lease.
     */
    public static void stop()
    {
        WORKER.stop();
    }

    /**
     * Asks the worker to look for due deliveries now, such as right after mail was queued.
     */
    public static void wake()
    {
        WORKER.wake();
    }

    /**
     * Claims due deliveries and starts delivering them, domain by domain.
     */
    private static void run()
    {
        WORKER.dispatch(InboxManager.claimDue(Outbox.CLAIM_BATCH, Outbox.LEASE, WORKER::isFree), InboxManager.Outbound::key,
                InboxManager.Outbound::domain, InboxDelivery::deliverDomain);
    }

    /**
     * Delivers the claimed deliveries of one domain.
     *
     * @param domain The domain.
     * @param deliveries The deliveries.
     */
    private static void deliverDomain(String domain, List<InboxManager.Outbound> deliveries)
    {
        ServerInfo information = Outbox.peer(domain, FunctionSet.INBOX, deliveries, InboxDelivery::fail);
        if(information == null)
        {
            return;
        }

        // Batches the other server accepts are bounded by its delivery count and kept well within its frame size
        List<InboxManager.Outbound> sendable = new ArrayList<>(deliveries.size());
        for(InboxManager.Outbound outbound : deliveries)
        {
            if(fits(outbound.delivery(), information))
            {
                sendable.add(outbound);
            }
            else
            {
                fail(outbound, StandardError.LIMIT_EXCEEDED, "The message is larger than " + domain + " accepts", true, null);
            }
        }

        for(List<InboxManager.Outbound> batch : batches(sendable, InboxManager.Outbound::delivery, information))
        {
            send(domain, batch, InboxManager.Outbound::delivery, (outbound, receipt) -> publish(outbound, InboxManager.markDelivered(outbound, receipt)),
                    InboxDelivery::fail);
        }
    }

    /**
     * Returns whether another server takes a delivery's size.
     *
     * @param delivery The delivery.
     * @param information The other server's information.
     * @return True if it fits.
     */
    public static boolean fits(Delivery delivery, ServerInfo information)
    {
        return delivery.summary().length <= ProtocolConstant.INBOX_MAX_SUMMARY_SIZE.getValue() &&
                delivery.body().length <= ProtocolConstant.MAX_CONTENT_SIZE.getValue();
    }

    /**
     * Splits deliveries into batches another server accepts, bounded by its delivery count and well within its frame
     * size.
     *
     * @param items The items.
     * @param delivery An item's delivery.
     * @param information The other server's information.
     * @return The batches.
     */
    public static <T> List<List<T>> batches(List<T> items, Function<T, Delivery> delivery, ServerInfo information)
    {
        int maxCount = (int) Math.max(1, ProtocolConstant.INBOX_MAX_DELIVERIES.getValue());
        return Outbox.batches(items, item -> delivery.apply(item).size(), maxCount, ProtocolConstant.MAX_FRAME_SIZE.getValue() / 2);
    }

    /**
     * Hands one batch of deliveries to another server and records each outcome. A delivery counts only with a receipt
     * signed by a host key trusted for the recipient's domain.
     *
     * @param domain The other server's domain.
     * @param batch The items.
     * @param delivery An item's delivery.
     * @param delivered Records a delivered item with its receipt.
     * @param failure Records a failed item.
     */
    public static <T> void send(String domain, List<T> batch, Function<T, Delivery> delivery, BiConsumer<T, InboxReceipt> delivered,
                                Outbox.Failure<T> failure)
    {
        List<DeliveryResult> results;
        try
        {
            List<Delivery> deliveries = batch.stream().map(delivery).toList();
            results = Federation.withExternal(domain, client -> client.host().inboxDeliver(deliveries));
        }
        catch(SocialboxException e)
        {
            boolean permanent = Outbox.isPermanentCall(e.getError());
            batch.forEach(item -> failure.fail(item, e.getError(), e.getMessage(), permanent, e.getRetryAfter()));
            return;
        }

        Map<UUID, DeliveryResult> answered = new HashMap<>();
        for(DeliveryResult result : results == null ? List.<DeliveryResult>of() : results)
        {
            if(result != null && result.deliveryUuid() != null)
            {
                answered.put(result.deliveryUuid(), result);
            }
        }

        for(T item : batch)
        {
            Delivery sent = delivery.apply(item);
            DeliveryResult result = answered.get(sent.deliveryUuid());
            if(result == null)
            {
                failure.fail(item, StandardError.SERVER_UNAVAILABLE, domain + " did not answer for the delivery", false, null);
            }
            else if(result.status() != DeliveryStatus.DELIVERED)
            {
                StandardError error = CodedEnumInterface.fromCode(StandardError.class, result.error());
                failure.fail(item, error, result.message(), Outbox.isPermanent(error), null);
            }
            else if(Outbox.isValidReceipt(domain, sent.recipient(), sent.deliveryUuid(), result.receipt()))
            {
                delivered.accept(item, result.receipt());
            }
            else
            {
                failure.fail(item, StandardError.CRYPTOGRAPHIC_ERROR, domain + " answered without a valid receipt", false, null);
            }
        }
    }

    /**
     * Records a failed attempt and tells the sender if the delivery failed for good.
     *
     * @param outbound The delivery.
     * @param error The error.
     * @param message Its description.
     * @param permanent Whether retrying cannot help.
     * @param retryAfter The peer's {@code retry_after} in seconds, may be null.
     */
    private static void fail(InboxManager.Outbound outbound, StandardError error, String message, boolean permanent, Long retryAfter)
    {
        try
        {
            DeliveryResult result = InboxManager.markFailed(outbound, error, message, permanent, retryAfter);
            if(result != null)
            {
                log.debug("Gave up delivery {} to {}: {} {}", outbound.delivery().deliveryUuid(), outbound.domain(), error, message);
                publish(outbound, result);
            }
        }
        catch(RuntimeException e)
        {
            log.error("Failed to record a failed delivery to {}", outbound.domain(), e);
        }
    }

    /**
     * Tells the sender's sessions the final outcome of a delivery.
     *
     * @param outbound The delivery.
     * @param result The outcome.
     */
    private static void publish(InboxManager.Outbound outbound, DeliveryResult result)
    {
        if(outbound.delivery().category() != InboxCategory.ALERT)
        {
            EventJournal.publish(outbound.sender(), EventType.INBOX_DELIVERY, List.of(result));
        }
    }
}
