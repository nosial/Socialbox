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

/**
 * A private space access proof, a signature over {@link net.nosial.socialbox.classes.cryptography.SpaceCryptography}
 * by the member access key or the administrator key of the board's current epoch, or by the space's owner key. It
 * proves the caller holds the key without saying who the caller is.
 * <p>
 * The owner key outlives epochs, whatever an administrator does with the administrator key, the owner can still move
 * the board to new keys and leave that administrator out.
 *
 * @param epoch The epoch of the key (an owner proof names the epoch the owner knows, which may be behind if an
 *              administrator moved the board on without it; the owner key is not bound to an epoch).
 * @param admin Whether it is made with the administrator key.
 * @param time When it was made (ms).
 * @param signature The signature.
 * @param owner Whether it is made with the owner key.
 */
public record SpaceProof(long epoch, boolean admin, long time, byte[] signature, boolean owner)
{
}
