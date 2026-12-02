package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.enums.chats.ChatContentType;
import net.nosial.socialbox.enums.chats.ChatEntityType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.Shareable;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The content of a chat message, MessagePack-encoded; the signed message covers the hash of its exact bytes.
 * <ul>
 *     <li>{@code text} with formatting {@code entities} (bold, italic, code, links, mentions);</li>
 *     <li>{@code mentions}: the accounts the message mentions, so a public group's server notifies them;</li>
 *     <li>{@code files}: files of the chat's container (a direct chat's: of the sender's server);</li>
 *     <li>{@code forward}: a forwarded message, signed by its author;</li>
 *     <li>{@code reaction}: for reactions, one emoji of at most 64 bytes (empty to withdraw);</li>
 *     <li>{@code key} and {@code epoch}: for a direct chat's rekey, the next key.</li>
 * </ul>
 *
 * @param type The type.
 * @param text The text, may be null.
 * @param entities The formatting of the text.
 * @param mentions The accounts mentioned.
 * @param items What the message shares (files, media, contacts, spaces), hosted where the chat keeps its files.
 * @param forward A forwarded message, may be null.
 * @param reaction A reaction, may be null.
 * @param key A direct chat's next key, may be null.
 * @param epoch The next key's epoch, 0 if none.
 * @param alias The identity of another network the message speaks for (a bridged sender), shown with the author;
 *              null if none.
 */
public record ChatContent(ChatContentType type, String text, List<ChatEntity> entities, List<PeerAddress> mentions, List<Shareable> items,
                          ChatForward forward, String reaction, byte[] key, long epoch, Alias alias)
{
    public static final int MAX_REACTION_BYTES = 64;

    /**
     * Normalizes the lists.
     */
    public ChatContent
    {
        type = type == null ? ChatContentType.TEXT : type;
        entities = entities == null ? List.of() : List.copyOf(entities);
        mentions = mentions == null ? List.of() : List.copyOf(mentions);
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * Creates plain text content.
     *
     * @param text The text.
     * @return The content.
     */
    public static ChatContent text(String text)
    {
        return new ChatContent(ChatContentType.TEXT, text, null, null, null, null, null, null, 0, null);
    }

    /**
     * Creates the content of a reaction.
     *
     * @param reaction The emoji, empty to withdraw.
     * @return The content.
     */
    public static ChatContent reaction(String reaction)
    {
        return new ChatContent(ChatContentType.TEXT, null, null, null, null, null, reaction, null, 0, null);
    }

    /**
     * Returns the same content speaking for an alias (only bots and hosts may, core section 2.7).
     *
     * @param alias The alias, null for none.
     * @return The content.
     */
    public ChatContent withAlias(Alias alias)
    {
        return new ChatContent(this.type, this.text, this.entities, this.mentions, this.items, this.forward, this.reaction, this.key, this.epoch, alias);
    }

    /**
     * Returns whether the content is well formed within limits, for a message of a kind.
     *
     * @param maxText The longest text.
     * @param maxFiles The most files.
     * @param maxMentions The most mentions.
     * @param maxEntities The most entities.
     * @return True if well formed.
     */
    public boolean isWellFormed(long maxText, long maxFiles, long maxMentions, long maxEntities)
    {
        int length = this.text == null ? 0 : this.text.length();
        if(length > maxText || this.items.size() > maxFiles || this.mentions.size() > maxMentions || this.entities.size() > maxEntities)
        {
            return false;
        }

        if(this.mentions.stream().anyMatch(mention -> mention == null || mention.isHost()) || this.entities.stream().anyMatch(entity ->
                entity == null || !entity.isWellFormed(length)) || this.items.stream().anyMatch(item -> item == null || !item.isWellFormed()) ||
                (this.alias != null && !this.alias.isWellFormed()))
        {
            return false;
        }

        // A command entity covers exactly a command: /name or /name:bot@domain
        if(this.entities.stream().anyMatch(entity -> entity.type() == ChatEntityType.COMMAND &&
                ChatEntity.commandOf(this.text.substring(entity.offset(), entity.offset() + entity.length())) == null))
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
}
