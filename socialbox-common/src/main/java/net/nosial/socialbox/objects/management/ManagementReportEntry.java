package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.objects.addresses.PeerAddress;

/**
 * One reporter's report of a subject.
 *
 * @param reporter Who reported it.
 * @param reason Why.
 * @param note What the reporter added, null if nothing.
 * @param created When it was reported, in milliseconds.
 */
public record ManagementReportEntry(PeerAddress reporter, String reason, String note, long created)
{
}
