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

package net.nosial.socialbox.objects;

import net.nosial.socialbox.classes.Pictures;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.Objects;

/**
 * An identity of another network or service that content speaks for, {@code alice@gmail.com} in mail a bridge relays,
 * {@code @john} or {@code 48151623} in a bridged chat. It is a mask the author wears. The author signs it as part of its
 * content and stays the author, so clients always show the signed author with it ("John via TelegramBot@coffee.com").
 * <p>
 * An alias is never a Socialbox address, even when it reads like one. Nothing parses, folds, resolves, links or mentions
 * it. Only bots and hosts speak for aliases ({@link #mayUse}), servers refuse aliases of anyone else on public content,
 * and clients ignore them on sealed content.
 *
 * @param address The network's own name for the identity, literal text.
 * @param name A display name, null if none.
 * @param network The network's name, e.g. {@code telegram}, null if none.
 * @param picture The identity's picture, which the author's own server keeps ({@code botsPutPicture}), null if none.
 */
public record Alias(String address, String name, String network, Picture picture)
{
    public static final int MAX_ADDRESS = 320;
    public static final int MAX_NAME = 256;
    public static final int MAX_NETWORK = 64;

    /**
     * Creates an alias without a picture.
     *
     * @param address The network's own name for the identity.
     * @param name A display name, null if none.
     * @param network The network's name, null if none.
     */
    public Alias(String address, String name, String network)
    {
        this(address, name, network, null);
    }

    /**
     * Returns this alias with a picture.
     *
     * @param picture The picture, null for none.
     * @return The alias.
     */
    public Alias withPicture(Picture picture)
    {
        return new Alias(this.address, this.name, this.network, picture);
    }

    /**
     * Returns whether the alias has a sane shape, bounded labels without control characters and a picture within the
     * bounds of alias pictures.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return Validate.text(this.address, MAX_ADDRESS) &&
                Validate.optionalText(this.name, MAX_NAME) &&
                Validate.optionalText(this.network, MAX_NETWORK) &&
                (this.picture == null || Pictures.isAliasPicture(this.picture));
    }

    /**
     * Returns whether two aliases are the same identity, whatever name and picture they show.
     *
     * @param first An alias, null for none.
     * @param second Another, null for none.
     * @return True if both are the same address of the same network, or both are none.
     */
    public static boolean isSame(Alias first, Alias second)
    {
        return Objects.equals(key(first), key(second));
    }

    /**
     * Returns whether an author may speak for aliases at all, only bots and hosts do. Anyone can tell a
     * bot or a host from its address, so a receiving client decides this without asking a server.
     *
     * @param author The signed author.
     * @return True for bots and hosts.
     */
    public static boolean mayUse(PeerAddress author)
    {
        return author != null && (author.isBot() || author.isHost());
    }

    /**
     * Returns the key a direct chat is registered by for an alias, the hash (hex) of
     * {@code str(network, empty for none) || str(address)}. Servers see this key and never the alias.
     *
     * @param alias The alias, null for none.
     * @return The key, null for none.
     */
    public static String key(Alias alias)
    {
        return alias == null ? null : Cryptography.hashHex(new LpWriter().str(alias.network == null ? "" : alias.network).str(alias.address).toByteArray());
    }

    /**
     * Returns whether a value has the shape of an alias key ({@link #key}), 64 lowercase hex digits.
     *
     * @param key The value.
     * @return True if it does.
     */
    public static boolean isKey(String key)
    {
        return key != null && key.matches("[0-9a-f]{64}");
    }
}
