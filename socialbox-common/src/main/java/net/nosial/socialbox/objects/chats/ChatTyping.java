package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.interfaces.SignedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.objects.cryptography.TypedKey;

/**
 * What a sealed typing signal of a private or direct chat holds (chat section 4.1): who types, and when the signal was
 * made, so a receiver drops one the server held back or replayed. It is signed by a session of who types, so no other
 * member (who holds the same chat key) can make someone else appear to type, and then sealed under the chat's key
 *
 * @param chat The chat's address, or {@code direct:<chat_uuid>}.
 * @param from Who types.
 * @param kind What it signals ({@code typing}).
 * @param time When it was made (ms).
 * @param signer The session key of who types.
 * @param signature The signature.
 */
public record ChatTyping(String chat, PeerAddress from, String kind, long time, TypedKey signer, byte[] signature) implements SignedInterface
{
    /**
     * Creates a signed signal, made now.
     *
     * @param chat The chat's address, or {@code direct:<chat_uuid>}.
     * @param from Who types.
     * @param kind What it signals.
     * @param session The session key pair of who types.
     * @return The signal.
     */
    public static ChatTyping create(String chat, PeerAddress from, String kind, SigningKeyPair session)
    {
        long time = System.currentTimeMillis();
        return new ChatTyping(chat, from, kind, time, session.publicKey(), session.sign(
                new ChatTyping(chat, from, kind, time, session.publicKey(), new byte[0]).tbs())
        );
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] tbs()
    {
        return LpWriter.label(DomainLabel.CHAT_TYPING)
                .str(this.chat)
                .str(this.from == null ? null : this.from.toString())
                .str(this.kind)
                .integer(this.time)
                .key(this.signer)
                .toByteArray();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isWellFormed()
    {
        return this.chat != null && this.from != null && !this.from.isHost() && this.kind != null && this.kind.length() <= 32;
    }
}
