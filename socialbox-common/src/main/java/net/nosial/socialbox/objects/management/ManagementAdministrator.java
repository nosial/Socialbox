package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.List;

/**
 * An administrator of a server.
 *
 * @param address The local account, or the server's host.
 * @param permissions What it may do.
 * @param configured Whether the server's configuration makes it one, so nobody changes it over the protocol.
 * @param promotedBy Who promoted it last, null for a configured one.
 * @param created When it was first promoted, in milliseconds, 0 for a configured one.
 * @param updated When its permissions last changed, in milliseconds, 0 for a configured one.
 */
public record ManagementAdministrator(PeerAddress address, List<ManagementPermission> permissions, boolean configured, PeerAddress promotedBy, long created, long updated)
{
}
