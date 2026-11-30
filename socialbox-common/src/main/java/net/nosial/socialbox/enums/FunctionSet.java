package net.nosial.socialbox.enums;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

/**
 * The function sets built into the protocol (section 17). Every method, event type, error code, sync collection and
 * inbox message type belongs to one. A server lists the function sets it runs as its {@code capabilities} in its
 * signed server information (a server may run only boards, or only files and the inbox), and clients only call
 * methods of function sets a server lists.
 * <p>
 * Function sets have no versions of their own: each is part of the protocol and follows its version (section 1).
 */
public enum FunctionSet implements NamedEnumInterface
{
    /**
     * A function set this implementation does not know.
     */
    @JsonEnumDefaultValue
    UNKNOWN("unknown", "UNKNOWN", -1),

    /**
     * The core: discovery, identity, sessions, RPC, federation, the sync store, contacts, events and the data plane.
     */
    CORE("core", "CORE", 0),

    /**
     * Files: end-to-end encrypted uploads hosted on a server, shared per peer, and referenced by the other
     * function sets.
     */
    FILES("files", "FILES", 1),

    /**
     * The inbox: end-to-end encrypted mail between accounts and the typed messages (notifications,
     * invitations, shared files) every function set sends.
     */
    INBOX("inbox", "INBOX", 2),

    /**
     * Boards: community, personal and private (end-to-end encrypted) boards of signed posts, comments and votes.
     */
    BOARD("board", "BOARDS", 3),

    /**
     * Chats: end-to-end encrypted direct chats between two accounts, public group chats and private (end-to-end
     * encrypted) group chats of signed messages.
     */
    CHAT("chat", "CHATS", 4),

    /**
     * The proxy: the home server tunnels its accounts' own end-to-end sessions to other Socialbox servers, so those
     * servers see the home server's network address instead of the client's. It forwards opaque sealed traffic and
     * nothing else.
     */
    PROXY("proxy", "PROXY", 5),

    /**
     * Bots: accounts whose username ends in {@code bot}, made and configured by their owners, whose keys their server
     * holds; they bridge other networks and take part in public spaces.
     */
    BOTS("bots", "BOTS", 6);

    /**
     * The size of every function set's error range.
     */
    public static final int ERROR_RANGE_SIZE = 10_000;

    private final String name;
    private final String flag;
    private final int index;

    FunctionSet(String name, String flag, int index)
    {
        this.name = name;
        this.flag = flag;
        this.index = index;
    }

    /**
     * Returns the function set's name, e.g. {@code inbox}.
     *
     * @return The name.
     */
    @Override
    public String getName()
    {
        return this.name;
    }

    /**
     * Returns the capability flag servers advertise for the function set (section 4.2), such as {@code BOARDS}.
     *
     * @return The flag.
     */
    public String getFlag()
    {
        return this.flag;
    }

    /**
     * Returns the function set of a capability flag.
     *
     * @param flag The flag, such as {@code BOARDS}.
     * @return The function set, or UNKNOWN.
     */
    public static FunctionSet ofFlag(String flag)
    {
        for(FunctionSet set : values())
        {
            if(set.flag.equals(flag))
            {
                return set;
            }
        }

        return UNKNOWN;
    }

    /**
     * Returns the function set's index, which places its error range: {@code -10000·n} to {@code -10000·n − 9999}. The
     * core (index 0) owns -1 to -9999.
     *
     * @return The index.
     */
    public int getIndex()
    {
        return this.index;
    }

    /**
     * Returns the name of a sync collection of this function set, e.g. {@code inbox.state}.
     *
     * @param collection The collection's short name.
     * @return The full collection name.
     */
    public String collection(String collection)
    {
        return this.name + "." + collection;
    }

    /**
     * Returns the function set an error code belongs to, by its range.
     *
     * @param code The error code.
     * @return The function set, or {@link #UNKNOWN} if no known function set owns the range.
     */
    public static FunctionSet ofErrorCode(int code)
    {
        int index = code > -ERROR_RANGE_SIZE ? 0 : (-code) / ERROR_RANGE_SIZE;
        for(FunctionSet set : values())
        {
            if(set.index == index)
            {
                return set;
            }
        }

        return UNKNOWN;
    }
}
