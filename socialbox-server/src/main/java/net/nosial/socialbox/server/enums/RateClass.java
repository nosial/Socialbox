package net.nosial.socialbox.server.enums;

import java.util.Locale;
import java.util.Set;

public enum RateClass
{
    /**
     * Reads, lists, resolutions, polls and acknowledgements.
     */
    READ,

    /**
     * Everything that stores or changes something.
     */
    WRITE;

    private static final Set<String> READ_VERBS = Set.of("ping", "get", "list", "resolve", "poll",
            "exists", "verify", "ack", "set", "subscribe", "unsubscribe", "open", "close", "check");

    /**
     * Returns the class of an RPC method from its name. The verb that follows its function set's prefix (or the whole
     * name for core methods) names what it does.
     *
     * @param methodName The method name, for example {@code inboxList} or {@code accountsGetSelf}.
     * @param readOnly Whether the method is declared read-only regardless of its name.
     * @return The class.
     */
    public static RateClass of(String methodName, boolean readOnly)
    {
        if(readOnly)
        {
            return READ;
        }

        String verb = verb(methodName);
        if(verb.equals("set"))
        {
            return methodName.equals("updatesSet") ? READ : WRITE;
        }

        if(verb.equals("open"))
        {
            return methodName.equals("filesOpen") ? READ : WRITE;
        }

        if(verb.equals("close"))
        {
            return methodName.equals("sessionsClose") ? READ : WRITE;
        }

        return READ_VERBS.contains(verb) ? READ : WRITE;
    }

    /**
     * Extracts the action verb from an RPC method name.
     *
     * @param methodName The method name to inspect.
     * @return The lowercase verb portion of the method name.
     */
    private static String verb(String methodName)
    {
        String[] prefixes = {
                "accounts",
                "peers",
                "sessions",
                "documents",
                "reports",
                "server",
                "signatures",
                "transparency",
                "settings",
                "pictures",
                "verification",
                "sync",
                "updates",
                "notifications",
                "spaces",
                "files",
                "inbox",
                "boards",
                "chats",
                "proxy",
                "bots",
                "blocks",
                "grants",
                "relationships",
                "management",
                "p2p"
        };
        String rest = methodName;
        for(String prefix : prefixes)
        {
            if(methodName.startsWith(prefix) && methodName.length() > prefix.length() && Character.isUpperCase(methodName.charAt(prefix.length())))
            {
                rest = methodName.substring(prefix.length());
                break;
            }
        }

        int end = 1;
        while(end < rest.length() && !Character.isUpperCase(rest.charAt(end)))
        {
            end++;
        }

        return rest.substring(0, end).toLowerCase(Locale.ROOT);
    }
}
