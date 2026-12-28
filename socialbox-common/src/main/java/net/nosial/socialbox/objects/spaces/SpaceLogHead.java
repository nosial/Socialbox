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

package net.nosial.socialbox.objects.spaces;

import net.nosial.socialbox.classes.cryptography.Cryptography;

import java.util.Arrays;

/**
 * How far the author of a message or item had read the space's log (core section 17.1). Readers compare it with the log they
 * are served, so an origin that shows two groups of members different logs is noticed.
 *
 * @param position The seq of the newest entry in a public space, -1 for an empty log. The number of log records in a private one.
 * @param hash The hash of that entry, empty for an empty log. The stream hash after that many records in a private space.
 */
public record SpaceLogHead(long position, byte[] hash)
{
    /**
     * The head of a public space without a log, such as a personal board nobody changed.
     */
    public static final SpaceLogHead EMPTY = new SpaceLogHead(-1, new byte[0]);

    /**
     * Returns whether it has the shape of a head.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.hash != null && (this.position >= 0 ? this.hash.length == Cryptography.HASH_LENGTH : this.position == -1 && this.hash.length == 0);
    }

    /**
     * Returns whether it names the same place and hash.
     *
     * @param position The place.
     * @param hash The hash there.
     * @return True if it does.
     */
    public boolean is(long position, byte[] hash)
    {
        return this.position == position && Arrays.equals(this.hash, hash == null ? new byte[0] : hash);
    }
}
