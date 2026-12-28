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

import net.nosial.socialbox.classes.cryptography.SpaceCryptography;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.spaces.SpaceProof;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.objects.SessionRow;

public final class ChatAccess
{
    /**
     * Resolves a followed chat and checks access to it.
     *
     * @param session The calling session.
     * @param address The chat.
     * @param proof The proof of a private chat, null for a public one.
     * @param method The calling method's name.
     * @return The chat.
     * @throws SocialboxException With NOT_FOUND or ACCESS_INVALID.
     */
    public static ChatAddress require(SessionRow session, String address, SpaceProof proof, String method)
    {
        ChatAddress chat = ChatAddress.parse(address);
        if(!chat.domain().equals(ServerIdentity.getDomain()))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, "This server hosts no such chat");
        }

        if(chat.isPrivate())
        {
            PrivateSpaceManager.requireAccess(session, chat, method, SpaceCryptography.digestContainer(chat.toString()), proof, false);
        }
        else
        {
            ChatManager.require(chat);
        }

        return chat;
    }
}
