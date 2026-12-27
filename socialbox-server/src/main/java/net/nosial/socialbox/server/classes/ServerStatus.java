package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.management.ManagementDeliveries;
import net.nosial.socialbox.objects.management.ManagementStatus;
import net.nosial.socialbox.server.classes.managers.DirectChatManager;
import net.nosial.socialbox.server.classes.managers.InboxManager;
import net.nosial.socialbox.server.classes.stores.StoreQueue;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.classes.transport.ConnectionGuard;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class ServerStatus
{
    private static final int MAX_DOMAINS = 100;

    /**
     * Returns the server's status.
     *
     * @return The status.
     */
    public static ManagementStatus get()
    {
        long asked = System.nanoTime();
        DatabaseConnection.count("SELECT 1");
        long latency = (System.nanoTime() - asked) / 1_000_000;
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();

        try
        {
            FileStore disk = Files.getFileStore(Configuration.getStoreConfiguration().path());
            return new ManagementStatus(SocialboxClient.DEFAULT_CLIENT_VERSION, ManagementFactory.getRuntimeMXBean().getStartTime(), latency,
                    TransientStore.get().getMemoryBytes(), heap.getUsed(), heap.getMax(), disk.getUsableSpace(), disk.getTotalSpace(),
                    ConnectionGuard.openConnections(), deliveries(), Federation.changedDomains());
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns the list of domains that have waiting deliveries, sorted by how many are waiting.
     *
     * @return The list.
     */
    private static List<ManagementDeliveries> deliveries()
    {
        Map<String, Long> waiting = new HashMap<>();
        for(StoreQueue<?> queue : List.of(InboxManager.OUTBOUND, DirectChatManager.OUTBOUND, MoveDelivery.OUTBOUND))
        {
            queue.owners().forEach(domain -> waiting.merge(domain, (long) queue.count(domain), Long::sum));
        }

        return waiting.entrySet().stream().filter(entry -> entry.getValue() > 0).map(entry -> new ManagementDeliveries(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparingLong(ManagementDeliveries::waiting).reversed().thenComparing(ManagementDeliveries::domain)).limit(MAX_DOMAINS).toList();
    }

    /**
     * Reads the domain of another server.
     *
     * @param domain The domain.
     * @return The domain in lower case.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if it is none or this server's own.
     */
    public static String requireOther(String domain)
    {
        String name = domain.strip().toLowerCase(Locale.ROOT);
        if(!Validate.domain(name) || name.equals(ServerIdentity.getDomain()))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "Name the domain of another server");
        }

        return name;
    }
}
