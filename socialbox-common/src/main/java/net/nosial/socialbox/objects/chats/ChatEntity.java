package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.enums.chats.ChatEntityType;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.bots.BotCommand;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A formatted span of a chat message's text, in UTF-16 code units like Java strings.
 *
 * @param type The formatting.
 * @param offset Where the span starts.
 * @param length How long it is.
 * @param url The URL of a link, null otherwise.
 * @param mention The account a mention names, null otherwise.
 */
public record ChatEntity(ChatEntityType type, int offset, int length, String url, PeerAddress mention)
{
    public static final int MAX_URL = 8_192;
    private static final Pattern COMMAND = Pattern.compile("^/(" + BotCommand.NAME_REGEX +
            ")(?::([a-z0-9._-]+@[a-z0-9.-]+))?$");

    /**
     * Returns whether the entity is well formed within a text of a length.
     *
     * @param textLength The text's length.
     * @return True if well formed.
     */
    public boolean isWellFormed(int textLength)
    {
        return this.type != null && this.offset >= 0 && this.length > 0 && (long) this.offset + this.length <= textLength &&
                (this.type == ChatEntityType.LINK) == (this.url != null) && (this.url == null || this.url.length() <= MAX_URL) &&
                (this.type != ChatEntityType.MENTION || this.mention != null) && (this.mention == null || this.type == ChatEntityType.MENTION ||
                (this.type == ChatEntityType.COMMAND && this.mention.isBot()));
    }

    /**
     * Returns the command a span of text names, {@code /name} or {@code /name:bot@domain}.
     *
     * @param span The span's text.
     * @return The command's name, null if the span is no command.
     */
    public static String commandOf(String span)
    {
        Matcher matcher = COMMAND.matcher(span == null ? "" : span);
        return matcher.matches() ? matcher.group(1) : null;
    }
}
