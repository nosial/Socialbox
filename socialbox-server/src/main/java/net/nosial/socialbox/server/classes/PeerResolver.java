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

import net.nosial.socialbox.enums.ProtocolConstant;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.accounts.AccountLogPage;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.cryptography.TypedKey;
import net.nosial.socialbox.objects.accounts.AccountState;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.ReachPass;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.classes.managers.AccountLogManager;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.classes.managers.BotManager;
import net.nosial.socialbox.server.classes.managers.InformationFieldManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.PictureManager;
import net.nosial.socialbox.server.objects.AccountRow;

import java.time.Duration;
import java.util.List;

public final class PeerResolver
{
    private static final Cache<String, Peer> REMOTE_PEERS = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(Duration.ofSeconds(60)).build();
    private static final Cache<String, String> MISSING_REMOTE = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(Duration.ofSeconds(30)).build();

    /**
     * Returns an active local account.
     *
     * @param address The address.
     * @return The account.
     * @throws SocialboxException With PEER_NOT_FOUND if there is no active account.
     */
    public static AccountRow requireLocalPeer(PeerAddress address)
    {
        AccountRow peer = requireLocalAccount(address);
        if(peer.status() == AccountStatus.DISABLED)
        {
            throw notFound(address);
        }

        return peer;
    }

    /**
     * Returns a registered local account, also one that an administrator disabled, which only {@link Reach} may answer for.
     *
     * @param address The address.
     * @return The account.
     * @throws SocialboxException With PEER_NOT_FOUND if there is none.
     */
    static AccountRow requireLocalAccount(PeerAddress address)
    {
        AccountRow peer = ServerIdentity.isLocal(address) && !address.isHost() ? AccountManager.getAccountByUsername(address.username()) : null;
        if(peer == null || peer.status() == AccountStatus.PENDING)
        {
            throw notFound(address);
        }

        return peer;
    }

    /**
     * Returns the answer for an address nobody holds, which is also the answer for an account a caller may not see
     *so the two cannot be told apart.
     *
     * @param address The address.
     * @return The exception to throw.
     */
    public static SocialboxException notFound(PeerAddress address)
    {
        return new SocialboxException(StandardError.PEER_NOT_FOUND, String.format("%s does not exist", address));
    }

    /**
     * Resolves a peer with what a caller may see of it. This server itself
     * ({@code host@domain}) answers with the profile its configuration sets. Peers of other domains are resolved through
     * their home server, with the caller's pass when it shows one.
     *
     * @param context The caller, null for this server itself, which sees what anyone may.
     * @param address The peer.
     * @param pass A reach pass of the peer, may be null.
     * @return The peer.
     * @throws SocialboxException With PEER_NOT_FOUND or RESOLUTION_FAILED.
     */
    public static Peer resolvePeer(RequestContext context, PeerAddress address, ReachPass pass)
    {
        if(ServerIdentity.isLocal(address))
        {
            if(address.isHost())
            {
                return new Peer(address, ServerIdentity.getHostKeyPair().publicKey(), Configuration.getInstanceConfiguration().profile(), List.of(), 0, null,
                        PictureManager.get(address.toString()));
            }

            if(context == null)
            {
                AccountRow peer = requireLocalPeer(address);
                if(!peer.discoverable())
                {
                    throw notFound(address);
                }

                return toPeer(peer, Reach.Access.PUBLIC);
            }

            Reach.Resolved resolved = Reach.require(context, address, Reach.Access.PUBLIC, pass, null, null);
            return toPeer(resolved.account(), resolved.access());
        }

        if(pass != null)
        {
            return checkRemote(address, Federation.withExternal(address.domain(), client -> client.resolvePeer(address, pass)));
        }

        String missing = MISSING_REMOTE.getIfPresent(address.toString());
        if(missing != null)
        {
            throw new SocialboxException(StandardError.PEER_NOT_FOUND, missing);
        }

        Peer cached = REMOTE_PEERS.getIfPresent(address.toString());
        if(cached != null)
        {
            return cached;
        }

        Peer peer;
        try
        {
            peer = Federation.withExternal(address.domain(), client -> client.resolvePeer(address));
        }
        catch(SocialboxException e)
        {
            if(e.is(StandardError.PEER_NOT_FOUND))
            {
                MISSING_REMOTE.put(address.toString(), String.valueOf(e.getMessage()));
            }

            throw e;
        }

        peer = checkRemote(address, peer);
        REMOTE_PEERS.put(address.toString(), peer);
        return peer;
    }

