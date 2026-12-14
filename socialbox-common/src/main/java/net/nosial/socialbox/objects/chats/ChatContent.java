package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The content of a chat message, MessagePack-encoded; the signed message covers the hash of its exact bytes.
 * <ul>
 *     <li>{@code text}: {@link TextFormat#RICH} markup (section 2.9), whose images are files of {@code items};</li>
 *     <li>{@code mentions}: the accounts the message mentions, so a public group's server notifies them;</li>
 *     <li>{@code files}: files of the chat's container (a direct chat's: of the sender's server);</li>
 *     <li>{@code forward}: a forwarded message, signed by its author;</li>
 *     <li>{@code reaction}: for reactions, one emoji of at most 64 bytes (empty to withdraw);</li>
 *     <li>{@code key} and {@code epoch}: for a direct chat's rekey, the next key.</li>
 * </ul>
 *
 * @param text The text, Rich markup, may be null.
 * @param mentions The accounts mentioned.
 * @param items What the message shares (files, media, contacts, spaces), hosted where the chat keeps its files.
 * @param forward A forwarded message, may be null.
 * @param reaction A reaction, may be null.
 * @param key A direct chat's next key, may be null.
 * @param epoch The next key's epoch, 0 if none.
 * @param alias The identity of another network the message speaks for (a bridged sender), shown with the author;
 *              null if none.
 * @param call A direct call this {@code call} message records, null otherwise.
 */
public record ChatContent(String text, List<PeerAddress> mentions, List<Shareable> items, ChatForward forward, String reaction, byte[] key, long epoch, Alias alias, ChatCall call)
{
    public static final int MAX_REACTION_BYTES = 64;

    /**
     * Normalizes the lists.
     */
    public ChatContent
    {
        mentions = mentions == null ? List.of() : List.copyOf(mentions);
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * Creates content that records no call.
     *
     * @param text The text, Rich markup, may be null.
     * @param mentions The accounts mentioned.
     * @param items What the message shares.
     * @param forward A forwarded message, may be null.
     * @param reaction A reaction, may be null.
     * @param key A direct chat's next key, may be null.
     * @param epoch The next key's epoch, 0 if none.
     * @param alias The identity of another network the message speaks for, null if none.
     */
    public ChatContent(String text, List<PeerAddress> mentions, List<Shareable> items, ChatForward forward, String reaction,
                       byte[] key, long epoch, Alias alias)
    {
        this(text, mentions, items, forward, reaction, key, epoch, alias, null);
    }

    /**
     * Creates the content of a {@code call} message.
     *
     * @param call The call.
     * @return The content.
     */
    public static ChatContent forCall(ChatCall call)
    {
        return new ChatContent(null, null, null, null, null, null, 0, null, call);
    }

    /**
     * Creates the content of a plain text, escaped into markup.
     *
     * @param text The plain text.
     * @return The content.
     */
    public static ChatContent text(String text)
    {
        return new ChatContent(Markup.escape(text), null, null, null, null, null, 0, null);
    }

    /**
     * Creates the content of a reaction.
     *
     * @param reaction The emoji, empty to withdraw.
     * @return The content.
     */
    public static ChatContent reaction(String reaction)
    {
        return new ChatContent(null, null, null, null, reaction, null, 0, null);
    }

    /**
     * Returns the same content speaking for an alias (only bots and hosts may, core section 2.7).
     *
     * @param alias The alias, null for none.
     * @return The content.
     */
    public ChatContent withAlias(Alias alias)
    {
        return new ChatContent(this.text, this.mentions, this.items, this.forward, this.reaction, this.key, this.epoch, alias, this.call);
    }

    /**
     * Returns whether the content is well formed within limits, for a message of a type.
     *
     * @param maxText The longest text.
     * @param maxFiles The most files.
     * @param maxMentions The most mentions.
     * @return True if well formed.
     */
    public boolean isWellFormed(long maxText, long maxFiles, long maxMentions)
    {
        int length = this.text == null ? 0 : this.text.length();
        if(length > maxText || this.items.size() > maxFiles || this.mentions.size() > maxMentions)
        {
            return false;
        }

        if(this.mentions.stream().anyMatch(mention -> mention == null || mention.isHost()) || this.items.stream().anyMatch(item -> item == null || !item.isWellFormed()) ||
                (this.alias != null && !this.alias.isWellFormed()) || (this.call != null && !this.call.isWellFormed()))
        {
            return false;
        }

        if(!Markup.isValid(this.text, TextFormat.RICH, this.items))
        {
            return false;
        }

        if(this.reaction != null && this.reaction.getBytes(StandardCharsets.UTF_8).length > MAX_REACTION_BYTES)
        {
            return false;
        }

        return this.key == null || (this.key.length == Cryptography.KEY_LENGTH && this.epoch > 0);
    }

    /**
     * Returns whether the content says anything: text, files or a forward.
     *
     * @return True if not empty.
     */
    public boolean hasBody()
    {
        return (this.text != null && !this.text.isBlank()) || !this.items.isEmpty() || this.forward != null;
    }

    /**
     * Returns every file the content references (shared files and their previews), which must all be hosted where
     * the chat keeps its files.
     *
     * @return The references.
     */
    public List<FileReference> files()
    {
        return Shareable.references(this.items);
    }

    /**
     * Returns the text as a reader shows it, parsed as Rich markup (literal text if it is invalid).
     *
     * @return The nodes.
     */
    public List<Markup.Node> body()
    {
        return Markup.render(this.text, TextFormat.RICH, this.items);
    }

    /**
     * Returns the text without its markup.
     *
     * @return The plain text, or null.
     */
    public String plainText()
    {
        return Markup.plainText(this.text, TextFormat.RICH);
    }
}
