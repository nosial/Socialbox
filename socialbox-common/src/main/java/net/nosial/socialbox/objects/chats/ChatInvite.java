package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.interfaces.SpaceInviteInterface;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.enums.chats.ChatType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.accounts.AccountLogHead;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.server.HostKey;
import net.nosial.socialbox.objects.spaces.SpaceSecrets;

import java.util.List;
import java.util.UUID;

/**
 * The content of a {@code chats.invite} (and {@code chats.rekey}) inbox message, sealed to the invitee by the inbox.
 * What it carries depends on the type of chat.
 * <ul>
 *     <li>A direct chat carries its id and first key ({@code chat_uuid}, {@code key}, {@code epoch}).</li>
 *     <li>A private group carries its nonce, the secrets of the epochs the invitee may read, the origin's host keys
 *     and the log head (and the owner secret when the group is handed on).</li>
 *     <li>A public group carries only its address (the invitation itself is a log entry on its origin).</li>
 * </ul>
 *
 * @param type The type of chat.
 * @param chat A group chat's address, null for a direct chat.
 * @param chatUuid A direct chat's id, null otherwise.
 * @param key A direct chat's key, null otherwise.
 * @param epoch The direct chat key's epoch.
 * @param nonce A private group's creation nonce.
 * @param secrets A private group's secrets, the newest last.
 * @param hostKeys The origin's host keys, so the invitee checks its first contact.
 * @param logHead A group's log head at invitation, to pin.
 * @param role The role offered.
 * @param ownerSecret A private group's owner secret, only when it is handed on.
 * @param inviter The account that invites.
 * @param alias For a direct chat, the identity of another network the inviter speaks for in it (a bridge), null if none.
 * @param permissions The administrator permissions offered with the administrator role. They are only shown, because
 *                    the signed {@code invite} entry in the chat's log is what applies them, and members check it.
 */
public record ChatInvite(ChatType type, ChatAddress chat, UUID chatUuid, byte[] key, long epoch, byte[] nonce, List<SpaceSecrets> secrets,
                         List<HostKey> hostKeys, AccountLogHead logHead, SpaceRole role, byte[] ownerSecret, PeerAddress inviter,
                         Alias alias, List<SpacePermission> permissions) implements SpaceInviteInterface
{
    /**
     * Normalizes the lists.
     */
    public ChatInvite
    {
        secrets = secrets == null ? List.of() : List.copyOf(secrets);
        hostKeys = hostKeys == null ? List.of() : List.copyOf(hostKeys);
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
    }

    @Override
    public SpaceAddressInterface space()
    {
        return this.chat;
    }
}
