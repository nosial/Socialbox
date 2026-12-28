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
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.objects.inbox.NotificationDetails;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.InboxCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.CodedEnumInterface;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import net.nosial.socialbox.objects.inbox.NotificationAction;
import net.nosial.socialbox.objects.inbox.NotificationContent;
import net.nosial.socialbox.objects.inbox.NotificationDetails;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.stores.StoreMap;
import net.nosial.socialbox.server.classes.stores.StoreQueue;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.objects.AccountRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public final class Notifier
{
    private static final Logger log = LoggerFactory.getLogger(Notifier.class);

    private static final int SNIPPET = 200;
    private static final long LEASE = Outbox.LEASE;
    private static final StoreMap<SealedNotification> SEALED = TransientStore.map("notification_sealed", SealedNotification.class);
    private static final Outbox.Worker WORKER = new Outbox.Worker("socialbox-notifier", Notifier::run);

    public record SealedNotification(long version, UUID messageUuid, Delivery delivery)
    {
    }


    private record Pending(PeerAddress recipient, UUID threadUuid, String topic, String category, int count, List<PeerAddress> participants,
                           String title, String text, Hotlink link, List<NotificationAction> actions, NotificationDetails details,
                           long version, long firstAt, int attempts)
    {
    }

    private record Sealed(Pending pending, Delivery delivery, UUID messageUuid)
    {
    }

    /**
     * Starts the worker.
     */
    public static void start()
    {
        WORKER.start(Configuration.getNotificationsConfiguration().maxDomainsInFlight(), Configuration.getNotificationsConfiguration().interval());
    }

    /**
     * Stops the worker; notifications in flight are retried after their lease.
     */
    public static void stop()
    {
        WORKER.stop();
    }

    /**
     * Looks for due notifications now, for an alert that should not wait for the next pass.
     */
    static void wake()
    {
        WORKER.wake();
    }

    /**
     * Claims the due threads and sends them, domain by domain.
     */
    static void run()
    {
        WORKER.dispatch(claim(WORKER), Notifier::key, pending -> pending.recipient().domain(), Notifier::send);
    }

    /**
     * Returns a key for a pending thread, so it is sent only once.
     *
     * @param pending The pending thread.
     * @return Returns a key for it.
     */
    private static String key(Pending pending)
    {
        return pending.recipient() + "/" + pending.threadUuid();
    }

    /**
     * Claims due threads by moving their time forward by a lease.
     *
     * @param current The worker that claims them.
     * @return The claimed threads.
     */
    private static List<Pending> claim(Outbox.Worker current)
    {
        long now = System.currentTimeMillis();
        List<Pending> claimed = new ArrayList<>();
        for(StoreQueue.Item<Notifications.NotificationThread> item : Notifications.THREADS.claim(now, LEASE, Outbox.CLAIM_BATCH,
                (owner, key) -> current.isFree(owner + "/" + key)))
        {
            PeerAddress recipient = PeerAddress.parse(item.owner());
            UUID threadUuid = UUID.fromString(item.key());
            Notifications.NotificationThread[] leased = new Notifications.NotificationThread[1];
            // The lease is part of the thread, so events that come while it is on its way keep it
            Notifications.update(recipient, threadUuid, thread ->
            {
                if(thread == null || thread.dueAt() == 0 || thread.dueAt() > now)
                {
                    return thread;
                }

                leased[0] = thread;
                return new Notifications.NotificationThread(thread.topic(), thread.category(), thread.count(), thread.participants(), thread.title(),
                        thread.text(), thread.link(), thread.actions(), thread.details(), thread.version(), thread.firstAt(), now + LEASE, thread.lastSent(),
                        thread.attempts());
            });

            Notifications.NotificationThread thread = leased[0];
            if(thread != null)
            {
                claimed.add(new Pending(recipient, threadUuid, thread.topic(), thread.category(), thread.count(),
                        thread.participants().stream().map(PeerAddress::parse).toList(), thread.title(), thread.text(), thread.link(),
                        thread.actions() == null ? List.of() : thread.actions(), thread.details(), thread.version(), thread.firstAt(), thread.attempts()));
            }
        }

        return claimed;
    }

    /**
     * Sends the claimed notifications of one domain.
     *
     * @param domain The domain.
     * @param claimed The claimed threads.
     */
    private static void send(String domain, List<Pending> claimed)
    {
        if(domain.equals(ServerIdentity.getDomain()))
        {
            sendLocal(claimed);
            return;
        }

        sendRemote(domain, claimed);
    }

    /**
     * Stores the notifications of this server's own accounts in their mailboxes.
     *
     * @param claimed The claimed threads.
     */
    private static void sendLocal(List<Pending> claimed)
    {
        for(Pending pending : claimed)
        {
            try
            {
                if(!Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.INBOX))
                {
                    throw new SocialboxException(StandardError.RECIPIENT_REJECTED, "This server has no inbox");
                }

                AccountRow peer = AccountManager.getAccountByUsername(pending.recipient().username());
                if(peer == null)
                {
                    throw new SocialboxException(StandardError.RECIPIENT_NOT_FOUND, "No such account");
                }

                Sealed sealed = sealOnce(pending, () -> AccountLogManager.getState(peer));
                DeliveryResult result = Mailboxes.deliverLocally(sealed.delivery(), ServerIdentity.getDomain(), asOwn(pending));
                if(result.status() == DeliveryStatus.DELIVERED)
                {
                    sent(sealed);
                }
                else
                {
                    StandardError error = CodedEnumInterface.fromCode(StandardError.class, result.error());
                    failed(pending, error, result.message(), Outbox.isPermanent(error), null);
                }
            }
            catch(SocialboxException e)
            {
                failed(pending, e.getError(), e.getMessage(), Outbox.isPermanent(e.getError()), e.getRetryAfter());
            }
        }
    }

    /**
     * Puts a warning into a local mailbox at once, for one that must arrive before the account's sessions close. Its
     * sleeping devices are woken for it. Never throws, since what it warns of happened already.
     *
     * @param recipient The account.
     * @param category The category, whose name is the topic.
     * @param details The values of what happened.
     */
    public static void warn(PeerAddress recipient, NotificationCategory category, NotificationDetails details)
    {
        if(!Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.INBOX))
        {
            return;
        }

        try
        {
            AccountRow peer = AccountManager.getAccountByUsername(recipient.username());
            long now = System.currentTimeMillis();
            Pending pending = new Pending(recipient, Notifications.threadUuid(category.getName()), category.getName(), category.getName(), 1, List.of(), null, null,
                    null, List.of(), details, now, now, 0);
            DeliveryResult result = Mailboxes.deliverLocally(seal(pending, AccountLogManager.getState(peer)).delivery(), ServerIdentity.getDomain(), asOwn(pending));
            if(result.status() != DeliveryStatus.DELIVERED)
            {
                log.warn("The {} warning did not reach {}: {}", category.getName(), recipient, result.message());
            }
        }
        catch(RuntimeException e)
        {
            log.warn("The {} warning did not reach {}", category.getName(), recipient, e);
        }
    }

    /**
     * Returns the sender a local delivery is taken as. Warnings nobody may silence count as the account's own copies, which
     * its incoming settings never refuse.
     *
     * @param pending The pending thread.
     * @return The sender, or null if it is not one.
     */
    private static PeerAddress asOwn(Pending pending)
    {
        return Notifications.isUnsubscribable(pending.category()) ? null : pending.recipient();
    }

    /**
     * Seals the notifications of another domain's accounts and hands them over in batches the other server accepts.
     *
     * @param domain The domain.
     * @param claimed The claimed threads.
     */
    private static void sendRemote(String domain, List<Pending> claimed)
    {
        ServerInfo information = Outbox.peer(domain, FunctionSet.INBOX, claimed, Notifier::failed);
        if(information == null)
        {
            return;
        }

        List<Sealed> sealed = new ArrayList<>(claimed.size());
        for(Pending pending : claimed)
        {
            try
            {
                Sealed one = sealOnce(pending, () -> Federation.resolveRemoteAccountForSealing(pending.recipient()).state());
                if(InboxDelivery.fits(one.delivery(), information))
                {
                    sealed.add(one);
                }
                else
                {
                    failed(pending, StandardError.LIMIT_EXCEEDED, "The notification is larger than " + domain + " accepts", true, null);
                }
            }
            catch(SocialboxException e)
            {
                failed(pending, e.getError(), e.getMessage(), Outbox.isPermanent(e.getError()), e.getRetryAfter());
            }
        }

        for(List<Sealed> batch : InboxDelivery.batches(sealed, Sealed::delivery, information))
        {
            InboxDelivery.send(domain, batch, Sealed::delivery, (one, receipt) -> sent(one), (one, error, message, permanent, retryAfter) ->
                    failed(one.pending(), error, message, permanent, retryAfter));
        }
    }

    /**
     * Returns the delivery of a claimed thread's version. It is the one sealed on an earlier attempt, so the receiver
     * sees the same delivery again and deduplicates it, or a newly sealed one (recorded before it is sent).
     *
     * @param pending The pending thread.
     * @param state The account's state.
     * @return The delivery.
     */
    private static Sealed sealOnce(Pending pending, Supplier<AccountState> state)
    {
        String owner = pending.recipient().toString();
        String thread = pending.threadUuid().toString();
        SealedNotification stored = SEALED.get(owner, thread);
        if(stored != null && stored.version() == pending.version())
        {
            return new Sealed(pending, stored.delivery(), stored.messageUuid());
        }

        Sealed sealed = seal(pending, state.get());
        long lifetime = lifetime(pending);
        SEALED.put(owner, thread, new SealedNotification(pending.version(), sealed.messageUuid(), sealed.delivery()),
                Math.max(System.currentTimeMillis(), pending.firstAt()) + lifetime + LEASE);
        return sealed;
    }

    /**
     * Builds a claimed thread's notification and seals it, stamped with the host key, to the recipient's newest
     * encryption key.
     *
     * @param pending The pending thread.
     * @param state The account's state.
     * @return The sealed delivery.
     */
    private static Sealed seal(Pending pending, AccountState state)
    {
        Generation generation = state.getCurrentGeneration();
        if(generation == null || generation.encryptionKey() == null)
        {
            throw new SocialboxException(StandardError.RECIPIENT_REJECTED, pending.recipient() + " has no encryption key");
        }

        PeerAddress host = PeerAddress.host(ServerIdentity.getDomain());
        NotificationContent content = new NotificationContent(pending.category(), pending.title(), pending.text(), Math.max(1, pending.count()),
                pending.link(), Notifications.isUnsubscribable(pending.category()), pending.actions(), pending.details(), pending.participants());
        long now = System.currentTimeMillis();
        UUID messageUuid = Uuids.generate();
        InboxMessageType type = Notifications.isAlert(pending.category()) ? InboxMessageType.ALERT : InboxMessageType.NOTIFICATION;
        String snippet = pending.text() == null ? null : pending.text().substring(0, Math.min(SNIPPET, pending.text().length()));
        MessageSummary summary = new MessageSummary(type, host, pending.title(), now, snippet, 0, pending.threadUuid(),
                messageUuid, null, null);
        Message message = new Message(type, messageUuid, pending.threadUuid(), host,
                List.of(pending.recipient()), List.of(), List.of(), pending.title(), now, null, List.of(), Codec.toMap(content), List.of(), List.of());
        Delivery delivery = InboxCryptography.seal(host, ServerIdentity.getHostKeyPair(), pending.recipient(), generation.encryptionKey(),
                generation.number(), summary, message, null);
        InboxManager.requireWellFormed(delivery);
        return new Sealed(pending, delivery, messageUuid);
    }

    /**
     * Returns how long delivering a claimed thread is tried.
     *
     * @param pending The pending thread.
     * @return The lifetime.
     */
    private static long lifetime(Pending pending)
    {
        return Configuration.getLimitsConfiguration().get(Notifications.isAlert(pending.category()) ? ProtocolConstant.ALERTS_LIFETIME : ServerLimit.NOTIFICATIONS_LIFETIME);
    }
    /**
     * Records a sent notification. If no event came meanwhile the thread rests until the next one; otherwise what came
     * is sent after the window.
     *
     * @param sealed The sealed delivery.
     */
    private static void sent(Sealed sealed)
    {
        Pending pending = sealed.pending();
        SEALED.remove(pending.recipient().toString(), pending.threadUuid().toString());
        long now = System.currentTimeMillis();
        long window = Notifications.window(pending.category());
        Notifications.update(pending.recipient(), pending.threadUuid(), thread ->
        {
            if(thread == null)
            {
                return null;
            }

            if(thread.version() == pending.version())
            {
                return new Notifications.NotificationThread(thread.topic(), thread.category(), 0, List.of(), thread.title(), thread.text(),
                        thread.link(), thread.actions(), thread.details(), thread.version(), thread.firstAt(), 0, now, 0);
            }

            return new Notifications.NotificationThread(thread.topic(), thread.category(), Math.max(1, thread.count() - pending.count()),
                    thread.participants(), thread.title(), thread.text(), thread.link(), thread.actions(), thread.details(), thread.version(), thread.firstAt(),
                    now + window, now, 0);
        });
    }

    /**
     * Records a failed attempt. It gives up what was sent if retrying cannot help or its lifetime is over (events that
     * came meanwhile stay due), otherwise retries the same delivery later.
     *
     * @param pending The pending thread.
     * @param error The error.
     * @param message The error message.
     * @param permanent Whether retrying cannot help.
     * @param retryAfter When to retry, null for the default backoff.
     */
    private static void failed(Pending pending, StandardError error, String message, boolean permanent, Long retryAfter)
    {
        if(pending == null)
        {
            return;
        }

        try
        {
            long now = System.currentTimeMillis();
            long lifetime = lifetime(pending);
            long window = Notifications.window(pending.category());
            if(permanent || now - pending.firstAt() > lifetime)
            {
                log.debug("Gave up a notification for {}: {} {}", pending.recipient(), error, message);
                SEALED.remove(pending.recipient().toString(), pending.threadUuid().toString());
                Notifications.update(pending.recipient(), pending.threadUuid(), thread ->
                {
                    if(thread == null)
                    {
                        return null;
                    }

                    if(thread.version() == pending.version())
                    {
                        return new Notifications.NotificationThread(thread.topic(), thread.category(), 0, List.of(), thread.title(), thread.text(),
                                thread.link(), thread.actions(), thread.details(), thread.version(), thread.firstAt(), 0, thread.lastSent(), 0);
                    }

                    return new Notifications.NotificationThread(thread.topic(), thread.category(), Math.max(1, thread.count() - pending.count()),
                            thread.participants(), thread.title(), thread.text(), thread.link(), thread.actions(), thread.details(), thread.version(), now, now + window,
                            thread.lastSent(), 0);
                });
                return;
            }

            long retry = now + Outbox.backoff(pending.attempts() + 1, retryAfter);
            Notifications.update(pending.recipient(), pending.threadUuid(), thread -> thread == null ? null :
                    new Notifications.NotificationThread(thread.topic(), thread.category(), thread.count(), thread.participants(), thread.title(),
                            thread.text(), thread.link(), thread.actions(), thread.details(), thread.version(), thread.firstAt(), retry, thread.lastSent(),
                            thread.attempts() + 1));
        }
        catch(RuntimeException e)
        {
            log.error("Failed to record a failed notification for {}", pending.recipient(), e);
        }
    }
}
