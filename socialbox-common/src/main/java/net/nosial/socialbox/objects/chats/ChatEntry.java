package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.interfaces.SpaceEntryInterface;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.chats.ChatEntryType;
import net.nosial.socialbox.enums.spaces.SpacePermission;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;
import java.util.UUID;

/**
 * One entry of a group chat's log, how the chat is governed (its creation, settings, roles, bans, pins and
 * moderation; for private chats membership too), signed by a session of the account that acted and chained to the
 * previous entry like the account log.
 * </pre>
 * {@code until} is 0 for a ban or mute that never ends and for every other type.
 * A public chat's members are a roster on its origin, not entries, so its log stays small however many join.
 * Nobody but the actor can produce an entry, so neither the origin server nor anyone else can change roles or
 * settings in an owner's name; readers pin the log's head, so its history cannot be rewritten for them.
 *
 * @param chat The chat.
 * @param seq The position, from 0.
 * @param prev The hash of the previous entry, empty at 0.
 * @param type The type.
 * @param actor The account that acted.
 * @param target The account acted on (roles, invites, bans), may be null.
 * @param role The role given (ROLE), or offered (INVITE), may be null.
 * @param permissions The permissions given (ROLE) or offered (INVITE) to an administrator, empty otherwise.
 * @param settings The settings (CREATE, SETTINGS), may be null.
 * @param messageUuid The message acted on (PIN, REMOVE_MESSAGE, ...), may be null.
 * @param until When a BAN or MUTE ends (ms), 0 for never and for every other type.
 * @param time When it was signed (ms).
 * @param signer The actor's session key.
 * @param signature The signature.
 */
public record ChatEntry(ChatAddress chat, long seq, byte[] prev, ChatEntryType type, PeerAddress actor, PeerAddress target, SpaceRole role,
                         List<SpacePermission> permissions, ChatSettings settings, UUID messageUuid, long until, long time, TypedKey signer, byte[] signature) implements SpaceEntryInterface
{
    public ChatEntry
    {
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
        prev = prev == null ? new byte[0] : prev;
    }

    /**
     * Creates a signed entry.
     *
     * @param chat The chat.
     * @param head The log so far.
     * @param type The type.
     * @param actor The acting account.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param messageUuid The message acted on, may be null.
     * @param session The actor's session key pair.
     * @return The entry.
     */
    public static ChatEntry create(ChatAddress chat, ChatState head, ChatEntryType type, PeerAddress actor, PeerAddress target, SpaceRole role,
                                    List<SpacePermission> permissions, ChatSettings settings, UUID messageUuid, SigningKeyPair session)
    {
        return create(chat, head, type, actor, target, role, permissions, settings, messageUuid, 0, session);
    }

    /**
     * Creates a signed entry that may end (a BAN or MUTE with an end).
     *
     * @param chat The chat.
     * @param head The log so far.
     * @param type The type.
     * @param actor The acting account.
     * @param target The account acted on, may be null.
     * @param role The role given, may be null.
     * @param permissions The administrator permissions, may be null.
     * @param settings The settings, may be null.
     * @param messageUuid The message acted on, may be null.
     * @param until When a ban or mute ends (ms), 0 for never.
     * @param session The actor's session key pair.
     * @return The entry.
     */
    public static ChatEntry create(ChatAddress chat, ChatState head, ChatEntryType type, PeerAddress actor, PeerAddress target, SpaceRole role,
                                    List<SpacePermission> permissions, ChatSettings settings, UUID messageUuid, long until, SigningKeyPair session)
    {
        long seq = head == null ? 0 : head.getSeq() + 1;
        byte[] prev = head == null || head.getHash() == null ? new byte[0] : head.getHash();
        long time = System.currentTimeMillis();
        ChatEntry unsigned = new ChatEntry(chat, seq, prev, type, actor, target, role, permissions, settings, messageUuid, until, time, session.publicKey(),
                new byte[0]);
        return new ChatEntry(chat, seq, prev, type, actor, target, role, permissions, settings, messageUuid, until, time, session.publicKey(),
                session.sign(unsigned.tbs()));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] tbs()
    {
        LpWriter writer = LpWriter.label(DomainLabel.CHAT_ENTRY)
                .str(this.chat == null ? null : this.chat.toString())
                .integer(this.seq)
                .lp(this.prev)
                .str(this.type == null ? null : this.type.getName())
                .str(this.actor == null ? null : this.actor.toString())
                .str(this.target == null ? null : this.target.toString())
                .str(this.role == null ? null : this.role.getName())
                .integer(this.permissions.size());
        this.permissions.forEach(permission -> writer.str(permission.getName()));
        writer.bool(this.settings != null);
        if(this.settings != null)
        {
            this.settings.writeTo(writer);
        }

        writer.uuid(this.messageUuid).integer(this.time).integer(this.until).key(this.signer);

        return writer.toByteArray();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isWellFormed()
    {
        return this.chat != null && this.seq >= 0 && this.type != null && this.type != ChatEntryType.UNKNOWN && this.actor != null &&
                !this.actor.isHost() && (this.seq == 0) == (this.prev.length == 0) && (this.settings == null || this.settings.isValid()) &&
                (this.messageUuid == null || Uuids.isValid(this.messageUuid)) && this.until >= 0 &&
                (this.until == 0 || this.type == ChatEntryType.BAN || this.type == ChatEntryType.MUTE);
    }
}
