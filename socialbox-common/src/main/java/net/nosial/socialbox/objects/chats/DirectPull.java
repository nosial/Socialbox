package net.nosial.socialbox.objects.chats;

import java.util.List;

/**
 * A page of an account's direct chat relay.
 *
 * @param envelopes The envelopes, oldest first.
 * @param cursor Where to continue.
 * @param more Whether more is waiting.
 * @param floor The oldest position the relay still holds; a device behind it catches up from another device.
 */
public record DirectPull(List<ChatEnvelope> envelopes, long cursor, boolean more, long floor)
{
}
