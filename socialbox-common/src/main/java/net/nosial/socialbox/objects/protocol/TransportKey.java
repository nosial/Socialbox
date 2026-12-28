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

package net.nosial.socialbox.objects.protocol;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.exceptions.CryptographyException;

public final class TransportKey
{
    public static final int EPOCH_LENGTH = 1 << 12;
    public static final int MAX_SKIPPED = 1 << 8;

    private long epoch;
    private byte[] key;
    private byte[] previous;

    /**
     * Continues from an epoch's key.
     *
     * @param epoch The epoch, 0 for a new session.
     * @param key Its key.
     */
    public TransportKey(long epoch, byte[] key)
    {
        if(epoch < 0 || key == null || key.length != Cryptography.KEY_LENGTH)
        {
            throw new CryptographyException("Malformed transport key");
        }

        this.epoch = epoch;
        this.key = key.clone();
    }

    /**
     * Returns the key of a sequence number without moving on, since the number may still turn out to be forged.
     *
     * @param seq The sequence number.
     * @return The key.
     * @throws CryptographyException If the key was deleted, or the number skips more than {@link #MAX_SKIPPED} epochs.
     */
    public synchronized byte[] at(long seq)
    {
        long wanted = seq / EPOCH_LENGTH;
        if(wanted == this.epoch)
        {
            return this.key;
        }

        if(wanted == this.epoch - 1 && this.previous != null)
        {
            return this.previous;
        }

        if(wanted < this.epoch)
        {
            throw new CryptographyException("The key of this sequence number was deleted");
        }

        if(wanted - this.epoch > MAX_SKIPPED)
        {
            throw new CryptographyException("The sequence number is too far ahead");
        }

        byte[] next = this.key;
        for(long at = this.epoch; at < wanted; at++)
        {
            next = next(next, at + 1);
        }

        return next;
    }

    /**
     * Returns whether the key of a sequence number is gone for good.
     *
     * @param seq The sequence number.
     * @return True if an envelope with it can never be opened again.
     */
    public synchronized boolean isDeleted(long seq)
    {
        long wanted = seq / EPOCH_LENGTH;
        return wanted < this.epoch && (this.previous == null || wanted < this.epoch - 1);
    }

    /**
     * Moves on to the epoch of a sequence number this side used or authenticated, and deletes the keys more than one epoch
     * behind it. A number of an earlier epoch changes nothing.
     *
     * @param seq The sequence number.
     */
    public synchronized void advance(long seq)
    {
        long wanted = seq / EPOCH_LENGTH;
        if(wanted <= this.epoch)
        {
            return;
        }

        this.previous = wanted == this.epoch + 1 ? this.key : this.at((wanted - 1) * EPOCH_LENGTH);
        this.key = next(this.previous, wanted);
        this.epoch = wanted;
    }

    /**
     * Returns the oldest key kept, from which this side continues after a restart.
     *
     * @return A copy that starts at that key.
     */
    public synchronized TransportKey oldest()
    {
        return this.previous == null ? new TransportKey(this.epoch, this.key) : new TransportKey(this.epoch - 1, this.previous);
    }

    /**
     * Returns the epoch of the newest key.
     *
     * @return The epoch.
     */
    public synchronized long getEpoch()
    {
        return this.epoch;
    }

    /**
     * Returns the newest key.
     *
     * @return The key.
     */
    public synchronized byte[] getKey()
    {
        return this.key.clone();
    }

    /**
     * Derives an epoch's key from the one before.
     *
     * @param key The key of the epoch before.
     * @param epoch The epoch.
     * @return Its key.
     */
    static byte[] next(byte[] key, long epoch)
    {
        return Cryptography.hkdfExpand(key, LpWriter.label(DomainLabel.SESSION_EPOCH).integer(epoch).toByteArray(), Cryptography.KEY_LENGTH);
    }
}
