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

package net.nosial.socialbox.client.interfaces;

@FunctionalInterface
public interface TransferListenerInterface
{
    /**
     * Called as a file upload or download moves, from the transfer's threads (possibly several at once), so keep it
     * quick. The count falls back when a chunk is retried after a failure, and ends at the total once the transfer
     * finished.
     *
     * @param transferred Plaintext bytes of the file transferred so far, including what an interrupted upload stored.
     * @param total The file's plaintext size.
     */
    void onProgress(long transferred, long total);
}
