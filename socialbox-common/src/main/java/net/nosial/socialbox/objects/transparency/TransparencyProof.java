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

package net.nosial.socialbox.objects.transparency;

import java.util.List;

/**
 * What a domain answers when asked where an account stands in its transparency log. the signed
 * head, the account's log head as the map holds it with its map proof, the proof that the map is the history's last,
 * and the proof that the history extends the one the asker last saw.
 *
 * @param head The signed head.
 * @param seq The account log's seq as the map holds it, -1 if the account is closed.
 * @param hash The account log's head hash as the map holds it.
 * @param map The map proof (siblings from the root down).
 * @param history The inclusion proof of the map root as the history's last leaf.
 * @param consistency The consistency proof from the size the asker named, empty if it named none.
 */
public record TransparencyProof(TransparencyHead head, long seq, byte[] hash, List<byte[]> map, List<byte[]> history, List<byte[]> consistency)
{
    /**
     * Normalizes the lists.
     */
    public TransparencyProof
    {
        map = map == null ? List.of() : List.copyOf(map);
        history = history == null ? List.of() : List.copyOf(history);
        consistency = consistency == null ? List.of() : List.copyOf(consistency);
    }
}
