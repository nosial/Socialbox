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
