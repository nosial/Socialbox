package net.nosial.socialbox.client.objects.chats;

import java.util.UUID;

/**
 * Unsent text of a chat, a record of the sealed {@code chats.drafts} collection, so every device of the account picks
 * it up.
 *
 * @param text The text.
 * @param replyToUuid The message it answers, may be null.
 * @param modified When it was saved (ms).
 */
public record ChatDraft(String text, UUID replyToUuid, long modified)
{
}
