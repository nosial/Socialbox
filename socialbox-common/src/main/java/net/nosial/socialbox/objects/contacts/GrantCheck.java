package net.nosial.socialbox.objects.contacts;

import net.nosial.socialbox.enums.contacts.GrantStatus;

/**
 * The grantor's server's answer about a trust grant (section 14). A revoked grant comes with the grantor's signed
 * revocation, which the asker verifies, so a server cannot claim a revocation the grantor never made.
 *
 * @param status The status.
 * @param revocation The signed revocation, for {@link GrantStatus#REVOKED}; null otherwise.
 */
public record GrantCheck(GrantStatus status, RelationshipEntry revocation)
{
}
