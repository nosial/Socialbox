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

import net.nosial.socialbox.server.classes.ContainerName;
import net.nosial.socialbox.server.enums.ContainerType;
import net.nosial.socialbox.server.enums.ServerLimit;
import java.util.Set;
import java.util.UUID;

import net.nosial.socialbox.classes.ChatRules;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.managers.AccountManager;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.classes.managers.PrivateSpaceManager;
import net.nosial.socialbox.server.interfaces.FileContainerProviderInterface;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;

public final class ChatFileProvider implements FileContainerProviderInterface
{
    @Override
    public Set<ContainerType> getTypes()
    {
        return Set.of(ContainerType.CHAT, ContainerType.DIRECT);
    }

    @Override
    public boolean canUpload(SessionRow session, String container, long sealedSize, byte[] proof)
    {
        UUID direct = ContainerName.direct(container);
        if(direct != null)
        {
            return session.getAccountUuid() != null && DirectChatManager.peerOf(session.getAccountUuid(), direct) != null;
        }

        ChatAddress chat = ContainerName.chat(container);
        if(chat == null)
        {
            return false;
        }

        if(chat.isPrivate())
        {
            return PrivateSpaceManager.hasContainerAccess(session, chat, container, "filesCreate", proof);
        }

        ChatState state = ChatManager.state(chat);
        PeerAddress account = session.getAddress();
        return state != null && state.exists() && account != null && !session.isHost() && state.getSettings().files() &&
                ChatRules.canPost(state, account, ChatManager.isJoined(chat, account));
    }

    @Override
    public boolean canRead(SessionRow session, FileInfo file, byte[] proof)
    {
        UUID direct = ContainerName.direct(file.container());
        if(direct != null)
        {
            AccountRow owner = file.owner() == null ? null : AccountManager.getAccountByUsername(file.owner().username());
            PeerAddress peer = owner == null ? null : DirectChatManager.peerOf(owner.uuid(), direct);
            // The chat's peer as it was when the file was uploaded, not a later account that took the address
            return peer != null && peer.equals(session.getAddress()) && PeerResolver.givenToCurrent(peer, file.created());
        }

        ChatAddress chat = ContainerName.chat(file.container());
        if(chat == null)
        {
            return false;
        }

        if(chat.isPrivate())
        {
            return PrivateSpaceManager.hasContainerAccess(session, chat, file.container(), "filesOpen", proof);
        }

        ChatState state = ChatManager.state(chat);
        return state != null && state.exists() && ChatManager.isJoined(chat, session.getAddress());
    }

    @Override
    public boolean canContinue(SessionRow session, FileInfo file)
    {
        ChatAddress chat = ContainerName.chat(file.container());
        // A private chat's files continue only for the session that opened them with a proof, while the chat lasts
        return chat != null && chat.isPrivate() ? FileManager.wasOpened(session, file) && PrivateSpaceManager.exists(chat) : this.canRead(session, file, null);
    }

    @Override
    public boolean reserve(String container, long sealedSize)
    {
        ChatAddress chat = ContainerName.chat(container);
        if(chat == null)
        {
            return false;
        }

        return chat.isPrivate() ? PrivateSpaceManager.reserve(chat, sealedSize) : ChatManager.reserve(chat, sealedSize);
    }

    @Override
    public long getCapacity(String container)
    {
        ChatAddress chat = ContainerName.chat(container);
        return chat == null || chat.isPrivate() ? 0 : Configuration.getLimitsConfiguration().get(ServerLimit.CHATS_MAX_FILE_BYTES);
    }

    @Override
    public long getRemaining(String container)
    {
        return this.getCapacity(container) - DatabaseConnection.count("SELECT IFNULL(MAX(file_bytes), 0) FROM chats WHERE address=?", container);
    }

    @Override
    public void release(String container, long sealedSize)
    {
        ChatAddress chat = ContainerName.chat(container);
        if(chat != null && chat.isPrivate())
        {
            PrivateSpaceManager.release(chat, sealedSize);
        }
        else if(chat != null)
        {
            ChatManager.release(chat, sealedSize);
        }
    }
}
