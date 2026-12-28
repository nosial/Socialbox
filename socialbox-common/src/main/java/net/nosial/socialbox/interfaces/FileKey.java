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

public sealed interface FileKey
{
    /**
     * A password: the file key is wrapped under Argon2id of it.
     *
     * @param password The password.
     */
    record Password(String password) implements FileKey
    {
    }

    /**
     * A secret key: the file key is wrapped under it directly.
     *
     * @param id What the key is, stored in the clear so a reader knows which key to use (for example
     *           {@code archive:3} for an account's archive key of generation 3).
     * @param key The 32-byte key.
     */
    record Secret(String id, byte[] key) implements FileKey
    {
    }

    /**
     * A password.
     *
     * @param password The password.
     * @return The key.
     */
    static FileKey password(String password)
    {
        return new Password(password);
    }

    /**
     * A secret key.
     *
     * @param id What the key is.
     * @param key The 32-byte key.
     * @return The key.
     */
    static FileKey secret(String id, byte[] key)
    {
        return new Secret(id, key);
    }
}
