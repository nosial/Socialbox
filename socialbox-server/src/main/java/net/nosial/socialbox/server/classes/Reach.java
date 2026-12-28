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

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.contacts.GrantStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.classes.managers.RelationshipManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;

import java.util.Arrays;

public final class Reach
{
    /**
     * How much of an account a caller may see, least first.
     */
    public enum Access
    {
        /**
         * Nothing, the account answers as an unknown address.
         */
        NONE,

        /**
         * Its account log, standing and transparency proof, for a caller that already knew the account id, a head of the log or one of
         * its session keys, and so knew the account exists.
         */
        KEYS,

        /**
         * Its keys and PUBLIC fields.
         */
        PUBLIC,

        /**
         * Its keys, PUBLIC and CONTACTS fields: a contact holding a contact pass and its grant.
         */
        CONTACTS,

        /**
         * Everything: the account's own sessions.
         */
        OWNER;

        /**
         * Returns whether this access includes another.
         *
         * @param other The other.
         * @return True if at least as much.
         */
        public boolean includes(Access other)
        {
            return this.compareTo(other) >= 0;
        }
    }

    /**
     * Returns how much of a local account a caller may see.
     *
     * @param session The caller.
     * @param account The account.
     * @param pass A reach pass the caller showed, may be null.
     * @param known A head of the account's log or its account id (at seq 0) the caller showed, may be null.
     * @param sessionKey A session key of the account the caller showed, may be null.
     * @return The access.
     */
    public static Access of(SessionRow session, AccountRow account, ReachPass pass, AccountLogHead known, TypedKey sessionKey)
    {
        if(!session.isHost() && account.uuid().equals(session.getAccountUuid()))
        {
            return Access.OWNER;
        }

        boolean disabled = account.status() == AccountStatus.DISABLED;
        Access access = account.discoverable() && !disabled ? Access.PUBLIC : Access.NONE;
        if(!disabled && pass != null && pass.matches(account.reachKey()) && !RelationshipManager.isRevoked(account, pass.passUuid()))
        {
            access = max(access, pass.scope() == null ? Access.PUBLIC : Access.KEYS);
            PeerAddress caller = session.isHost() || !session.isAuthenticated() ? null : session.getAddress();
            if(pass.grant() != null && caller != null && caller.equals(pass.grant().grantee()) && account.getAddress().equals(pass.grant().grantor())
                    && RelationshipManager.check(pass.grant()).status() == GrantStatus.VALID
                    && PeerResolver.givenToCurrent(caller, pass.grant().issued()))
            {
                access = Access.CONTACTS;
            }
        }

        if(access == Access.NONE && (known != null || sessionKey != null))
        {
            AccountState state = AccountLogManager.getState(account);
            if((known != null && knows(state, known)) || (sessionKey != null && state.getSession(sessionKey) != null))
            {
                access = Access.KEYS;
            }
        }

        return access;
    }

    /**
     * Requires a caller to see at least some of a local account, and returns the account.
     *
     * @param context The caller.
     * @param address The account's address.
     * @param needed The least access needed.
     * @param pass A reach pass the caller showed, may be null.
     * @param known A head of the account's log or its account id (at seq 0) the caller showed, may be null.
     * @param sessionKey A session key of the account the caller showed, may be null.
     * @return The account and the access the caller has.
     * @throws SocialboxException With PEER_NOT_FOUND, the same answer as for an address nobody holds, otherwise.
     */
    public static Resolved require(RequestContext context, PeerAddress address, Access needed, ReachPass pass, AccountLogHead known, TypedKey sessionKey)
    {
        return require(context.getSession(), address, needed, pass, known, sessionKey);
    }

    /**
     * Requires a session to see at least some of a local account, and returns the account.
     *
     * @param session The caller.
     * @param address The account's address.
     * @param needed The least access needed.
     * @param pass A reach pass the caller showed, may be null.
     * @param known A head of the account's log or its account id (at seq 0) the caller showed, may be null.
     * @param sessionKey A session key of the account the caller showed, may be null.
     * @return The account and the access the caller has.
     * @throws SocialboxException With PEER_NOT_FOUND, the same answer as for an address nobody holds, otherwise.
     */
    public static Resolved require(SessionRow session, PeerAddress address, Access needed, ReachPass pass, AccountLogHead known, TypedKey sessionKey)
    {
        AccountRow account = PeerResolver.requireLocalAccount(address);
        Access access = of(session, account, pass, known, sessionKey);
        if(!access.includes(needed))
        {
            throw PeerResolver.notFound(address);
        }

        return new Resolved(account, access);
    }

    /**
     * Returns whether the account state is known by the supplied log head or account identifier.
     *
     * @param state The account state to check.
     * @param known The known account log head, or the account id at sequence 0.
     * @return True if the known value identifies a non-empty state by an extending log head or by the account id at sequence 0, otherwise false.
     */
    private static boolean knows(AccountState state, AccountLogHead known)
    {
        return known.hash() != null && !state.isEmpty() && (state.extendsHead(known.seq(), known.hash()) ||
                (known.seq() == 0 && Arrays.equals(state.getAccountId(), known.hash())));
    }

    /**
     * Returns the greater of two access levels.
     *
     * @param a The first access.
     * @param b The second access.
     * @return The access level that includes the other.
     */
    private static Access max(Access a, Access b)
    {
        return a.includes(b) ? a : b;
    }

    /**
     * A local account and how much of it a caller may see.
     *
     * @param account The account.
     * @param access The access.
     */
    public record Resolved(AccountRow account, Access access)
    {
    }
}
