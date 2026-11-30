package net.nosial.socialbox.objects.chats;

import java.util.UUID;

/**
 * One event of a direct chat as servers carry it: sealed under the chat's key, so its servers learn only the chat id,
 * the padded size and the time.
 * <pre>
 *     sealed = Sealed(chat_key[epoch], pad(DirectEvent), aad = str("SB chat-event") || lp(chat_uuid) || lp(event_uuid) || int(epoch))
 * </pre>
 *
 * @param chatUuid The direct chat (16 bytes).
 * @param eventUuid 16 random bytes; servers deduplicate by it.
 * @param epoch The epoch of the chat key it is sealed under.
 * @param sealed The sealed, padded event.
 * @param seq Its position in the receiving account's relay (0 when sending).
 */
public record ChatEnvelope(UUID chatUuid, UUID eventUuid, long epoch, byte[] sealed, long seq)
{
}
