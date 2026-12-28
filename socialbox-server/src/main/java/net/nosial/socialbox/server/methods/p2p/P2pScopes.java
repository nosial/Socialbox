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

package net.nosial.socialbox.server.methods.p2p;

import net.nosial.socialbox.classes.BoardRules;
import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardState;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.server.classes.BotPolicy;
import net.nosial.socialbox.server.classes.Calls;
import net.nosial.socialbox.server.classes.Spaces;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.classes.rpc.RequestContext;

final class P2pScopes
{
    /**
     * Resolves a group call's scope and checks the caller may reach it.
     *
     * @param context The call.
     * @param scope The scope as given.
     * @param proof The access proof of a private scope.
     * @param method The calling method's name, which a proof is bound to.
     * @return The scope.
     * @throws SocialboxException With INVALID_ADDRESS, NOT_FOUND, ACCESS_INVALID, FORBIDDEN or BOT_REFUSED.
     */
    static SpaceAddressInterface require(RequestContext context, String scope, SpaceProof proof, String method)
    {
        SpaceAddressInterface space = Spaces.requireHosted(scope);
        if(!space.toString().equals(scope))
        {
            throw new SocialboxException(StandardError.INVALID_ADDRESS, "A scope is named by its canonical address");
        }

        BotPolicy.requireFeature(context, space instanceof ChatAddress ? BotFeature.GROUPS : BotFeature.BOARDS);
        if(space.isPrivate())
        {
            PrivateSpaceManager.requireAccess(context.getSession(), space, method, SpaceCryptography.digestContainer(scope), proof, false);
            PrivateSpaceManager.requireLive(space);
            return space;
        }

        PeerAddress account = context.getAddress();
        if(account == null || context.isHost() || !context.getSession().isAuthenticated())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "Accounts take part in a public scope's calls");
        }

        if(space instanceof ChatAddress chat)
        {
            ChatManager.requireReader(chat, account);
        }
        else
        {
            BoardManager.requireReader((BoardAddress) space, account);
        }

        return space;
    }

    /**
     * Returns what a public scope's own rules say of an account.
     *
     * @param space The scope, public.
     * @param account The account.
     * @return The standing.
     */
    static Calls.Standing standing(SpaceAddressInterface space, PeerAddress account)
    {
        if(space instanceof ChatAddress chat)
        {
            ChatState state = ChatManager.require(chat);
            boolean joined = ChatManager.isJoined(chat, account);
            return new Calls.Standing(state, ChatRules.isMember(state, account, joined), ChatRules.canPost(state, account, joined));
        }

        BoardState state = BoardManager.require((BoardAddress) space);
        return new Calls.Standing(state, BoardRules.participates(state, account) && BoardRules.canWrite(state, account), BoardRules.canPost(state, account));
    }
}
