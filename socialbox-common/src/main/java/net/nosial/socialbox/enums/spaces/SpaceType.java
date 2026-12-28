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

package net.nosial.socialbox.enums.spaces;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.cryptography.DomainLabel;

public enum SpaceType
{
    /**
     * Boards ({@code !name@domain}).
     */
    BOARD(FunctionSet.BOARDS, DomainLabel.BOARD_NAME, DomainLabel.BOARD_ACCESS, DomainLabel.BOARD_ADMIN, DomainLabel.BOARD_OWNER, DomainLabel.BOARD_CONTENT,
            DomainLabel.BOARD_RECORD, DomainLabel.BOARD_SIGNAL_KEY, DomainLabel.BOARD_SLOT, DomainLabel.BOARD_SEAL),

    /**
     * Group chats ({@code #name@domain}).
     */
    CHAT(FunctionSet.CHATS, DomainLabel.CHAT_NAME, DomainLabel.CHAT_ACCESS, DomainLabel.CHAT_ADMIN, DomainLabel.CHAT_OWNER, DomainLabel.CHAT_CONTENT,
            DomainLabel.CHAT_RECORD, DomainLabel.CHAT_SIGNAL_KEY, DomainLabel.CHAT_SLOT, DomainLabel.CHAT_SEAL);

    private final FunctionSet functionSet;
    private final DomainLabel name;
    private final DomainLabel access;
    private final DomainLabel admin;
    private final DomainLabel owner;
    private final DomainLabel content;
    private final DomainLabel record;
    private final DomainLabel signal;
    private final DomainLabel slot;
    private final DomainLabel seal;

    SpaceType(FunctionSet functionSet, DomainLabel name, DomainLabel access, DomainLabel admin, DomainLabel owner, DomainLabel content,
              DomainLabel record, DomainLabel signal, DomainLabel slot, DomainLabel seal)
    {
        this.functionSet = functionSet;
        this.name = name;
        this.access = access;
        this.admin = admin;
        this.owner = owner;
        this.content = content;
        this.record = record;
        this.signal = signal;
        this.slot = slot;
        this.seal = seal;
    }

    /**
     * Returns the function set that runs this type of space.
     *
     * @return The function set.
     */
    public FunctionSet getFunctionSet()
    {
        return this.functionSet;
    }

    /**
     * Returns the label a private space's name derives under.
     *
     * @return The label.
     */
    public DomainLabel nameLabel()
    {
        return this.name;
    }

    /**
     * Returns the label of the member access key and of every proof.
     *
     * @return The label.
     */
    public DomainLabel accessLabel()
    {
        return this.access;
    }

    /**
     * Returns the label of the administrator key.
     *
     * @return The label.
     */
    public DomainLabel adminLabel()
    {
        return this.admin;
    }

    /**
     * Returns the label of the owner key.
     *
     * @return The label.
     */
    public DomainLabel ownerLabel()
    {
        return this.owner;
    }

    /**
     * Returns the label of the content key and of every sealed record.
     *
     * @return The label.
     */
    public DomainLabel contentLabel()
    {
        return this.content;
    }


    /**
     * Returns the label of the key each record has of its own.
     *
     * @return The label.
     */
    public DomainLabel recordLabel()
    {
        return this.record;
    }

    /**
     * Returns the label of the key typing and call signals are sealed under.
     *
     * @return The label.
     */
    public DomainLabel signalLabel()
    {
        return this.signal;
    }

    /**
     * Returns the label of a rekey's slot tags and of their key.
     *
     * @return The label.
     */
    public DomainLabel slotLabel()
    {
        return this.slot;
    }

    /**
     * Returns the label of secrets sealed to one account.
     *
     * @return The label.
     */
    public DomainLabel sealLabel()
    {
        return this.seal;
    }
}
