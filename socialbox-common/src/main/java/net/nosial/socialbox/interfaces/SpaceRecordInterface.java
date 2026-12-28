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

package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.objects.cryptography.SealedKey;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.Standing;
import net.nosial.socialbox.objects.files.FileReference;

import java.util.List;

public interface SpaceRecordInterface
{
    /**
     * Returns the log entry the record holds.
     *
     * @return The entry, null for content.
     */
    SpaceEntryInterface entry();

    /**
     * Returns the files the record's content carries.
     *
     * @return The files, empty for none.
     */
    List<FileReference> files();

    /**
     * Returns the standing the author put beside the record, which shows whose session signed it once the account and
     * its log are gone
     *
     * @return The standing, null if there was none.
     */
    Standing standing();

    /**
     * Returns the scoped pass the author put beside the record, with which the space's members reach it while it is hidden.
     *
     * @return The pass, null if there was none.
     */
    ReachPass pass();

    /**
     * Returns the secret the author put beside a log entry for the account the entry names.
     *
     * @return The sealed secret, null if there was none.
     */
    SealedKey keys();
}
