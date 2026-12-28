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

package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.objects.cryptography.SealedKey;

import java.util.UUID;

/**
 * One item of a mailbox as the server lists it: the sealed key and summary, without the body, which is fetched on
 * demand with inboxGet. A deleted item is listed once as a tombstone (no key or summary) so every session drops it.
 *
 * @param itemUuid The item.
 * @param deliveryUuid The delivery it came from.
 * @param generation The generation of the encryption key it is sealed to.
 * @param key The sealed message key, null for a tombstone.
 * @param summary The sealed summary and stamp, null for a tombstone.
 * @param bodySize The size of the sealed body.
 * @param origin The domain that delivered it (this server's own for local mail).
 * @param received When it arrived (ms).
 * @param modseq Its position in the mailbox's change sequence.
 * @param deleted Whether it is a tombstone.
 * @param category The category it was delivered as; the client checks it against the sealed stamp and type.
 * @param bot Whether the delivery says it is from a bot; the stamp\'s sender must agree.
 * @param forgotten With {@code deleted}: the server let the message go after the account's devices stored it (not a
 *                  deletion). A device that kept it keeps it; one that did not asks the account's other devices.
 * @param passUuid The reach pass the delivery came with, null for none. The account's devices check that a
 *                 contact pass is the sealed sender's own, and revoke one that someone else used.
 * @param body The sealed body of an alert, which no mailbox holds to fetch it from; null for every other item.
 * @param passScope The scope of the pass when it works in one thread only, null otherwise. The account's devices drop the item when
 *                  its thread is another.
 */
public record InboxItem(UUID itemUuid, UUID deliveryUuid, long generation, SealedKey key, byte[] summary, long bodySize, String origin, long received,
                        long modseq, boolean deleted, InboxCategory category, boolean bot, boolean forgotten, UUID passUuid, byte[] body, UUID passScope)
{
    /**
     * Makes an item that was not forgotten.
     *
     * @param itemUuid The item.
     * @param deliveryUuid The delivery.
     * @param generation The generation sealed to.
     * @param key The sealed key.
     * @param summary The sealed summary.
     * @param bodySize The body's size.
     * @param origin The delivering domain.
     * @param received When it arrived.
     * @param modseq Its position.
     * @param deleted Whether it is a tombstone.
     * @param category Its category.
     * @param bot Whether it is from a bot.
     */
    public InboxItem(UUID itemUuid, UUID deliveryUuid, long generation, SealedKey key, byte[] summary, long bodySize, String origin, long received,
                     long modseq, boolean deleted, InboxCategory category, boolean bot)
    {
        this(itemUuid, deliveryUuid, generation, key, summary, bodySize, origin, received, modseq, deleted, category, bot, false, null, null, null);
    }
}
