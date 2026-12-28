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

import net.nosial.socialbox.interfaces.SpaceInviteInterface;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.util.List;

/**
 * The content of an {@code boards.invite} inbox message. It holds everything the invitee
 * needs to reach and read a private board, sealed to the invitee by the inbox, so nobody else, servers included, learns
 * it.
 *
 * @param board The board.
 * @param nonce The board's creation nonce, which its keys and name derive from.
 * @param secrets The secrets of the epochs the invitee may read, the newest last.
 * @param hostKeys The origin's host keys, so the invitee checks its first contact.
 * @param logHead The board log's head at invitation, to pin.
 * @param role The role offered.
 * @param ownerSecret The board's owner secret, only when the board is handed on to the recipient (with transfer); null
 *                    otherwise. The new owner replaces the owner key at once with one of its own.
 * @param permissions The administrator permissions offered with the administrator role. They are only shown, because
 *                    the signed {@code invite} entry in the board's log is what applies them, and members check it.
 */
public record BoardInvite(BoardAddress board, byte[] nonce, List<SpaceSecrets> secrets, List<HostKey> hostKeys, AccountLogHead logHead, SpaceRole role, byte[] ownerSecret, List<SpacePermission> permissions) implements SpaceInviteInterface
{
    /**
     * Normalizes the permissions.
     */
    public BoardInvite
    {
        secrets = secrets == null ? List.of() : List.copyOf(secrets);
        hostKeys = hostKeys == null ? List.of() : List.copyOf(hostKeys);
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SpaceAddressInterface space()
    {
        return this.board;
    }
}