    /**
     * Checks that a remote resolution answer exists and belongs to the requested address, and removes a malformed picture.
     *
     * @param address The requested peer address.
     * @param peer The peer returned by the remote server.
     * @return The checked peer, possibly without its picture.
     * @throws SocialboxException With RESOLUTION_FAILED if the remote answer is missing or belongs to a different peer.
     */
    private static Peer checkRemote(PeerAddress address, Peer peer)
    {
        if(peer == null || !address.equals(peer.address()))
        {
            throw new SocialboxException(StandardError.RESOLUTION_FAILED, String.format("%s answered for a different peer", address.domain()));
        }

        if(peer.picture() != null && (!peer.picture().isWellFormed() || peer.picture().key() != null))
        {
            peer = new Peer(peer.address(), peer.accountKey(), peer.information(), peer.flags(), peer.registered(), peer.bot(), null);
        }

        return peer;
    }

    /**
     * Returns the view of a local account that an access allows: its fields up to that access's tier, and its picture
     * to whoever may resolve it.
     *
     * @param peer The account.
     * @param access What the viewer may see.
     * @return The peer.
     */
    public static Peer toPeer(AccountRow peer, Reach.Access access)
    {
        PeerAddress address = peer.getAddress();
        if(peer.status() == AccountStatus.MOVED)
        {
            return new Peer(address, peer.accountKey(), List.of(), List.of(), peer.created(), null, null, AccountLogManager.getState(peer).getAddress());
        }

        List<InformationField> fields = InformationFieldManager.getFields(peer.uuid());
        if(access != Reach.Access.OWNER)
        {
            fields = fields.stream().filter(field -> field.privacy() == PrivacyState.PUBLIC
                    || (field.privacy() == PrivacyState.CONTACTS && access == Reach.Access.CONTACTS)).toList();
        }

        return new Peer(address, peer.accountKey(), fields, List.copyOf(peer.flags()), peer.created(),
                address.isBot() ? BotManager.profile(peer.uuid()) : null,
                PictureManager.get(address.toString()));
    }

    /**
     * Forgets the cached profile of an address whose account is gone ({@code Federation}).
     *
     * @param address The address.
     */
    public static void forget(PeerAddress address)
    {
        REMOTE_PEERS.invalidate(address.toString());
        MISSING_REMOTE.invalidate(address.toString());
    }

    /**
     * Returns when the account an address belongs to now was created. Anything given to the address before then was
     * given to an earlier account, which was deleted rather than moved, and does not apply.
     *
     * @param address The account.
     * @return The time (ms).
     */
    public static long genesisTime(PeerAddress address)
    {
        AccountState known = ServerIdentity.isLocal(address) ? null : Federation.getKnownState(address);
        return (known != null && !known.isEmpty() ? known : resolveAccountState(address)).getGenesisTime();
    }

    /**
     * Returns whether something given to an address at a time was given to the account that holds it now. Clocks may
     * differ by the allowed skew.
     *
     * @param address The account.
     * @param given When it was given (ms).
     * @return True if it applies.
     */
    public static boolean givenToCurrent(PeerAddress address, long given)
    {
        return given + ProtocolConstant.MAX_CLOCK_SKEW.getValue() >= genesisTime(address);
    }

    /**
     * Returns the replayed account log of a peer, taken from this server's own records for local accounts and otherwise
     * from the peer's home server, verified against its standing and this server's pin.
     *
     * @param address The peer.
     * @return The state.
     * @throws SocialboxException If the peer does not exist or its home server's answers do not add up.
     */
    public static AccountState resolveAccountState(PeerAddress address)
    {
        if(ServerIdentity.isLocal(address))
        {
            return AccountLogManager.getState(requireLocalPeer(address));
        }

        Federation.RemoteAccount account = Federation.resolveRemoteAccount(address);
        if(!account.standing().isGood() && account.standing().status() != StandingStatus.SESSION_EXPIRED)
        {
            throw new SocialboxException(StandardError.PEER_NOT_FOUND, String.format("%s does not vouch for %s", address.domain(), address));
        }

        return account.state();
    }

    /**
     * Returns entries of an account log of another domain, passed on as its home server sent them; they are signed by
     * the account key, so the caller verifies them itself.
     *
     * @param address The peer.
     * @param after The seq after which to start, -1 for the whole log.
     * @param limit The maximum number of entries.
     * @param pass A reach pass of the peer the asker showed, may be null.
     * @param known A head of the peer's log the asker showed, may be null.
     * @param sessionKey A session key of the peer the asker showed, may be null.
     * @return The entries, oldest first, with the override receipts that name one of them.
     */
    public static AccountLogPage getAccountLog(PeerAddress address, long after, int limit, ReachPass pass, AccountLogHead known, TypedKey sessionKey)
    {
        AccountLogPage page = Federation.withExternal(address.domain(), client -> client.getAccountLogPage(address, after, pass, known, sessionKey));
        return new AccountLogPage(page.entries().subList(0, Math.min(page.entries().size(), limit)), page.receipts());
    }
}
