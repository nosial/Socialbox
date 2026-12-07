package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.enums.chats.ChatRosterEventType;
import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * One change of a public group chat's roster (chats section 4.2), made when an account joined or left by itself.
 * Changes travel in a {@link ChatRosterBatch}, signed together by the chat's origin.
 *
 * @param type What happened.
 * @param account The account that joined or left.
 * @param time When it happened (ms), by the origin's clock.
 */
public record ChatRosterChange(ChatRosterEventType type, PeerAddress account, long time)
{
    /**
     * Returns whether the change is well formed.
     *
     * @return True if it names a known type, an account that is not a host, and a time.
     */
    public boolean isWellFormed()
    {
        return this.type != null && this.type != ChatRosterEventType.UNKNOWN && this.account != null && !this.account.isHost() && this.time > 0;
    }
}
