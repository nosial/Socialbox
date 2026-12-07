package net.nosial.socialbox.client.objects.contacts;

import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.contacts.Contact;
import net.nosial.socialbox.objects.contacts.TrustGrant;

/**
 * How the account relates to a peer, from what its own devices hold (section 14); nothing here comes from a server.
 *
 * @param peer The peer.
 * @param tier The tier.
 * @param contact The contact, null for an unknown peer.
 * @param issued The trust grant this account handed the peer, null if none.
 * @param held The trust grant the peer handed this account, null if none (whether it still holds is {@code check}).
 */
public record Relationship(PeerAddress peer, Tier tier, Contact contact, TrustGrant issued, TrustGrant held)
{
    /**
     * The tiers of section 14.
     */
    public enum Tier
    {
        /**
         * Seen only, so kept in the device's bounded peer cache and never synced.
         */
        UNKNOWN,

        /**
         * A contact, added by direct interaction.
         */
        KNOWN,

        /**
         * A contact the user verified and handed a trust grant.
         */
        TRUSTED,

        /**
         * Blocked, contact or not.
         */
        BLOCKED
    }
}
