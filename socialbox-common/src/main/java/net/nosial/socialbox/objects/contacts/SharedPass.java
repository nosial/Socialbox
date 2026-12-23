package net.nosial.socialbox.objects.contacts;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * A scoped pass of one account, which a message hands its other recipients so all of them can answer in the thread, hidden
 * accounts included.
 *
 * @param account The account.
 * @param pass The scoped pass.
 */
public record SharedPass(PeerAddress account, ReachPass pass)
{
    /**
     * Returns whether this is a pass for a thread, or one the members of a private space hold.
     *
     * @param threadUuid The thread, may be null.
     * @return True if well formed and of one of those scopes.
     */
    public boolean isFor(UUID threadUuid)
    {
        return this.account != null && !this.account.isHost() && this.pass != null && (this.pass.isFor(threadUuid) || this.pass.isForSpace());
    }
}
