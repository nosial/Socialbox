package net.nosial.socialbox.client.enums;

public enum PortableStatus
{
    /**
     * Every author's current log vouches for what the file holds.
     */
    CONFIRMED,

    /**
     * The file checks out by the logs it carries, and nothing newer could be had for at least one author, whose server did not
     * answer or whose account is gone.
     */
    OFFLINE,

    /**
     * An author's current log does not vouch for a session that signed, most likely because it was revoked.
     */
    REVOKED,

    /**
     * An author's server shows a log that contradicts the one in the file, and no recovery explains it.
     */
    FORKED
}
