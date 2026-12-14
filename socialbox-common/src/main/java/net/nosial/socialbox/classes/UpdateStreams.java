package net.nosial.socialbox.classes;

import java.util.List;

public final class UpdateStreams
{
    /**
     * The account's event journal: small notices (a new account log head, a delivery's outcome, changed settings).
     */
    public static final String ACCOUNT = "account";

    /**
     * The account's mailbox: inbox items as they arrive and are deleted.
     */
    public static final String INBOX = "inbox";

    /**
     * The account's sync store: records as they change.
     */
    public static final String SYNC = "sync";

    /**
     * The account's direct chat relay: sealed direct chat envelopes.
     */
    public static final String DIRECT = "direct";

    /**
     * The account's call signals: the envelopes of its direct chats' calls, kept in memory briefly
     */
    public static final String P2P = "p2p";

    /**
     * The prefix of a group call's stream at its scope's origin, {@code p2p:<scope>}.
     */
    public static final String P2P_CALL_PREFIX = "p2p:";

    /**
     * The account's own streams, in order.
     */
    public static final List<String> OWN = List.of(ACCOUNT, INBOX, SYNC, DIRECT, P2P);

    /**
     * Returns whether a stream is one of the account's own.
     *
     * @param stream The stream.
     * @return True for an own stream.
     */
    public static boolean isOwn(String stream)
    {
        return OWN.contains(stream);
    }
}
