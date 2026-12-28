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

package net.nosial.socialbox.enums;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * The function sets built into the protocol. Every method, event type, error code, sync collection and
 * inbox message type belongs to one. A server lists the function sets it runs as its {@code capabilities} in its
 * signed server information (a server may run only boards, or only files and the inbox), and clients only call
 * methods of function sets a server lists.
 * <p>
 * Function sets have no versions of their own: each is part of the protocol and follows its version.
 */
public enum FunctionSet implements NamedEnumInterface
{
    /**
     * A function set this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN("unknown", -1),

    /**
     * The core: discovery, identity, sessions, RPC, federation, the sync store, contacts, events and the data plane.
     */
    CORE("core", 0),

    /**
     * Files: end-to-end encrypted uploads hosted on a server, shared per peer, and referenced by the other
     * function sets.
     */
    FILES("files", 1),

    /**
     * The inbox: end-to-end encrypted mail between accounts and the typed messages (notifications,
     * invitations, shared files) every function set sends.
     */
    INBOX("inbox", 2),

    /**
     * Boards: community, personal and private (end-to-end encrypted) boards of signed posts, comments and votes.
     */
    BOARDS("boards", 3),

    /**
     * Chats: end-to-end encrypted direct chats between two accounts, public group chats and private (end-to-end
     * encrypted) group chats of signed messages.
     */
    CHATS("chats", 4),

    /**
     * The proxy: the home server tunnels its accounts' own end-to-end sessions to other Socialbox servers, so those
     * servers see the home server's network address instead of the client's. It forwards opaque sealed traffic and
     * nothing else.
     */
    PROXY("proxy", 5),

    /**
     * Bots: accounts whose username ends in {@code bot}, made and configured by their owners, whose keys their server
     * holds; they bridge other networks and take part in public spaces.
     */
    BOTS("bots", 6),

    /**
     * Reports: accounts report content, accounts, hosts and links to the server that answers for them. The method and
     * its checks are fixed, and how a server handles reports is its own choice.
     */
    REPORTS("reports", 7),

    /**
     * Management. The home server's administrators, the local accounts its configuration names, manage its accounts,
     * hosted spaces and reports. Only local sessions of administrators may use it, and servers advertise it only to
     * them, never in their server information.
     */
    MANAGEMENT("management", 8),

    /**
     * Direct connections between devices. Servers help the devices of a direct chat, a group chat or a board find and
     * ring each other and run group calls, and the devices connect over WebRTC, so the media never passes through a
     * server that could read it.
     */
    P2P("p2p", 9);

    private final String name;
    private final int index;

    FunctionSet(String name, int index)
    {
        this.name = name;
        this.index = index;
    }

    /**
     * Returns the function set's index, its method ordinal in the bootstrap Session interface.
     *
     * @return The index, -1 for unknown.
     */
    public int getIndex()
    {
        return this.index;
    }

    /**
     * Returns the function set's name, e.g. {@code inbox}, which is also the capability servers advertise for it
     *
     *
     * @return The name.
     */
    @Override
    public String getName()
    {
        return this.name;
    }

    /**
     * Returns the name of a sync collection of this function set, e.g. {@code inbox.state}.
     *
     * @param collection The collection's short name.
     * @return The full collection name.
     */
    public String collection(String collection)
    {
        return this.name + "." + collection;
    }

}
