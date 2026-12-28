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

package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.annotations.ClientSide;
import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.classes.encoding.Capnp;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.interfaces.EncodedInterface;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.Alias;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.shareables.Shareable;
import net.nosial.socialbox.objects.spaces.SpaceLogHead;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * The content of a chat message. The signed message covers the hash of its encoded bytes.
 *
 * @param text The text, Rich markup, may be null.
 * @param mentions The accounts mentioned.
 * @param items What the message shares (files, media, contacts, spaces), hosted where the chat keeps its files.
 * @param forward A forwarded message, may be null.
 * @param reaction A reaction, may be null.
 * @param seals A direct chat's rekey secret, sealed to each of its two accounts, empty if none.
 * @param epoch The next key's epoch, 0 if none.
 * @param alias The identity of another network the message speaks for (a bridged sender), shown with the author;
 *              null if none.
 * @param call A direct call this {@code call} message records, null otherwise.
 * @param logHead How far the author had read the group's log, set when it is sent, null in a direct chat.
 * @param encoded The bytes it was read from, null for content made here.
 */
public record ChatContent(String text, List<PeerAddress> mentions, List<Shareable> items, ChatForward forward, String reaction, List<ChatRekeySeal> seals, long epoch, Alias alias, ChatCall call,
                          SpaceLogHead logHead, @ClientSide byte[] encoded) implements EncodedInterface
{
    public static final int MAX_REACTION_BYTES = 64;
    public static final int MAX_SEALS = 2;

    /**
     * Normalizes the lists.
     */
    public ChatContent
    {
        mentions = mentions == null ? List.of() : List.copyOf(mentions);
        items = items == null ? List.of() : List.copyOf(items);
        seals = seals == null ? List.of() : List.copyOf(seals);
    }

    /**
     * Creates content made here.
     *
     * @param text The text, Rich markup, may be null.
     * @param mentions The accounts mentioned.
     * @param items What the message shares.
     * @param forward A forwarded message, may be null.
     * @param reaction A reaction, may be null.
     * @param seals A direct chat's rekey secret, empty if none.
     * @param epoch The next key's epoch, 0 if none.
     * @param alias The identity of another network the message speaks for, null if none.
     * @param call A direct call the message records, null if none.
     */
    public ChatContent(String text, List<PeerAddress> mentions, List<Shareable> items, ChatForward forward, String reaction, List<ChatRekeySeal> seals,
                       long epoch, Alias alias, ChatCall call)
    {
        this(text, mentions, items, forward, reaction, seals, epoch, alias, call, null, null);
    }

    /**
     * Creates content that records no call.
     *
     * @param text The text, Rich markup, may be null.
     * @param mentions The accounts mentioned.
     * @param items What the message shares.
     * @param forward A forwarded message, may be null.
     * @param reaction A reaction, may be null.
     * @param seals A direct chat's rekey secret, sealed to each of its two accounts, empty if none.
     * @param epoch The next key's epoch, 0 if none.
     * @param alias The identity of another network the message speaks for, null if none.
     */
    public ChatContent(String text, List<PeerAddress> mentions, List<Shareable> items, ChatForward forward, String reaction,
                       List<ChatRekeySeal> seals, long epoch, Alias alias)
    {
        this(text, mentions, items, forward, reaction, seals, epoch, alias, null);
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
     * Returns the same content speaking for an alias.
     *
     * @param alias The alias, null for none.
     * @return The content.
     */
    public ChatContent withAlias(Alias alias)
    {
        return new ChatContent(this.text, this.mentions, this.items, this.forward, this.reaction, this.seals, this.epoch, alias, this.call,
                this.logHead, null);
    }

    /**
     * Returns the same content naming how far its author had read the group's log.
     *
     * @param head The head.
     * @return The content.
     */
    public ChatContent withLogHead(SpaceLogHead head)
    {
        return new ChatContent(this.text, this.mentions, this.items, this.forward, this.reaction, this.seals, this.epoch, this.alias, this.call, head, null);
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

        if(this.reaction != null && this.reaction.getBytes(StandardCharsets.UTF_8).length > MAX_REACTION_BYTES)
        {
            return false;
        }

        return this.seals.size() <= MAX_SEALS && this.seals.stream().allMatch(seal -> seal != null && seal.isWellFormed()) && (this.seals.isEmpty() || this.epoch > 0);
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
     * Returns the text as a reader shows it, parsed as Rich markup. Its buttons are live only when a bot wrote it.
     *
     * @param author The verified author, its signer and never an alias.
     * @return The nodes.
     */
    public List<Markup.Node> body(PeerAddress author)
    {
        return Markup.render(this.text, TextFormat.RICH, this.items, author);
    }

    /**
     * Returns the content as shown when nothing proves its author, which is its words alone. Nothing in it can be pressed,
     * opened or fetched, and it names nobody.
     *
     * @return The content.
     */
    public ChatContent inert()
    {
        return ChatContent.text(this.plainText());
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

    @Override
    public ChatContent withEncoded(byte[] bytes)
    {
        return new ChatContent(this.text, this.mentions, this.items, this.forward, this.reaction, this.seals, this.epoch, this.alias, this.call,
                this.logHead, bytes);
    }

    @Override
    public boolean equals(Object other)
    {
        return other instanceof ChatContent content && Arrays.equals(Capnp.encode(this), Capnp.encode(content));
    }

    @Override
    public int hashCode()
    {
        return Arrays.hashCode(Capnp.encode(this));
    }
}
