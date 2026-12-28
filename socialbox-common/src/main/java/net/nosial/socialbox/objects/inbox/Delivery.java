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

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.enums.inbox.InboxCategory;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.cryptography.SealedKey;

import java.util.UUID;

/**
 * One message sealed for one recipient, as servers carry and store it. Everything a server can see is here, and none
 * of it says who sent the message or what it holds beyond its coarse category. Every recipient, Bcc recipients and the
 * sender's own copy included, gets its own delivery with its own random {@code delivery_uuid} and message key, so
 * servers cannot link the copies of one message.
 *
 * @param deliveryUuid 32 random bytes; servers use it to deduplicate.
 * @param recipient The recipient.
 * @param generation The root secret generation of the recipient's encryption key it is sealed to.
 * @param key The sealed message key.
 * @param summary The sealed summary and the sender's stamp.
 * @param body The sealed message.
 * @param category The category of message, which the recipient's server applies the account's incoming settings to; signed in the
 *             stamp and checked against the sealed type by the recipient.
 * @param bot Whether the sender is a bot, in the clear so the recipient\'s server applies the account\'s bot setting;
 *            the sender\'s server checks it against the sender, and the recipient checks it against the signed stamp.
 * @param pass A reach pass of the recipient, without its grant. A recipient that is not discoverable takes
 *             mail from other accounts only with a contact or link pass of its own; the recipient\'s devices check that the
 *             sealed sender holds it. Null for none.
 */
public record Delivery(UUID deliveryUuid, PeerAddress recipient, long generation, SealedKey key, byte[] summary, byte[] body, InboxCategory category, boolean bot, ReachPass pass)
{
    public static final int SEALED_KEY_LENGTH = Cryptography.KEY_LENGTH + Cryptography.TAG_LENGTH;
    public static final int MAX_ALERT_SIZE = 32 * 1024;

    /**
     * Creates a delivery for a recipient without a reach pass.
     *
     * @param deliveryUuid The random delivery identifier servers use to deduplicate the delivery.
     * @param recipient The recipient address.
     * @param generation The root secret generation of the recipient's encryption key the delivery is sealed to.
     * @param key The sealed message key.
     * @param summary The sealed summary and sender stamp.
     * @param body The sealed message body.
     * @param category The message category used by the recipient's server for incoming settings.
     * @param bot Whether the sender is a bot.
     */
    public Delivery(UUID deliveryUuid, PeerAddress recipient, long generation, SealedKey key, byte[] summary, byte[] body, InboxCategory category, boolean bot)
    {
        this(deliveryUuid, recipient, generation, key, summary, body, category, bot, null);
    }

    /**
     * Returns the delivery with a reach pass of its recipient, without the pass's grant, since a delivery's sender stays
     * sealed.
     *
     * @param pass The pass, null for none.
     * @return The delivery.
     */
    public Delivery withPass(ReachPass pass)
    {
        return new Delivery(this.deliveryUuid, this.recipient, this.generation, this.key, this.summary, this.body, this.category, this.bot,
                pass == null ? null : pass.withoutGrant());
    }

    /**
     * Returns the number of bytes the delivery occupies, as counted against quotas.
     *
     * @return The size.
     */
    public long size()
    {
        return (this.summary == null ? 0 : this.summary.length) + (this.body == null ? 0 : this.body.length) + SEALED_KEY_LENGTH +
                Algorithm.X25519_MLKEM768.getOutputLength() + 64;
    }
}
