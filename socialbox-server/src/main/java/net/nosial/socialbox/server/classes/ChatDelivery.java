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
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.CodedEnumInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.DirectChatResult;
import net.nosial.socialbox.objects.chats.DirectDelivery;
import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.stores.StoreQueue;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ChatDelivery
{
    private static final Logger log = LoggerFactory.getLogger(ChatDelivery.class);

    private static final int SEND_BATCH = 64;
    private static final Outbox.Worker WORKER = new Outbox.Worker("socialbox-chat-delivery", ChatDelivery::run);


    /**
     * A claimed envelope.
     *
     * @param key Its key in the queue.
     * @param sender The local account that sent it.
     * @param eventUuid The event.
     * @param domain The recipient's domain.
     * @param recipient The recipient.
     * @param envelope The sealed envelope.
     * @param attempts The attempts made before.
     * @param expires When it is given up (ms).
     */
    private record Outbound(String key, String sender, UUID eventUuid, String domain, PeerAddress recipient, ChatEnvelope envelope, int attempts, long expires)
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
     * Stops the worker; envelopes in flight are retried after their lease.
     */
    public static void stop()
    {
        WORKER.stop();
    }

    /**
     * Runs a pass soon, after envelopes were queued. Wakes that come while one waits collapse into it.
     */
    public static void wake()
    {
        WORKER.wake();
    }

    /**
     * Claims what is due and delivers it, domain by domain.
     */
    static void run()
    {
        WORKER.dispatch(claim(WORKER), Outbound::key, Outbound::domain, ChatDelivery::deliver);
    }

    /**
     * Claims due envelopes by moving them forward by a lease.
     *
     * @param current The worker that claims them.
     * @return The claimed envelopes.
     */
    private static List<Outbound> claim(Outbox.Worker current)
    {
        List<Outbound> claimed = new ArrayList<>();
        for(StoreQueue.Item<DirectChatManager.OutboundEnvelope> item : DirectChatManager.OUTBOUND.claim(System.currentTimeMillis(), Outbox.LEASE, Outbox.CLAIM_BATCH,
                (owner, key) -> current.isFree(key)))
        {
            DirectChatManager.OutboundEnvelope outbound = item.value();
            claimed.add(new Outbound(item.key(), outbound.senderUuid().toString(), outbound.envelope().eventUuid(), item.owner(), outbound.recipient(),
                    outbound.envelope(), outbound.attempts(), outbound.expires()));
        }

        return claimed;
    }

    /**
     * Delivers one domain's envelopes in batches.
     *
     * @param domain The domain.
     * @param claimed Its claimed envelopes.
     */
    private static void deliver(String domain, List<Outbound> claimed)
    {
        if(domain.equals(ServerIdentity.getDomain()))
        {
            deliverLocally(claimed);
            return;
        }

        ServerInfo information = Outbox.peer(domain, FunctionSet.CHATS, claimed, ChatDelivery::failed);
        if(information == null)
        {
            return;
        }

        long maxBytes = ProtocolConstant.MAX_FRAME_SIZE.getValue() / 2;
        for(List<Outbound> batch : Outbox.batches(claimed, outbound -> outbound.envelope().sealed().length + 256L, SEND_BATCH, maxBytes))
        {
            List<DirectDelivery> deliveries = new ArrayList<>(batch.size());
            List<Outbound> sent = new ArrayList<>(batch.size());
            for(Outbound outbound : batch)
            {
                var sender = AccountManager.getAccount(UUID.fromString(outbound.sender()));
                if(sender == null)
                {
                    // The sender's account is gone, so nobody is left to tell
                    dropped(outbound);
                    continue;
                }

                deliveries.add(new DirectDelivery(outbound.recipient(), sender.getAddress(), outbound.envelope()));
                sent.add(outbound);
            }

            if(deliveries.isEmpty())
            {
                continue;
            }

            List<DirectChatResult> results;
            try
            {
                results = Federation.withExternal(domain, client -> client.host().chatsDeliver(deliveries));
            }
            catch(SocialboxException e)
            {
                boolean permanent = Outbox.isPermanentCall(e.getError());
                sent.forEach(outbound -> failed(outbound, e.getError(), e.getMessage(), permanent, e.getRetryAfter()));
                continue;
            }

            Map<String, DirectChatResult> byEvent = new HashMap<>();
            for(DirectChatResult result : results)
            {
                if(result != null && result.eventUuid() != null)
                {
                    byEvent.put(String.valueOf(result.eventUuid()), result);
                }
            }

            for(Outbound outbound : sent)
            {
                DirectChatResult result = byEvent.get(String.valueOf(outbound.eventUuid()));
                if(result == null)
                {
                    failed(outbound, StandardError.SERVER_UNAVAILABLE, domain + " did not answer for the event", false, null);
                }
                else if(result.delivered())
                {
                    dropped(outbound);
                }
                else
                {
                    StandardError error = CodedEnumInterface.fromCode(StandardError.class, result.error());
                    failed(outbound, error, result.message(), Outbox.isPermanent(error), null);
                }
            }
        }
    }

    /**
     * Delivers envelopes held for this server's own accounts (the recipient had not set the chat up yet).
     *
     * @param claimed The claimed envelopes.
     */
    private static void deliverLocally(List<Outbound> claimed)
    {
        for(Outbound outbound : claimed)
        {
            var sender = AccountManager.getAccount(UUID.fromString(outbound.sender()));
            if(sender == null)
            {
                dropped(outbound);
                continue;
            }

            DirectChatResult result = DirectChatManager.deliverLocally(outbound.envelope(), outbound.recipient(), sender.getAddress());
            if(result.delivered())
            {
                dropped(outbound);
            }
            else
            {
                StandardError error = CodedEnumInterface.fromCode(StandardError.class, result.error());
                failed(outbound, error, result.message(), Outbox.isPermanent(error), null);
            }
        }
    }

    /**
     * Forgets an envelope that was delivered.
     *
     * @param outbound The envelope.
     */
    private static void dropped(Outbound outbound)
    {
        DirectChatManager.OUTBOUND.remove(outbound.domain(), outbound.key());
    }

    /**
     * Retries an envelope later, or gives it up (telling the sender) if retrying cannot help or it expired.
     *
     * @param outbound The envelope.
     * @param error Why it failed, null if unknown.
     * @param message What the failure said, may be null.
     * @param permanent Whether retrying cannot help.
     * @param retryAfter How long the recipient's server asked to wait, null if it did not.
     */
    private static void failed(Outbound outbound, StandardError error, String message, boolean permanent, Long retryAfter)
    {
        try
        {
            long next = System.currentTimeMillis() + Outbox.backoff(outbound.attempts() + 1, retryAfter);
            if(permanent || next > outbound.expires())
            {
                StandardError reason = permanent ? (error == null ? StandardError.UNKNOWN : error) : StandardError.DELIVERY_EXPIRED;
                dropped(outbound);
                log.debug("Gave up chat event {} to {}: {} {}", outbound.eventUuid(), outbound.domain(), reason, message);
                EventJournal.publish(UUID.fromString(outbound.sender()), EventType.CHAT_DELIVERY, List.of(new DirectChatResult(outbound.eventUuid(), false,
                        reason.getCode(), message == null ? null : message.substring(0, Math.min(500, message.length())))));
                return;
            }

            DirectChatManager.OUTBOUND.put(outbound.domain(), outbound.key(), new DirectChatManager.OutboundEnvelope(UUID.fromString(outbound.sender()),
                    outbound.recipient(), outbound.envelope(), outbound.attempts() + 1, outbound.expires()), next);
            if(error == StandardError.CHAT_NOT_READY)
            {
                DirectChatManager.awaitPeer(outbound.sender(), outbound.envelope().chatUuid(), outbound.key());
            }
        }
        catch(RuntimeException e)
        {
            log.error("Failed to record a failed chat delivery to {}", outbound.domain(), e);
        }
    }
}
