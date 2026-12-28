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

package net.nosial.socialbox.objects.methods;

import net.nosial.socialbox.annotations.Param;
import net.nosial.socialbox.interfaces.MethodParametersInterface;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.inbox.Delivery;
import net.nosial.socialbox.objects.inbox.DeliveryResult;
import net.nosial.socialbox.objects.inbox.InboxBody;
import net.nosial.socialbox.objects.inbox.InboxChange;
import net.nosial.socialbox.objects.inbox.InboxItem;
import net.nosial.socialbox.objects.inbox.InboxSettings;

import java.util.List;
import java.util.UUID;

public final class InboxMethods
{
    /**
     * The parameters of {@code inboxAck}.
     *
     * @param position The newest mailbox position (modseq) the device archived.
     */
    public record InboxAck(@Param("position") long position) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code inboxDelete}.
     *
     * @param itemUuids The items.
     */
    public record InboxDelete(@Param(value = "item_uuids", maxItems = 256) List<UUID> itemUuids)
            implements MethodParametersInterface<List<InboxChange>>
    {
    }

    /**
     * The parameters of {@code inboxDeliver}.
     *
     * @param deliveries The sealed deliveries.
     */
    public record InboxDeliver(@Param(value = "deliveries", maxItems = 256) List<Delivery> deliveries)
            implements MethodParametersInterface<List<DeliveryResult>>
    {
    }

    /**
     * The parameters of {@code inboxDismissAlerts}.
     *
     * @param itemUuids The alerts.
     */
    public record InboxDismissAlerts(@Param(value = "item_uuids", maxItems = 256) List<UUID> itemUuids) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code inboxGet}.
     *
     * @param itemUuids The items.
     */
    public record InboxGet(@Param(value = "item_uuids", maxItems = 256) List<UUID> itemUuids)
            implements MethodParametersInterface<List<InboxBody>>
    {
    }

    /**
     * The parameters of {@code inboxGetSettings}, which takes none.
     */
    public record InboxGetSettings() implements MethodParametersInterface<InboxSettings>
    {
    }

    /**
     * The parameters of {@code inboxListDeliveries}.
     *
     * @param deliveryUuids The deliveries.
     */
    public record InboxListDeliveries(@Param(value = "delivery_uuids", maxItems = 256) List<UUID> deliveryUuids)
            implements MethodParametersInterface<List<DeliveryResult>>
    {
    }

    /**
     * The parameters of {@code inboxList}.
     *
     * @param after The cursor, which is the modseq of the last change the session applied, 0 or omitted for everything.
     * @param limit The page size.
     */
    public record InboxList(@Param(value = "after", required = false, min = 0) Long after,
                            @Param(value = "limit", required = false, min = 1) Integer limit)
            implements MethodParametersInterface<CursorPage<InboxItem>>
    {
    }

    /**
     * The parameters of {@code inboxRequest}.
     *
     * @param recipient The local account asked.
     * @param pass The caller's contact pass for the recipient, whose grant the caller made out to it.
     * @param note A short plain text note, may be null.
     */
    public record InboxRequest(@Param("recipient") PeerAddress recipient, @Param("pass") ReachPass pass,
                               @Param(value = "note", required = false, maxLength = 500) String note)
            implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code inboxSendAlert}.
     *
     * @param delivery The sealed alert, with a scoped pass of its recipient.
     */
    public record InboxSendAlert(@Param("delivery") Delivery delivery) implements MethodParametersInterface<Boolean>
    {
    }

    /**
     * The parameters of {@code inboxSend}.
     *
     * @param deliveries The sealed deliveries, one per recipient.
     */
    public record InboxSend(@Param(value = "deliveries", maxItems = 10_000) List<Delivery> deliveries)
            implements MethodParametersInterface<List<DeliveryResult>>
    {
    }

    /**
     * The parameters of {@code inboxSetSettings}.
     *
     * @param message Whether regular mail is accepted.
     * @param share Whether shared things (files, contacts, spaces) are accepted.
     * @param invitation Whether invitations are accepted.
     * @param notification Whether notifications are accepted.
     * @param retention How long mail every active device archived stays (ms), 0 until deleted; unchanged when absent.
     * @param bots Whether mail from bots is accepted, null to keep the current choice.
     */
    public record InboxSetSettings(@Param("message") boolean message,
                                   @Param("share") boolean share,
                                   @Param("invitation") boolean invitation,
                                   @Param("notification") boolean notification,
                                   @Param(value = "retention", required = false) Long retention,
                                   @Param(value = "bots", required = false) Boolean bots)
            implements MethodParametersInterface<InboxSettings>
    {
    }
}
