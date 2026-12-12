package net.nosial.socialbox.objects.management;

import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.UUID;

/**
 * One action an administrator took, as the server's management log keeps it.
 *
 * @param entryUuid The entry's identifier.
 * @param actor The administrator.
 * @param method The management method called.
 * @param target What it acted on, an address, space or report subject.
 * @param detail What it changed, null if the method says it all.
 * @param created When, in milliseconds.
 */
public record ManagementLogEntry(UUID entryUuid, PeerAddress actor, String method, String target, String detail, long created)
{
}
