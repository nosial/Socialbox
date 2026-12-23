package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * A block of an account of another domain, or of a whole domain.
 *
 * @param subject The account, or {@code host@domain} for the whole domain.
 * @param note The administrator's note, null if none.
 * @param actor The administrator who placed it.
 * @param created When, in milliseconds.
 */
public record ManagementBlockEntry(PeerAddress subject, String note, PeerAddress actor, long created)
{
}
