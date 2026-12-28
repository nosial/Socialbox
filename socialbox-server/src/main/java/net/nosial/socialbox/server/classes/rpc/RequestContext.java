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

package net.nosial.socialbox.server.classes.rpc;

import net.nosial.socialbox.classes.rpc.RpcState;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.interfaces.ConnectionInterface;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;

import java.net.InetAddress;

public final class RequestContext
{
    private final SessionRow session;
    private final TransportType transport;
    private final ConnectionInterface connection;
    private final InetAddress remoteAddress;
    private AccountRow peer;
    private RpcState.Call<RequestContext> call;

    /**
     * Creates a request context.
     *
     * @param session The session.
     * @param transport The transport.
     * @param connection The connection, null for HTTP.
     * @param remoteAddress The client's network address, null if unknown.
     */
    public RequestContext(SessionRow session, TransportType transport, ConnectionInterface connection, InetAddress remoteAddress)
    {
        this.session = session;
        this.transport = transport;
        this.connection = connection;
        this.remoteAddress = remoteAddress;
    }

    /**
     * Returns the RPC call being served, whose capabilities a method may keep.
     *
     * @return The call.
     */
    public RpcState.Call<RequestContext> getCall()
    {
        if(this.call == null)
        {
            throw new IllegalStateException("No call is being served");
        }

        return this.call;
    }

    /**
     * Sets the RPC call being served. Calls of one envelope run one after another on its thread.
     *
     * @param call The call.
     */
    public void setCall(RpcState.Call<RequestContext> call)
    {
        this.call = call;
    }

    /**
     * Returns the client's network address.
     *
     * @return The address, null if unknown.
     */
    public InetAddress getRemoteAddress()
    {
        return this.remoteAddress;
    }

    /**
     * Returns the session.
     *
     * @return The session.
     */
    public SessionRow getSession()
    {
        return this.session;
    }

    /**
     * Returns the transport.
     *
     * @return The transport.
     */
    public TransportType getTransport()
    {
        return this.transport;
    }

    /**
     * Returns the connection.
     *
     * @return The connection, null for HTTP.
     */
    public ConnectionInterface getConnection()
    {
        return this.connection;
    }

    /**
     * Returns the address the session acts as.
     *
     * @return The address, null when anonymous.
     */
    public PeerAddress getAddress()
    {
        return this.session.getAddress();
    }

    /**
     * Returns whether the session is a server acting as {@code host@domain}.
     *
     * @return True for host sessions.
     */
    public boolean isHost()
    {
        return this.session.isHost();
    }

    /**
     * Returns whether the caller is another server, not this server's operator.
     *
     * @return True for sessions of other servers.
     */
    public boolean isRemoteHost()
    {
        return this.isHost() && !ServerIdentity.isLocal(this.session.getAddress());
    }

    /**
     * Returns the domain of a host session.
     *
     * @return The other server's domain.
     */
    public String getHostDomain()
    {
        return this.session.getAddress().domain();
    }

    /**
     * Returns the local account of the session.
     *
     * @return The account.
     * @throws SocialboxException If the session has no local account.
     */
    public AccountRow requireAccount()
    {
        if(this.peer == null)
        {
            if(this.session.getAccountUuid() == null)
            {
                throw new SocialboxException(StandardError.METHOD_NOT_ALLOWED, "The session has no local account");
            }

            this.peer = AccountManager.getAccount(this.session.getAccountUuid());
            if(this.peer == null)
            {
                throw new SocialboxException(StandardError.PEER_NOT_FOUND, "The session's account no longer exists");
            }
        }

        return this.peer;
    }
}
