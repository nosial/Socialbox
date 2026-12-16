package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.SocialboxServer;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.enums.ContainerType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class ContainerRefs
{
    private static final Logger log = LoggerFactory.getLogger(ContainerRefs.class);
    private static final long ORPHAN_AGE = 86_400_000L;

    /**
     * Replaces the files an item references, and deletes the files nothing references any more.
     *
     * @param container The container.
     * @param item The post, comment or message.
     * @param files The container files it references now (empty when it was deleted).
     */
    public static void set(String container, UUID item, List<UUID> files)
    {
        if(item == null || !isCounted(container))
        {
            return;
        }

        List<UUID> before = DatabaseConnection.query("SELECT file_uuid FROM container_refs WHERE container=? AND item_uuid=?", resultSet ->
                DatabaseConnection.uuid(resultSet, "file_uuid"), container, item);
        Set<UUID> now = new HashSet<>(files);
        DatabaseConnection.update("DELETE FROM container_refs WHERE container=? AND item_uuid=?", container, item);
        DatabaseConnection.batch("INSERT IGNORE INTO container_refs (container, file_uuid, item_uuid) VALUES (?, ?, ?)",
                now.stream().map(file -> new Object[]{container, file, item}).toList());

        List<UUID> dropped = new ArrayList<>();
        for(UUID file : before)
        {
            if(!now.contains(file))
            {
                dropped.add(file);
            }
        }

        if(!dropped.isEmpty())
        {
            SocialboxServer.EXECUTOR.execute(() -> dropped.forEach(file -> deleteIfUnreferenced(container, file)));
        }
    }

    /**
     * Returns the items of a counted container that reference a file, so a reader finds its key in their content.
     *
     * @param container The container.
     * @param file The file.
     * @return The items, at most 10, empty if the container is not counted.
     */
    public static List<UUID> items(String container, UUID file)
    {
        if(!isCounted(container))
        {
            return List.of();
        }

        return DatabaseConnection.query("SELECT item_uuid FROM container_refs WHERE container=? AND file_uuid=? LIMIT 10", resultSet ->
                DatabaseConnection.uuid(resultSet, "item_uuid"), container, file);
    }

    /**
     * Deletes complete container files nothing referenced for a day (uploads never attached, or left behind).
     *
     * @return The files deleted.
     */
    public static int sweep()
    {
        long after = sweepAfter;
        List<Object[]> candidates = DatabaseConnection.query("SELECT f.file_uuid, f.container, f.completed FROM files f LEFT JOIN container_refs r ON " +
                        "r.container=f.container AND r.file_uuid=f.file_uuid WHERE f.container IS NOT NULL AND f.status=? AND f.completed>? AND f.completed<? AND " +
                        "r.file_uuid IS NULL ORDER BY f.completed LIMIT 1000",
                resultSet -> new Object[]{isCounted(resultSet.getString("container")) ? DatabaseConnection.uuid(resultSet, "file_uuid") : null,
                        resultSet.getLong("completed")}, FileStatus.COMPLETE.getName(), Math.max(0, after), System.currentTimeMillis() - ORPHAN_AGE);
        sweepAfter = candidates.size() < 1000 ? 0 : (long) candidates.getLast()[1];
        int deleted = 0;
        for(Object[] candidate : candidates)
        {
            if(candidate[0] instanceof UUID file && delete(file))
            {
                deleted++;
            }
        }

        return deleted;
    }

    private static volatile long sweepAfter;

    /**
     * Returns an account's complete uploads into counted containers that nothing referenced since before a time.
     *
     * @param accountUuid The uploading account.
     * @param completedBefore Only uploads completed before this time (ms).
     * @return The files, at most 1000.
     */
    public static List<UUID> unreferenced(UUID accountUuid, long completedBefore)
    {
        return DatabaseConnection.query("SELECT f.file_uuid, f.container FROM files f LEFT JOIN container_refs r ON r.container=f.container AND " +
                        "r.file_uuid=f.file_uuid WHERE f.owner_account_uuid=? AND f.container IS NOT NULL AND f.status=? AND f.completed>0 AND f.completed<? AND " +
                        "r.file_uuid IS NULL LIMIT 1000",
                resultSet -> isCounted(resultSet.getString("container")) ? DatabaseConnection.uuid(resultSet, "file_uuid") : null,
                accountUuid.toString(), FileStatus.COMPLETE.getName(), completedBefore).stream().filter(Objects::nonNull).toList();
    }

    /**
     * Returns whether a container's references are counted, which they are for public and personal boards and public
     * group chats.
     *
     * @param container The container.
     * @return True if counted.
     */
    public static boolean isCounted(String container)
    {
        ContainerType type = ContainerName.typeOf(container);
        return (type == ContainerType.BOARD || type == ContainerType.CHAT) && !ContainerName.isPrivateSpace(container);
    }

    /**
     * Deletes a file when it is no longer referenced by the specified container.
     *
     * @param container The container whose references are checked.
     * @param file The file to delete if unreferenced.
     */
    private static void deleteIfUnreferenced(String container, UUID file)
    {
        if(DatabaseConnection.count("SELECT COUNT(*) FROM container_refs WHERE container=? AND file_uuid=?", container, file) == 0)
        {
            delete(file);
        }
    }

    /**
     * Deletes the file if it exists and has not already been marked deleted.
     *
     * @param fileUuid The file to delete.
     * @return True if the file existed and was deleted, false if it was missing, already deleted, or deletion failed.
     */
    private static boolean delete(UUID fileUuid)
    {
        try
        {
            FileInfo file = FileManager.get(fileUuid);
            if(file != null && file.status() != FileStatus.DELETED)
            {
                FileManager.delete(file);
                return true;
            }
        }
        catch(RuntimeException e)
        {
            log.warn("Failed to delete the unreferenced file {}", fileUuid, e);
        }

        return false;
    }
}
