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

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.ServerIdentity;

import java.util.UUID;

public final class OtpManager
{
    /**
     * Returns whether an account has a one-time password secret.
     *
     * @param accountUuid The account.
     * @return True if set.
     */
    public static boolean hasOtp(UUID accountUuid)
    {
        return DatabaseConnection.count("SELECT COUNT(*) FROM authentication_factors WHERE account_uuid=? AND type='otp'", accountUuid) > 0;
    }

    /**
     * Sets the secret of an account that has none.
     *
     * @param accountUuid The account.
     * @param secret The secret.
     * @return False if it has one already, which is kept.
     */
    public static boolean setSecret(UUID accountUuid, byte[] secret)
    {
        byte[] sealed = Cryptography.seal(ServerIdentity.getInternalKey(), secret, additionalData(accountUuid));
        return DatabaseConnection.update("""
                INSERT IGNORE INTO authentication_factors (account_uuid, type, secret, last_used_step, updated)
                VALUES (?, 'otp', ?, 0, ?)
                """, accountUuid, Base64Url.encode(sealed), System.currentTimeMillis()) > 0;
    }

    /**
     * Verifies a code and consumes it.
     *
     * @param accountUuid The account.
     * @param code The code.
     * @return True if the code is valid and was not used before.
     */
    public static boolean verify(UUID accountUuid, String code)
    {
        String stored = DatabaseConnection.queryOne("SELECT secret FROM authentication_factors WHERE account_uuid=? AND type='otp'",
                resultSet -> resultSet.getString("secret"), accountUuid);
        if(stored == null)
        {
            return false;
        }

        byte[] secret = ServerIdentity.unseal(Base64Url.decode(stored), additionalData(accountUuid));
        long step = Totp.match(secret, code, System.currentTimeMillis() / 1000L);
        return step >= 0 && DatabaseConnection.update("""
                UPDATE authentication_factors
                SET last_used_step=?
                WHERE account_uuid=? AND type='otp' AND last_used_step < ?
                """, step, accountUuid, step) == 1;
    }

    /**
     * Deletes an account's secret.
     *
     * @param accountUuid The account.
     */
    public static void deleteSecret(UUID accountUuid)
    {
        DatabaseConnection.update("DELETE FROM authentication_factors WHERE account_uuid=? AND type='otp'", accountUuid);
    }

    /**
     * Returns the additional data binding a sealed secret to its account, so secrets cannot be swapped between rows.
     *
     * @param accountUuid The account.
     * @return The additional data.
     */
    private static byte[] additionalData(UUID accountUuid)
    {
        return LpWriter.label(DomainLabel.OTP_SECRET).uuid(accountUuid).toByteArray();
    }
}
