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

package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.security.SecureRandom;
import java.util.Locale;

public final class RecoveryCode
{
    public static final int GROUPS = 13;
    private static final int SEED_LENGTH = 32;
    private static final int GROUP_LENGTH = 4;

    private final byte[] seed;

    /**
     * Creates a code from its seed.
     *
     * @param seed The seed.
     */
    private RecoveryCode(byte[] seed)
    {
        this.seed = seed;
    }

    /**
     * Makes a new code.
     *
     * @return The code.
     */
    public static RecoveryCode generate()
    {
        byte[] seed = new byte[SEED_LENGTH];
        new SecureRandom().nextBytes(seed);
        return new RecoveryCode(seed);
    }

    /**
     * Reads a code the user typed.
     *
     * @param code The code. Case, spaces and hyphens do not matter.
     * @return The code.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if it is not a recovery code.
     */
    public static RecoveryCode parse(String code)
    {
        byte[] seed;
        try
        {
            seed = code == null ? null : Totp.base32Decode(plain(code));
        }
        catch(IllegalArgumentException e)
        {
            seed = null;
        }

        if(seed == null || seed.length != SEED_LENGTH)
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "A recovery code is 52 base32 characters");
        }

        return new RecoveryCode(seed);
    }

    /**
     * Returns the recovery key pair.
     *
     * @return The key pair.
     */
    public SigningKeyPair keyPair()
    {
        return Cryptography.signingKeyPairFromSeed(this.seed);
    }

    /**
     * Returns the recovery key as the account log holds it.
     *
     * @return The public key.
     */
    public TypedKey publicKey()
    {
        return this.keyPair().publicKey();
    }

    /**
     * Returns whether the user typed one group of the code right, which shows that it was written down.
     *
     * @param index Which group, from 0 to {@link #GROUPS} - 1.
     * @param typed What the user typed.
     * @return True if it is that group.
     */
    public boolean isGroup(int index, String typed)
    {
        return typed != null && this.format().split(" ")[index].equals(plain(typed));
    }

    /**
     * Returns the code for the user to write down.
     *
     * @return 52 base32 characters in groups of four.
     */
    public String format()
    {
        String plain = Totp.base32Encode(this.seed).replace("=", "");
        StringBuilder code = new StringBuilder();
        for(int i = 0; i < plain.length(); i += GROUP_LENGTH)
        {
            code.append(i == 0 ? "" : " ").append(plain, i, Math.min(plain.length(), i + GROUP_LENGTH));
        }

        return code.toString();
    }

    /**
     * Returns the code's seed.
     *
     * @return The seed.
     */
    private static String plain(String typed)
    {
        return typed.replace(" ", "").replace("-", "").toUpperCase(Locale.ROOT);
    }
}
