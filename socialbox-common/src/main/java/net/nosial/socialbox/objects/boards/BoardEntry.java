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

import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.interfaces.SpaceEntryInterface;
import net.nosial.socialbox.enums.boards.BoardEntryType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;
import java.util.UUID;

/**
 * One entry of a board's log: how the board is governed (its creation, settings, roles, membership, bans and
 * moderation), signed by a session of the account that acted and chained to the previous entry like the account log.
 * <p>
 * {@code until} is 0 for a ban or mute that never ends and for every other type.
 * Nobody but the actor can produce an entry, so neither the origin server nor anyone else can change roles or
 * settings in an owner's name; readers pin the log's head, so its history cannot be rewritten for them.
 *
 * @param board The board.
 * @param seq The position, from 0.
 * @param prev The hash of the previous entry, empty at 0.
 * @param type The type.
 * @param actor The account that acted.
 * @param target The account acted on (roles, invites, bans), may be null.
 * @param role The role given (ROLE), or offered (INVITE), may be null.
 * @param permissions The permissions given (ROLE) or offered (INVITE) to an administrator, empty otherwise.
 * @param settings The settings (CREATE, SETTINGS), may be null.
 * @param itemUuid The post or comment acted on (REMOVE_ITEM, PIN, LOCK, ...), may be null.
 * @param until When a BAN or MUTE ends (ms), 0 for never and for every other type.
 * @param epochKeys A private space's commitment to the keys of the epoch a CREATE or REKEY starts, empty otherwise.
 * @param time When it was signed (ms).
 * @param signer The actor's session key.
 * @param signature The signature.
 */
public record BoardEntry(BoardAddress board, long seq, byte[] prev, BoardEntryType type, PeerAddress actor, PeerAddress target, SpaceRole role,
                         List<SpacePermission> permissions, BoardSettings settings, UUID itemUuid, long until, byte[] epochKeys, long time, TypedKey signer, byte[] signature) implements SpaceEntryInterface
{
    /**
     * Normalizes the permissions.
     */
    public BoardEntry
    {
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
        prev = prev == null ? new byte[0] : prev;
        epochKeys = epochKeys == null ? new byte[0] : epochKeys;
    }

    /**
     * Creates a signed entry.
     *
     * @param board The board.
     * @param head The log so far.
     * @param type The type.
     * @param actor The acting account.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param itemUuid The item acted on, may be null.
     * @param session The actor's session key pair.
     * @return The entry.
     */
    public static BoardEntry create(BoardAddress board, BoardState head, BoardEntryType type, PeerAddress actor, PeerAddress target, SpaceRole role,
                                    List<SpacePermission> permissions, BoardSettings settings, UUID itemUuid, SigningKeyPair session)
    {
        return create(board, head, type, actor, target, role, permissions, settings, itemUuid, 0, session);
    }

    /**
     * Creates a signed entry that may end (a BAN or MUTE with an end).
     *
     * @param board The board.
     * @param head The log so far.
     * @param type The type.
     * @param actor The acting account.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param itemUuid The item acted on, may be null.
     * @param until When a ban or mute ends (ms), 0 for never.
     * @param session The actor's session key pair.
     * @return The entry.
     */
    public static BoardEntry create(BoardAddress board, BoardState head, BoardEntryType type, PeerAddress actor, PeerAddress target, SpaceRole role,
                                    List<SpacePermission> permissions, BoardSettings settings, UUID itemUuid, long until, SigningKeyPair session)
    {
        return create(board, head, type, actor, target, role, permissions, settings, itemUuid, until, null, session);
    }

    /**
     * Creates a signed entry that may carry a private space's epoch commitment (a CREATE or REKEY).
     *
     * @param board The board.
     * @param head The log so far.
     * @param type The type.
     * @param actor The acting account.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param itemUuid The item acted on, may be null.
     * @param until When a ban or mute ends (ms), 0 for never.
     * @param epochKeys The epoch commitment, null for none.
     * @param session The actor's session key pair.
     * @return The entry.
     */
    public static BoardEntry create(BoardAddress board, BoardState head, BoardEntryType type, PeerAddress actor, PeerAddress target, SpaceRole role,
                                    List<SpacePermission> permissions, BoardSettings settings, UUID itemUuid, long until, byte[] epochKeys, SigningKeyPair session)
    {
        long seq = head == null ? 0 : head.getSeq() + 1;
        byte[] prev = head == null || head.getHash() == null ? new byte[0] : head.getHash();
        long time = System.currentTimeMillis();
        BoardEntry unsigned = new BoardEntry(board, seq, prev, type, actor, target, role, permissions, settings, itemUuid, until, epochKeys, time, session.publicKey(), new byte[0]);
        return new BoardEntry(board, seq, prev, type, actor, target, role, permissions, settings, itemUuid, until, epochKeys, time, session.publicKey(), session.sign(unsigned.tbs()));
    }

    @Override
    public SpaceAddressInterface space()
    {
        return this.board;
    }

    @Override
    public byte[] tbs()
    {
        return SpaceEntryInterface.tbs(DomainLabel.BOARD_ENTRY, this);
    }

    @Override
    public boolean isWellFormed()
    {
        return SpaceEntryInterface.isWellFormed(this, BoardEntryType.UNKNOWN);
    }
}
