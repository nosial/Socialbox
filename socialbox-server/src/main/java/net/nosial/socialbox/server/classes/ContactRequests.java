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

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.InboxCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.contacts.GrantStatus;
import net.nosial.socialbox.enums.contacts.ReachPassType;
import net.nosial.socialbox.enums.inbox.DeliveryStatus;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.exceptions.CryptographyException;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.accounts.Generation;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ContactRequest;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.Message;
import net.nosial.socialbox.objects.inbox.MessageSummary;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.objects.AccountRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.UUID;

public final class ContactRequests
{
    private static final Logger log = LoggerFactory.getLogger(ContactRequests.class);

    private static final int SNIPPET = 200;

    /**
     * Handles a contact request. Never says what became of it.
     *
     * @param caller The requester, a local account or a peer of another domain signed in as itself.
     * @param recipient The local account asked.
     * @param pass The requester's contact pass for the recipient.
     * @param note A short plain text note, may be null.
     * @throws SocialboxException With RATE_LIMITED once the requester's budgets are spent.
     */
    public static void request(PeerAddress caller, PeerAddress recipient, ReachPass pass, String note)
    {
        // Charged before any lookup, so a refusal says nothing about the recipient
        RateLimiter.acquire("contact-request/" + caller, Configuration.getInboxConfiguration().requestsPerSenderPerDay(), 86_400);
        RateLimiter.acquire("contact-request-pair/" + caller + "/" + recipient, Configuration.getInboxConfiguration().requestsPerPairPerDay(), 86_400);

        try
        {
            Delivery delivery = seal(caller, recipient, pass, note);
            if(delivery != null)
            {
                DeliveryResult result = Mailboxes.deliverLocally(delivery, ServerIdentity.getDomain(), null);
                if(result.status() != DeliveryStatus.DELIVERED)
                {
                    log.debug("A contact request was not delivered: {}", result.message());
                }
            }
        }
        catch(SocialboxException | CryptographyException | VerificationException | IllegalArgumentException e)
        {
            log.debug("A contact request was dropped: {}", e.getMessage());
        }
    }

    /**
     * Drops a request, saying why in the log only.
     *
     * @param reason The reason.
     * @return Always null, for no delivery.
     */
    private static Delivery drop(String reason)
    {
        log.debug("A contact request was dropped because {}", reason);
        return null;
    }

    /**
     * Checks a request and seals it for its recipient.
     *
     * @param caller The requester.
     * @param recipient The recipient.
     * @param pass The requester's contact pass, may be null.
     * @param note A short plain text note, may be null.
     * @return The delivery, null if the request goes nowhere.
     */
    private static Delivery seal(PeerAddress caller, PeerAddress recipient, ReachPass pass, String note)
    {
        if(caller == null || caller.isHost() || caller.equals(recipient) || !ServerIdentity.isLocal(recipient) || recipient.isHost() || recipient.isBot()
                || (note != null && note.length() > ProtocolConstant.CONTACT_REQUEST_MAX_NOTE.getValue()))
        {
            return drop("the caller, recipient or note is not allowed");
        }

        AccountRow account = AccountManager.getAccountByUsername(recipient.username());
        if(account == null || !account.isActive() || RelationshipManager.isBlocked(account, caller))
        {
            return drop("the recipient is missing, inactive or blocked the caller");
        }

        TrustGrant grant = pass == null || !pass.isWellFormed() || pass.type() != ReachPassType.CONTACT ? null : pass.grant();
        if(grant == null || !caller.equals(grant.grantor()) || !recipient.equals(grant.grantee()) ||
                grant.check(PeerResolver.resolveAccountState(caller), System.currentTimeMillis(), ProtocolConstant.MAX_CLOCK_SKEW.getValue()) != GrantStatus.VALID)
        {
            return drop("the pass or its grant does not hold");
        }

        AccountState state = AccountLogManager.getState(account);
        if(grant.issued() + ProtocolConstant.MAX_CLOCK_SKEW.getValue() < state.getGenesisTime())
        {
            return drop("the grant was made out to an earlier account");
        }

        Generation generation = state.getCurrentGeneration();
        if(generation == null || generation.encryptionKey() == null)
        {
            return drop("the recipient has no encryption key");
        }

        PeerAddress host = PeerAddress.host(ServerIdentity.getDomain());
        long now = System.currentTimeMillis();
        UUID messageUuid = Uuids.generate();
        String snippet = note == null ? null : note.substring(0, Math.min(SNIPPET, note.length()));
        MessageSummary summary = new MessageSummary(InboxMessageType.CONTACT_REQUEST, host, null, now, snippet, 0, messageUuid, messageUuid, null, null);
        Message message = new Message(InboxMessageType.CONTACT_REQUEST, messageUuid, messageUuid, host, List.of(recipient), List.of(), List.of(), null, now,
                null, List.of(), Codec.toMap(new ContactRequest(pass, note)), List.of(), List.of());
        Delivery delivery = InboxCryptography.seal(host, ServerIdentity.getHostKeyPair(), recipient, generation.encryptionKey(), generation.number(),
                summary, message, null);
        InboxManager.requireWellFormed(delivery);
        return delivery;
    }
}
