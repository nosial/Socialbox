package net.nosial.socialbox.classes;

import java.util.List;

public final class UpdateStreams
{
    public static final String ACCOUNT = "account";
    public static final String INBOX = "inbox";
    public static final String ALERTS = "alerts";
    public static final String SYNC = "sync";
    public static final String DIRECT = "direct";
    public static final String P2P = "p2p";
    public static final String P2P_CALL_PREFIX = "p2p:";
    public static final List<String> OWN = List.of(ACCOUNT, INBOX, ALERTS, SYNC, DIRECT, P2P);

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
