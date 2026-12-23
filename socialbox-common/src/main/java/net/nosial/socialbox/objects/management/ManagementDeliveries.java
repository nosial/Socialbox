package net.nosial.socialbox.objects.management;

/**
 * What waits to be delivered to another domain.
 *
 * @param domain The domain.
 * @param waiting The mail, chat messages and move notices waiting for it.
 */
public record ManagementDeliveries(String domain, long waiting)
{
}
