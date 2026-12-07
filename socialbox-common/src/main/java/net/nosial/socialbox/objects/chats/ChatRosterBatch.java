package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

import java.util.List;

/**
 * The roster changes of a public group chat (chats section 4.2) gathered over a short window, telling who joined or
 * left the roster by themselves, which is not part of the signed log. The origin signs each batch once with its host
 * key, at the one change position it takes in the chat's change stream, so a busy chat costs one signature and one
 * position per window however many join or leave. The signed form is shown below.
 * <pre>
 *     chat-roster(a host key of the chat's domain) = {chat: str, modseq: int, time: int,
 *                                                     changes: int(count) || [{type: str, account: str, time: int}]}
 * </pre>
 * Readers check the signer against the chat domain's trusted host keys, so only the origin speaks for its roster and
 * nobody else (another server, a member) can make one up; the origin can still leave changes out, as it can refuse
 * anyone its roster.
 *
 * @param chat The chat.
 * @param modseq The batch's change position.
 * @param time When the origin signed it (ms).
 * @param changes The changes, oldest first; at most {@link #MAX_CHANGES}.
 * @param signer The origin's host key.
 * @param signature The signature.
 */
public record ChatRosterBatch(ChatAddress chat, long modseq, long time, List<ChatRosterChange> changes, TypedKey signer, byte[] signature) implements SignedInterface
{
    public static final int MAX_CHANGES = 1000;

    /**
     * Normalizes the list.
     */
    public ChatRosterBatch
    {
        changes = changes == null ? List.of() : List.copyOf(changes);
    }

    /**
     * Creates a signed batch.
     *
     * @param chat The chat.
     * @param modseq The change position.
     * @param changes The changes, oldest first.
     * @param host The origin's host key pair.
     * @return The batch.
     */
    public static ChatRosterBatch create(ChatAddress chat, long modseq, List<ChatRosterChange> changes, SigningKeyPair host)
    {
        long time = System.currentTimeMillis();
        ChatRosterBatch unsigned = new ChatRosterBatch(chat, modseq, time, changes, host.publicKey(), new byte[0]);
        return new ChatRosterBatch(chat, modseq, time, changes, host.publicKey(), host.sign(unsigned.tbs()));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] tbs()
    {
        LpWriter writer = LpWriter.label(DomainLabel.CHAT_ROSTER)
                .str(this.chat == null ? null : this.chat.toString())
                .integer(this.modseq)
                .integer(this.time)
                .integer(this.changes.size());
        for(ChatRosterChange change : this.changes)
        {
            writer.str(change == null || change.type() == null ? null : change.type().getName())
                    .str(change == null || change.account() == null ? null : change.account().toString())
                    .integer(change == null ? 0 : change.time());
        }

        return writer.key(this.signer).toByteArray();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isWellFormed()
    {
        return this.chat != null && !this.chat.isPrivate() && this.modseq > 0 && this.time > 0 && !this.changes.isEmpty() &&
                this.changes.size() <= MAX_CHANGES && this.changes.stream().allMatch(change -> change != null && change.isWellFormed());
    }
}
