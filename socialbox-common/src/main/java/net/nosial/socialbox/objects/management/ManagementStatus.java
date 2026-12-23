package net.nosial.socialbox.objects.management;

import java.util.List;

/**
 * How a server is doing. It names no account.
 *
 * @param version The version of the server's software.
 * @param started When it started, in milliseconds.
 * @param databaseLatency How long the database took to answer, in milliseconds.
 * @param storeBytes The memory its store of transient data holds.
 * @param memoryUsed The heap memory in use, in bytes.
 * @param memoryMax The heap memory it may use, in bytes.
 * @param diskFree The free bytes of the disk its store is on.
 * @param diskTotal The size of that disk in bytes.
 * @param connections The open connections.
 * @param deliveries What waits for other domains, most first.
 * @param changedDomains The domains it refuses because none of their known keys vouches for their new ones.
 */
public record ManagementStatus(String version, long started, long databaseLatency, long storeBytes, long memoryUsed, long memoryMax, long diskFree,
                               long diskTotal, long connections, List<ManagementDeliveries> deliveries, List<String> changedDomains)
{
}
