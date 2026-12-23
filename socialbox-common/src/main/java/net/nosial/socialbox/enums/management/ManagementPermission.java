package net.nosial.socialbox.enums.management;

import com.fasterxml.jackson.annotation.JsonEnumDefaultValue;
import net.nosial.socialbox.interfaces.NamedEnumInterface;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

public enum ManagementPermission implements NamedEnumInterface
{
    /**
     * A permission of a newer protocol minor.
     */
    @JsonEnumDefaultValue
    UNKNOWN,

    /**
     * Look at, disable, delete and correct the server's accounts and bots.
     */
    ACCOUNTS,

    /**
     * List the spaces the server hosts and withhold content.
     */
    CONTENT,

    /**
     * Block accounts and domains of other servers.
     */
    BLOCKS,

    /**
     * Receive and handle reports.
     */
    REPORTS,

    /**
     * Create invitations where administrators may, without the limits of other accounts, and end those of anyone.
     */
    INVITATIONS,

    /**
     * Look at the server's state, open and close registration, accept new host keys of other domains and announce.
     */
    SERVER,

    /**
     * Promote and demote administrators.
     */
    PROMOTE;

    /**
     * Every permission there is.
     */
    public static final Set<ManagementPermission> ALL = Collections.unmodifiableSet(EnumSet.complementOf(EnumSet.of(UNKNOWN)));
}
