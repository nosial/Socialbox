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

package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.DirectChatResult;
import net.nosial.socialbox.objects.chats.DirectDelivery;
import net.nosial.socialbox.objects.chats.DirectSignal;
import net.nosial.socialbox.objects.p2p.P2pDelivery;
import net.nosial.socialbox.objects.contacts.TrustGrant;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;

import java.util.List;
import java.util.UUID;

public final class HostMethods extends AbstractMethods
{
    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public HostMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Hands sealed mail to the recipients' server.
     *
     * @param deliveries The deliveries, each sealed and stamped by its sender.
     * @return One result per delivery, in order.
     */
    public List<DeliveryResult> inboxDeliver(List<Delivery> deliveries)
    {
        DeliveryResult[] results = this.call(StandardMethod.INBOX_DELIVER, parameters("deliveries", deliveries), DeliveryResult[].class);
        return results == null ? List.of() : List.of(results);
    }

    /**
     * Hands sealed direct chat envelopes to the recipients' server.
     *
     * @param deliveries The deliveries.
     * @return One result per delivery, in order.
     */
    public List<DirectChatResult> chatsDeliver(List<DirectDelivery> deliveries)
    {
        DirectChatResult[] results = this.call(StandardMethod.CHATS_DELIVER, parameters("deliveries", deliveries), DirectChatResult[].class);
        return results == null ? List.of() : List.of(results);
    }

    /**
     * Hands sealed typing signals of direct chats to the recipients' server, which pushes each to its recipient's live
     * connections without storing it.
     *
     * @param signals The signals, at most {@link DirectSignal#MAX_PER_CALL}.
     * @return True once handed over (also when recipients drop them).
     */
    public boolean chatsDeliverSignal(List<DirectSignal> signals)
    {
        Boolean taken = this.call(StandardMethod.CHATS_DELIVER_SIGNAL, parameters("signals", signals), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    /**
     * Hands direct chats' call envelopes for accounts of the receiving server to it.
     *
     * @param deliveries The envelopes, at most {@link P2pDelivery#MAX_PER_CALL}.
     * @return True once handed over (also when recipients drop them).
     */
    public boolean p2pDeliverSignals(List<P2pDelivery> deliveries)
    {
        Boolean taken = this.call(StandardMethod.P2P_DELIVER_SIGNALS, parameters("deliveries", deliveries), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    /**
     * Has the recipients' server register a direct chat a bot of this server opened with the recipient's trust grant
     * (scope {@code chats}), so the bot's events are taken without the recipient accepting first.
     *
     * @param recipient The account of the other server, the grant's grantor.
     * @param sender The bot, the grant's grantee.
     * @param chatUuid The chat.
     * @param aliasKey SHA-256 (hex) of the canonical alias the bot speaks for, null for none.
     * @param grant The grant.
     * @return True once registered.
     */
    public boolean chatsAdmitDirect(PeerAddress recipient, PeerAddress sender, UUID chatUuid, String aliasKey, TrustGrant grant)
    {
        return Boolean.TRUE.equals(this.call(StandardMethod.CHATS_ADMIT_DIRECT, parameters("recipient", recipient, "sender", sender,
                "chat_uuid", chatUuid, "alias_key", aliasKey, "grant", grant), Boolean.class));
    }
}
