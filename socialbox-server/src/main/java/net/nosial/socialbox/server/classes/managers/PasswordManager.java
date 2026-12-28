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

package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.cryptography.Algorithm;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.server.classes.DatabaseConnection;

import java.util.UUID;

public final class PasswordManager
{
    /**
     * Returns whether an account has a password.
     *
     * @param accountUuid The account.
     * @return True if a password is set.
     */
    public static boolean hasPassword(UUID accountUuid)
    {
        return DatabaseConnection.count("SELECT COUNT(*) FROM authentication_factors WHERE account_uuid=? AND type='password'", accountUuid.toString()) > 0;
    }

    /**
     * Sets the first password of an account.
     *
     * @param accountUuid The account.
     * @param key The public key of the password.
     * @return False if it has one already, which is kept.
     */
    public static boolean addPassword(UUID accountUuid, TypedKey key)
    {
        return DatabaseConnection.update("INSERT IGNORE INTO authentication_factors (account_uuid, type, secret, last_used_step, updated) VALUES (?, 'password', ?, 0, ?)",
                accountUuid.toString(), key.toString(), System.currentTimeMillis()) > 0;
    }

    /**
     * Sets or replaces an account's password.
     *
     * @param accountUuid The account.
     * @param key The public key of the password.
     */
    public static void setPassword(UUID accountUuid, TypedKey key)
    {
        DatabaseConnection.update("REPLACE INTO authentication_factors (account_uuid, type, secret, last_used_step, updated) VALUES (?, 'password', ?, 0, ?)",
                accountUuid.toString(), key.toString(), System.currentTimeMillis());
    }

    /**
     * Returns the public key of an account's password.
     *
     * @param accountUuid The account.
     * @return The key, null if it has no password.
     */
    public static TypedKey getKey(UUID accountUuid)
    {
        return DatabaseConnection.queryOne("SELECT secret FROM authentication_factors WHERE account_uuid=? AND type='password'",
                resultSet -> TypedKey.parse(resultSet.getString("secret")), accountUuid.toString());
    }

    /**
     * Deletes an account's password.
     *
     * @param accountUuid The account.
     */
    public static void deletePassword(UUID accountUuid)
    {
        DatabaseConnection.update("DELETE FROM authentication_factors WHERE account_uuid=? AND type='password'", accountUuid.toString());
    }

    /**
     * Requires the public key of a new password to be a signing key.
     *
     * @param key The key sent.
     * @return The key.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if it is not one.
     */
    public static TypedKey requireKey(TypedKey key)
    {
        if(key == null || !key.isAlgorithm(Algorithm.ML_DSA_65))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A password is set as the public key derived from it");
        }

        return key;
    }
}
