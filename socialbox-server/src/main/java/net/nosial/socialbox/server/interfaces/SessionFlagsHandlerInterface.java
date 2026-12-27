package net.nosial.socialbox.server.interfaces;

import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.objects.protocol.ClientFinish;
import net.nosial.socialbox.server.objects.AccountRow;

import java.util.Set;

public interface SessionFlagsHandlerInterface
{
    /**
     * Adds or removes the flags of a local account's session as it is established, which is how plugins add
     * registration and sign-in steps. A session that ends up with no pending challenge is authenticated.
     *
     * @param finish The client's finish.
     * @param account The account.
     * @param registering True if the session registers the account, false if it signs in to it.
     * @param flags The session's flags so far, changed in place.
     */
    void apply(ClientFinish finish, AccountRow account, boolean registering, Set<SessionFlag> flags);
}
