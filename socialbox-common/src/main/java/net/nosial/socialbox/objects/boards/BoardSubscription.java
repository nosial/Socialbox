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

package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.enums.boards.BoardType;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceSubscriptionInterface;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.util.List;

/**
 * A board the user follows, one record of the sealed {@code boards.subscriptions} collection, so the user's server
 * never learns which boards the user follows and every device follows the same ones.
 *
 * @param board The board.
 * @param type The type.
 * @param added When it was followed (ms).
 * @param logHead The pinned head of the board's log, null if not seen yet.
 * @param nonce A private board's creation nonce, null otherwise.
 * @param secrets A private board's secrets, empty otherwise.
 * @param ownerSecret A private board's owner secret, held only while this account owns the board; null otherwise.
 */
public record BoardSubscription(BoardAddress board, BoardType type, long added, AccountLogHead logHead, byte[] nonce, List<SpaceSecrets> secrets, byte[] ownerSecret) implements SpaceSubscriptionInterface
{
    /**
     * Normalizes the secrets.
     */
    public BoardSubscription
    {
        secrets = secrets == null ? List.of() : List.copyOf(secrets);
    }

    @Override
    public SpaceAddressInterface space()
    {
        return this.board;
    }

    @Override
    public BoardSubscription withKeys(AccountLogHead head, List<SpaceSecrets> secrets, byte[] ownerSecret)
    {
        return new BoardSubscription(this.board, this.type, this.added, head, this.nonce, secrets, ownerSecret);
    }
}
