package net.nosial.socialbox.client.enums;

public enum DnsSecurity
{
    /**
     * Signed all the way from the DNS root.
     */
    SIGNED,

    /**
     * The domain, or one above it, is not signed, which the signed zone above that proves.
     */
    UNSIGNED,

    /**
     * Nothing can be said, because the network's DNS server leaves signatures out or did not answer in time.
     */
    UNCHECKED,

    /**
     *  The domain is signed and this answer is not what it signed, so somebody changed it or the domain is misconfigured.
     */
    BOGUS
}
