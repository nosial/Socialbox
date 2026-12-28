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

import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.InboxReceipt;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.transport.Errors;
import net.nosial.socialbox.server.objects.AccountRow;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class Mailboxes
{
    private static final Logger log = LoggerFactory.getLogger(Mailboxes.class);
    private static final String NO_RECIPIENT = "No such recipient";

    /**
     * Returns whether a delivery may reach a local account: the account's own copies, this server's own
     * notices, mail to a discoverable account, and mail with a reach pass of the account that it did not revoke.
     * Anything else is answered as for an address nobody holds, before any budget is charged, so nothing tells
     * the two apart.
     *
     * @param recipient The recipient.
     * @param delivery The delivery.
     * @param origin The domain that delivered it.
     * @param sender The local sender, null when sealed or this server's host.
     * @return True if it may.
     */
    private static boolean reachable(AccountRow recipient, Delivery delivery, String origin, PeerAddress sender)
    {
        if(!recipient.isActive())
        {
            return false;
        }

        if(recipient.discoverable() || delivery.recipient().equals(sender) || (sender == null && ServerIdentity.getDomain().equals(origin)))
        {
            return true;
        }

        return holdsPass(recipient, delivery);
    }

    /**
     * Returns whether a delivery came with a pass of its recipient that was not revoked.
     *
     * @param recipient The recipient.
     * @param delivery The delivery.
     * @return True if it did.
     */
    private static boolean holdsPass(AccountRow recipient, Delivery delivery)
    {
        ReachPass pass = delivery.pass();
        return pass != null && pass.matches(recipient.reachKey()) && !RelationshipManager.isRevoked(recipient, pass.passUuid());
    }

    /**
     * Delivers to a local mailbox. Never throws for a refused delivery; the refusal is the result.
     *
     * @param delivery The delivery, already checked for its shape.
     * @param origin The domain that delivered it.
     * @param sender The local account that sends it with inboxSend, null for deliveries from other servers and this
     *               server's host; an account's own copies are never refused by its incoming settings.
     * @return The outcome, without a receipt until {@link #sign} gives one.
     */
    public static DeliveryResult deliverLocally(Delivery delivery, String origin, PeerAddress sender)
    {
        try
        {
            if(!ServerIdentity.isLocal(delivery.recipient()))
            {
                throw new SocialboxException(StandardError.RECIPIENT_REJECTED, "This server only accepts mail for its own accounts");
            }

            AccountRow recipient = AccountManager.getAccountByUsername(delivery.recipient().username());
            if(recipient == null || !reachable(recipient, delivery, origin, sender))
            {
                throw new SocialboxException(StandardError.RECIPIENT_NOT_FOUND, NO_RECIPIENT);
            }

            chargePair(delivery, origin, sender);

            InboxManager.Accepted accepted = InboxManager.accept(recipient, delivery, origin, delivery.recipient().equals(sender), sender);
            if(accepted.isNew())
            {
                UpdateHub.changed(recipient.uuid(), delivery.category() == InboxCategory.ALERT ? UpdateStreams.ALERTS : UpdateStreams.INBOX);
            }

            return new DeliveryResult(delivery.deliveryUuid(), delivery.recipient(), DeliveryStatus.DELIVERED, 0, null, null, accepted.received());
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            return failed(delivery, e);
        }
    }

    /**
     * Holds an alert of an anonymous session for a local account. It needs a valid scoped pass, and each pass has the daily
     * allowance of one sender. What is refused leaves no trace the caller could see.
     *
     * @param delivery The alert, already checked for its shape.
     */
    public static void deliverAnonymously(Delivery delivery)
    {
        try
        {
            ReachPass pass = delivery.pass();
            AccountRow recipient = ServerIdentity.isLocal(delivery.recipient()) ? AccountManager.getAccountByUsername(delivery.recipient().username()) : null;
            if(recipient == null || pass == null || pass.scope() == null || !holdsPass(recipient, delivery))
            {
                return;
            }

            int perDay = Configuration.getInboxConfiguration().notificationsPerPairPerDay();
            if(perDay > 0)
            {
                RateLimiter.acquire("inbox-alerts/" + recipient.uuid() + "/" + pass.passUuid() + "/" + pass.scope(), perDay, 86_400);
            }

            if(InboxManager.accept(recipient, delivery, "", false, null).isNew())
            {
                UpdateHub.changed(recipient.uuid(), UpdateStreams.ALERTS);
            }
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            log.debug("Dropped an anonymous alert", e);
        }
    }

    /**
     * Charges a delivery to the budget of its sender and recipient pair, once the recipient is known to exist, so made-up
     * recipients never take room in the rate limiter. A sender of another domain is sealed, so its domain stands for
     * it. Without that budget one sender could fill a mailbox in seconds. An account's own copies and this server's
     * own notices are not charged.
     *
     * @param delivery The delivery.
     * @param origin The domain that delivered it.
     * @param sender The local sender, null for deliveries from other servers and this server's host.
     */
    private static void chargePair(Delivery delivery, String origin, PeerAddress sender)
    {
        String from = sender != null ? sender.toString() : ServerIdentity.getDomain().equals(origin) ? null : origin;
        if(from == null || delivery.recipient().equals(sender))
        {
            return;
        }

        String pair = from + "/" + delivery.recipient();
        int perHour = Configuration.getInboxConfiguration().inboundPerPairPerHour();
        int kibPerDay = (int) (Configuration.getInboxConfiguration().inboundBytesPerPairPerDay() / 1024);
        RateLimiter.acquire("inbox-pair/" + pair, perHour, 3600);
        RateLimiter.acquire("inbox-pair-bytes/" + pair, kibPerDay, 86_400, (int) Math.min(Integer.MAX_VALUE, (delivery.size() + 1023) / 1024));
    }

    /**
     * Gives the delivered results of one call their receipts, with one signature over all of them.
     *
     * @param results The call's results.
     * @return The results, the delivered ones with receipts.
     */
    public static List<DeliveryResult> sign(List<DeliveryResult> results)
    {
        List<InboxReceipt.Entry> entries = new ArrayList<>();
        for(DeliveryResult result : results)
        {
            if(result.status() == DeliveryStatus.DELIVERED)
            {
                entries.add(new InboxReceipt.Entry(result.recipient(), result.deliveryUuid(), result.updated()));
            }
        }

        if(entries.isEmpty())
        {
            return results;
        }

        Iterator<InboxReceipt> receipts = InboxReceipt.createAll(entries, ServerIdentity.getHostKeyPair()).iterator();
        List<DeliveryResult> signed = new ArrayList<>(results.size());
        for(DeliveryResult result : results)
        {
            signed.add(result.status() != DeliveryStatus.DELIVERED ? result : new DeliveryResult(result.deliveryUuid(), result.recipient(),
                    result.status(), result.error(), result.message(), receipts.next(), result.updated()));
        }

        return signed;
    }

    /**
     * Builds the result of a refused delivery.
     *
     * @param delivery The delivery.
     * @param failure Why it was refused.
     * @return The result.
     */
    public static DeliveryResult failed(Delivery delivery, Throwable failure)
    {
        SocialboxException error = Errors.rpc(failure);
        return new DeliveryResult(delivery == null ? null : delivery.deliveryUuid(), delivery == null ? null : delivery.recipient(), DeliveryStatus.FAILED,
                error.getError().getCode(), error.getMessage(), null, System.currentTimeMillis());
    }
}
