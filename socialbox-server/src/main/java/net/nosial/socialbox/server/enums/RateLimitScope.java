package net.nosial.socialbox.server.enums;

public enum RateLimitScope
{
    /**
     * Each session has its own budget.
     */
    SESSION,

    /**
     * Each address, whether a local account or a remote user, shares one budget across all its sessions.
     * Anonymous sessions fall back to their network address. Servers (host sessions) relay for all of their users and
     * are only held to {@link #DOMAIN} limits.
     */
    ACCOUNT,

    /**
     * Each domain shares one budget across all its users and its host, so one domain cannot exhaust a resource for
     * everyone else. Local and anonymous sessions fall back to their account and network address.
     */
    DOMAIN,

    /**
     * Each network (IP) address has its own budget.
     */
    NETWORK
}
