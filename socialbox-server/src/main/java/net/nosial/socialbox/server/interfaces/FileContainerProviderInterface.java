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

package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.enums.ContainerType;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.Set;

public interface FileContainerProviderInterface
{
    /**
     * Returns the types of containers this provider owns.
     *
     * @return The types.
     */
    Set<ContainerType> getTypes();

    /**
     * Decides whether a session may upload a file into a container.
     *
     * @param session The uploading session, local, of another domain, or anonymous.
     * @param container The container.
     * @param sealedSize The sealed size of the file.
     * @param proof The container proof the caller gave (for containers that admit anonymous callers holding a key, such as private boards), null if none.
     * @return True if allowed.
     */
    boolean canUpload(SessionRow session, String container, long sealedSize, byte[] proof);

    /**
     * Decides whether a session may open a file of one of the provider's containers.
     *
     * @param session The session, possibly anonymous or of another domain.
     * @param file The file.
     * @param proof The container proof the caller gave, null if none.
     * @return True if allowed.
     */
    boolean canRead(SessionRow session, FileInfo file, byte[] proof);

    /**
     * Decides whether a session that opened a file may keep reading it (the data plane asks on every chunk). By
     * default the same as {@link #canRead} without a proof; providers whose access rests on a proof given when the
     * file was opened answer whether that access still holds.
     *
     * @param session The session.
     * @param file The file.
     * @return True if access still holds.
     */
    default boolean canContinue(SessionRow session, FileInfo file)
    {
        return this.canRead(session, file, null);
    }

    /**
     * Reserves a container's own quota for an upload no local account pays for (a session of another domain, or an
     * anonymous session).
     *
     * @param container The container.
     * @param sealedSize The sealed size of the file.
     * @return True if reserved, false if the container is full.
     */
    default boolean reserve(String container, long sealedSize)
    {
        return false;
    }

    /**
     * Returns how many bytes of attachments of other domains' uploaders the container holds before it drops old ones to
     * make room (see {@code ContainerRefs.makeRoom}). {@link #reserve} then takes a tenth more, for uploads that nothing
     * carries yet. By default 0, a container that drops nothing and only refuses.
     *
     * @param container The container.
     * @return The bytes.
     */
    default long getCapacity(String container)
    {
        return 0;
    }

    /**
     * Returns how much of {@link #getCapacity} is free, counting every reserved byte.
     *
     * @param container The container.
     * @return The bytes, negative when more is reserved.
     */
    default long getRemaining(String container)
    {
        return 0;
    }

    /**
     * Releases what {@link #reserve} reserved, when such a file is deleted.
     *
     * @param container The container.
     * @param sealedSize The sealed size of the file.
     */
    default void release(String container, long sealedSize)
    {
    }
}
