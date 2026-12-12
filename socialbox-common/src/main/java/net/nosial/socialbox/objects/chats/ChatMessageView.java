package net.nosial.socialbox.objects.chats;

import java.util.Map;

/**
 * A public group chat's message as its origin serves it: the signed message and its content, the newest edit, and
 * what the origin folds in (deletion, moderation, pins and reaction counts), so clients read history without
 * replaying every edit and reaction themselves. Everything signed can be checked; the counts are the origin's word.
 *
 * @param message The signed message.
 * @param content Its content (the newest edit's), null once deleted or removed (moderators still see removed content).
 * @param edit The newest signed edit, null if never edited.
 * @param seq Its position in the chat.
 * @param deleted Whether its author deleted it.
 * @param removed Whether a moderator removed it.
 * @param pinned Whether it is pinned.
 * @param reactions The reaction counts by emoji.
 * @param modseq The chat position of its last change (edit, deletion, reaction).
 * @param withheld Whether the server withheld it (management function set), which removed its content.
 */
public record ChatMessageView(ChatMessage message, ChatContent content, ChatMessage edit, long seq, boolean deleted, boolean removed, boolean pinned, Map<String, Long> reactions, long modseq, boolean withheld)
{
    /**
     * Normalizes the reactions.
     */
    public ChatMessageView
    {
        reactions = reactions == null ? Map.of() : Map.copyOf(reactions);
    }
}
