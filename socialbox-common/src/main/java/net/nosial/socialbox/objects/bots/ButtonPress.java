package net.nosial.socialbox.objects.bots;

import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.SpaceAddressInterface;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.ChatAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * A tap on a button of a bot's content, the data of a {@code bots.press} event of the bot's account stream. The bot's
 * server names who pressed from the caller's session; the rest is what the presser's client says. A press on a chat
 * message or board item carries the hash its author signed over the content the presser sees, which only its readers
 * know, so the bot takes a press only when the hash is that of its own content now. A press on mail carries none, and
 * the bot takes it only from a recipient of that mail.
 * <ul>
 *     <li>Mail names only {@code messageUuid}.</li>
 *     <li>A direct chat's message names {@code chatUuid} and {@code messageUuid}.</li>
 *     <li>A public group chat's message or board item names {@code space} and {@code messageUuid}.</li>
 * </ul>
 *
 * @param presser Who pressed, set by the bot's server.
 * @param action The button's {@code action}.
 * @param messageUuid The mail, chat message or board item the button is on.
 * @param chatUuid The direct chat, null otherwise.
 * @param space The public group chat or board, {@code #name@domain} or {@code !name@domain}; null otherwise.
 * @param contentSha256 The signed {@code content_sha256} of the chat message or board item as the presser sees it (of
 *                      its newest edit), null for mail.
 */
public record ButtonPress(PeerAddress presser, String action, UUID messageUuid, UUID chatUuid, String space, byte[] contentSha256)
{
    /**
     * Returns whether the press has a sane shape, with an action a button may carry, a message, at most one of a direct
     * chat and a public space, and the content's hash exactly when it names one of them.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return Validate.text(this.action, Markup.MAX_ACTION) && Uuids.isValid(this.messageUuid) && (this.chatUuid == null || this.space == null) &&
                (this.chatUuid == null || Uuids.isValid(this.chatUuid)) && (this.space == null || publicSpace(this.space) != null) &&
                (this.chatUuid == null && this.space == null ? this.contentSha256 == null :
                        this.contentSha256 != null && this.contentSha256.length == Cryptography.HASH_LENGTH);
    }

    /**
     * Returns the bot feature the place of the button needs.
     *
     * @return {@code direct_chats}, {@code groups}, {@code boards} or {@code inbox}.
     */
    public BotFeature feature()
    {
        if(this.chatUuid != null)
        {
            return BotFeature.DIRECT_CHATS;
        }

        if(this.space == null)
        {
            return BotFeature.INBOX;
        }

        return this.space.startsWith("#") ? BotFeature.GROUPS : BotFeature.BOARDS;
    }

    /**
     * Parses the public space a press names.
     *
     * @param space The address.
     * @return The chat or board, or null if it is malformed or private (bots never join private spaces).
     */
    public static SpaceAddressInterface publicSpace(String space)
    {
        try
        {
            SpaceAddressInterface address = space.startsWith("#") ? ChatAddress.parse(space) : BoardAddress.parse(space);
            return address.isPrivate() ? null : address;
        }
        catch(SocialboxException | IllegalArgumentException e)
        {
            return null;
        }
    }
}
