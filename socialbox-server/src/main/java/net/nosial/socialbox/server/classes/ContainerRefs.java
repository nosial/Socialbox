/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardState;
import net.nosial.socialbox.objects.chats.ChatState;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.server.SocialboxServer;
import net.nosial.socialbox.server.classes.managers.BoardManager;
import net.nosial.socialbox.server.classes.managers.ChatManager;
import net.nosial.socialbox.server.classes.managers.FileManager;
import net.nosial.socialbox.server.enums.DatabaseTable;
import net.nosial.socialbox.server.enums.ContainerType;
import net.nosial.socialbox.server.interfaces.FileContainerProviderInterface;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

public final class ContainerRefs
{
    private static final Logger log = LoggerFactory.getLogger(ContainerRefs.class);
    private static final long ORPHAN_AGE = 86_400_000L;
    private static final String UNREFERENCED = "NOT EXISTS (SELECT 1 FROM container_refs r WHERE r.container=f.container AND r.file_uuid=f.file_uuid)";
    private static final String REFERENCED = "EXISTS (SELECT 1 FROM container_refs r WHERE r.container=f.container AND r.file_uuid=f.file_uuid)";

    /**
     * Sets the files an item carries, and deletes the files nothing carries any more. Runs inside the space's lock.
     *
     * @param container The container.
     * @param item The post, comment, message or sealed record.
     * @param files The container files it carries now.
     * @param author The item's author, who may only add files it uploaded itself; null for a private space, whose
     *               records name nobody.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS if an added file is unfinished, gone, of another container or
     *                            another uploader's, QUOTA_EXCEEDED if the space cannot make room for it.
     */
    public static void attach(String container, UUID item, Collection<UUID> files, PeerAddress author)
    {
        Set<UUID> before = new HashSet<>(filesOf(container, List.of(item)));
        Set<UUID> now = new LinkedHashSet<>(files);
        List<UUID> added = now.stream().filter(file -> !before.contains(file)).toList();
        boolean charged = false;
        for(UUID fileUuid : added)
        {
            FileInfo file = FileManager.get(fileUuid);
            if(file == null || file.status() != FileStatus.COMPLETE || !container.equals(file.container()) || (author != null && !author.equals(file.owner())))
            {
                throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, "An item carries files its author uploaded to the space first");
            }

            charged |= file.owner() != null && !ServerIdentity.isLocal(file.owner());
        }

        DatabaseConnection.batch("INSERT IGNORE INTO container_refs (container, file_uuid, item_uuid) VALUES (?, ?, ?)",
                added.stream().map(file -> new Object[]{container, file, item}).toList());
        List<UUID> dropped = before.stream().filter(file -> !now.contains(file)).toList();
        if(!dropped.isEmpty())
        {
            DatabaseConnection.update("DELETE FROM container_refs WHERE container=? AND item_uuid=? AND file_uuid IN (?)", container, item, dropped);
            deleteLater(container, dropped);
        }

        if(charged)
        {
            makeRoom(container, author, 0);
        }
    }

    /**
     * Forgets what items carried once they are gone, and deletes the files nothing else carries.
     *
     * @param container The container.
     * @param items The items removed.
     */
    public static void release(String container, Collection<UUID> items)
    {
        if(items.isEmpty())
        {
            return;
        }

        List<UUID> files = filesOf(container, items);
        if(!files.isEmpty())
        {
            DatabaseConnection.update("DELETE FROM container_refs WHERE container=? AND item_uuid IN (?)", container, items);
            deleteLater(container, files);
        }
    }

    /**
     * Returns the files items carry.
     */
    private static List<UUID> filesOf(String container, Collection<UUID> items)
    {
        return DatabaseConnection.query("SELECT DISTINCT file_uuid FROM container_refs WHERE container=? AND item_uuid IN (?)",
                resultSet -> DatabaseConnection.uuid(resultSet, "file_uuid"), container, items);
    }

    /**
     * Returns whether something carries a file. Until then only its uploader may read it.
     *
     * @param container The container.
     * @param file The file.
     * @return True if carried.
     */
    public static boolean isReferenced(String container, UUID file)
    {
        return DatabaseConnection.count("SELECT COUNT(*) FROM container_refs WHERE container=? AND file_uuid=?", container, file) > 0;
    }

    /**
     * Returns the items of a public space that carry a file, so a reader finds its key in their content.
     *
     * @param container The container.
     * @param file The file.
     * @return The items, at most 10, null if the container is not a public space's.
     */
    public static List<UUID> items(String container, UUID file)
    {
        if(!isCounted(container) || ContainerName.isPrivateSpace(container))
        {
            return null;
        }

        return DatabaseConnection.query("SELECT item_uuid FROM container_refs WHERE container=? AND file_uuid=? LIMIT 10",
                resultSet -> DatabaseConnection.uuid(resultSet, "item_uuid"), container, file);
    }

    /**
     * Returns what an uploader holds in a container that nothing carries yet, unfinished uploads included.
     *
     * @param container The container.
     * @param owner The uploader's address, null for an anonymous session.
     * @param session The anonymous session, used when there is no address.
     * @return The number of files.
     */
    public static long countUnattached(String container, PeerAddress owner, UUID session)
    {
        return owner == null ?
                DatabaseConnection.count("SELECT COUNT(*) FROM files f WHERE f.container=? AND f.status<>? AND f.owner_session=? AND " + UNREFERENCED,
                        container, FileStatus.DELETED.getName(), session) :
                DatabaseConnection.count("SELECT COUNT(*) FROM files f WHERE f.container=? AND f.status<>? AND f.owner_address=? AND " + UNREFERENCED,
                        container, FileStatus.DELETED.getName(), owner);
    }

    /**
     * Returns the bytes charged to a container that nothing carries yet, unfinished uploads included.
     *
     * @param container The container.
     * @return The sealed bytes.
     */
    public static long unattachedBytes(String container)
    {
        return DatabaseConnection.count("""
                SELECT IFNULL(SUM(f.sealed_size), 0)
                FROM files f
                WHERE f.container=? AND f.status<>? AND f.owner_account_uuid IS NULL AND %s
                """.formatted(UNREFERENCED), container, FileStatus.DELETED.getName());
    }

    /**
     * Deletes complete container files nothing carried for a day (uploads never attached, or left behind).
     *
     * @return The files deleted.
     */
    public static int sweep()
    {
        long after = sweepAfter;
        List<Object[]> candidates = DatabaseConnection.query("""
                SELECT f.file_uuid, f.container, f.completed
                FROM files f
                WHERE f.container IS NOT NULL AND f.status=? AND f.completed>? AND f.completed<? AND %s
                ORDER BY f.completed LIMIT 1000
                """.formatted(UNREFERENCED),
                resultSet -> new Object[]{DatabaseConnection.uuid(resultSet, "file_uuid"), resultSet.getString("container"), resultSet.getLong("completed")},
                FileStatus.COMPLETE.getName(), Math.max(0, after), System.currentTimeMillis() - ORPHAN_AGE);
        sweepAfter = candidates.size() < 1000 ? 0 : (long) candidates.getLast()[2];
        int deleted = 0;
        for(Object[] candidate : candidates)
        {
            if(isCounted((String) candidate[1]) && deleteIfUnreferenced((String) candidate[1], (UUID) candidate[0]))
            {
                deleted++;
            }
        }

        return deleted;
    }

    private static volatile long sweepAfter;

    /**
     * Returns an account's complete uploads into counted containers that nothing carried since before a time.
     *
     * @param accountUuid The uploading account.
     * @param completedBefore Only uploads completed before this time (ms).
     * @return The files, at most 1000.
     */
    public static List<UUID> unreferenced(UUID accountUuid, long completedBefore)
    {
        return DatabaseConnection.query("""
                SELECT f.file_uuid, f.container
                FROM files f
                WHERE f.owner_account_uuid=? AND f.container IS NOT NULL AND f.status=? AND f.completed>0 AND f.completed<? AND %s
                LIMIT 1000
                """.formatted(UNREFERENCED), resultSet -> isCounted(resultSet.getString("container")) ? DatabaseConnection.uuid(resultSet, "file_uuid") : null,
                accountUuid, FileStatus.COMPLETE.getName(), completedBefore).stream().filter(Objects::nonNull).toList();
    }

    /**
     * Returns whether a container's files must be carried by something, as those of every board and group chat are. A
     * direct chat's files are the uploader's own.
     *
     * @param container The container.
     * @return True if counted.
     */
    public static boolean isCounted(String container)
    {
        ContainerType type = ContainerName.typeOf(container);
        return type == ContainerType.BOARD || type == ContainerType.CHAT;
    }

    /**
     * Runs work inside the lock of the space a container belongs to, or inside a plain transaction for other files.
     *
     * @param container The container, may be null.
     * @param work The work.
     * @param <T> The result type.
     * @return The work's result.
     */
    public static <T> T locked(String container, Supplier<T> work)
    {
        if(container != null && isCounted(container))
        {
            DatabaseTable table = ContainerName.isPrivateSpace(container) ? DatabaseTable.SPACES :
                    ContainerName.typeOf(container) == ContainerType.BOARD ? DatabaseTable.BOARDS : DatabaseTable.CHATS;
            return DatabaseConnection.withRowLock(table, "address", container, work);
        }

        List<T> result = new ArrayList<>(1);
        DatabaseConnection.transaction(() -> result.add(work.get()));
        return result.getFirst();
    }

    /**
     * A file a full space may drop.
     *
     * @param file The file.
     * @param size Its sealed size.
     */
    public record Candidate(UUID file, long size)
    {
    }

    /**
     * Makes a full public space hold its attachments again, by dropping old ones (see {@link #choose}). Runs inside the
     * space's lock once an item took its files up, or before an upload starts, to refuse one there would be no room for.
     *
     * @param container The container.
     * @param uploader The uploader, of another domain.
     * @param upcoming The size of an upload about to start, 0 to drop files now.
     * @throws SocialboxException With QUOTA_EXCEEDED if too little may be dropped.
     */
    public static void makeRoom(String container, PeerAddress uploader, long upcoming)
    {
        FileContainerProviderInterface provider = FileManager.getProvider(container);
        long capacity = provider == null ? 0 : provider.getCapacity(container);
        if(capacity <= 0 || provider.getRemaining(container) >= upcoming)
        {
            return;
        }

        Map<String, Long> held = new HashMap<>();
        DatabaseConnection.query("""
                SELECT f.owner_address, SUM(f.sealed_size) AS bytes
                FROM files f
                WHERE f.container=? AND f.status=? AND f.owner_account_uuid IS NULL AND f.owner_address IS NOT NULL AND %s
                GROUP BY f.owner_address
                """.formatted(REFERENCED), resultSet -> held.put(resultSet.getString("owner_address"), resultSet.getLong("bytes")), container,
                FileStatus.COMPLETE.getName());
        held.merge(uploader.toString(), upcoming, Long::sum);
        long needed = held.values().stream().mapToLong(Long::longValue).sum() - capacity;
        if(needed <= 0)
        {
            return;
        }

        Predicate<UUID> pinned = pinned(container);
        List<UUID> chosen = choose(held, uploader.toString(), needed, owner -> candidates(container, owner, pinned));
        if(chosen == null)
        {
            throw SocialboxException.limit(StandardError.QUOTA_EXCEEDED, "The space's file storage is full", capacity);
        }

        if(upcoming == 0)
        {
            for(UUID file : chosen)
            {
                DatabaseConnection.update("DELETE FROM container_refs WHERE container=? AND file_uuid=?", container, file);
                delete(file);
            }
        }
    }

    /**
     * Returns the oldest attachments of an uploader a full space may drop, which are at least a day old and not of a
     * pinned item.
     */
    private static List<Candidate> candidates(String container, String owner, Predicate<UUID> pinned)
    {
        Map<UUID, Long> files = new LinkedHashMap<>();
        Set<UUID> kept = new HashSet<>();
        DatabaseConnection.query("""
                SELECT f.file_uuid, f.sealed_size, r.item_uuid
                FROM files f
                JOIN container_refs r ON r.container=f.container AND r.file_uuid=f.file_uuid
                WHERE f.container=? AND f.owner_address=? AND f.status=? AND f.owner_account_uuid IS NULL AND f.completed<?
                ORDER BY f.completed, f.file_uuid LIMIT 1000
                """, resultSet ->
                {
                    UUID file = DatabaseConnection.uuid(resultSet, "file_uuid");
                    files.put(file, resultSet.getLong("sealed_size"));
                    if(pinned.test(DatabaseConnection.uuid(resultSet, "item_uuid")))
                    {
                        kept.add(file);
                    }

                    return null;
                }, container, owner, FileStatus.COMPLETE.getName(), System.currentTimeMillis() - ORPHAN_AGE);
        files.keySet().removeAll(kept);
        return files.entrySet().stream().map(file -> new Candidate(file.getKey(), file.getValue())).toList();
    }

    /**
     * Returns what tells the pinned items of a public space.
     */
    private static Predicate<UUID> pinned(String container)
    {
        BoardAddress board = ContainerName.board(container);
        if(board != null)
        {
            BoardState state = BoardManager.state(board);
            return item -> state != null && state.isPinned(item);
        }

        ChatState state = ChatManager.state(ContainerName.chat(container));
        return item -> state != null && state.isPinned(item);
    }

    /**
     * Chooses the attachments a full space drops for an uploader. The uploader's own go first. After them go those of the
     * domain holding the most, as long as it still holds at least as much as the uploader's domain, and inside the
     * uploader's domain those of accounts that hold at least as much as the uploader. A large upload therefore never
     * pushes out what others with less hold.
     *
     * @param held The bytes each uploader holds, the new files counted.
     * @param uploader The uploader making room.
     * @param needed The bytes to free.
     * @param oldest Returns an uploader's attachments that may be dropped, oldest first.
     * @return The files to drop, null if they would not free enough.
     */
    public static List<UUID> choose(Map<String, Long> held, String uploader, long needed, Function<String, List<Candidate>> oldest)
    {
        Map<String, Long> accounts = new HashMap<>(held);
        Map<String, Long> domains = new HashMap<>();
        accounts.forEach((account, bytes) -> domains.merge(domain(account), bytes, Long::sum));
        String home = domain(uploader);
        Set<String> others = new HashSet<>(accounts.keySet());
        others.remove(uploader);
        List<UUID> chosen = new ArrayList<>();
        long[] left = {needed};
        for(Candidate file : oldest.apply(uploader))
        {
            if(left[0] <= 0)
            {
                return chosen;
            }

            drop(file, uploader, accounts, domains, chosen, left);
        }

        Map<String, List<Candidate>> queues = new HashMap<>();
        while(left[0] > 0)
        {
            // The largest domain first, and in it the largest account
            String victim = others.stream().max(Comparator.comparingLong((String account) -> domains.get(domain(account)))
                    .thenComparingLong(accounts::get).thenComparing(Comparator.naturalOrder())).orElse(null);
            if(victim == null)
            {
                return null;
            }

            List<Candidate> queue = queues.computeIfAbsent(victim, account -> new ArrayList<>(oldest.apply(account)));
            boolean neighbour = domain(victim).equals(home);
            long more = neighbour ? accounts.get(victim) - accounts.get(uploader) : domains.get(domain(victim)) - domains.get(home);
            queue.removeIf(file -> file.size() > more);
            if(queue.isEmpty())
            {
                others.remove(victim);
                continue;
            }

            drop(queue.removeFirst(), victim, accounts, domains, chosen, left);
        }

        return chosen;
    }

    /**
     * Processes the removal of a candidate file, adjusting associated metadata and bookkeeping.
     *
     * @param file The candidate file to be dropped. Contains details such as its identifier and size.
     * @param owner The owner of the file, represented as a string.
     * @param accounts A map of account identifiers to the total bytes they hold. Updates reflect the removal of the file's size.
     * @param domains A map of domain names to the total bytes they hold. Updates reflect the removal of the file's size based on the owner's domain.
     * @param chosen A list to which the file's identifier is added once dropped.
     * @param left A single-element array tracking the remaining bytes that need to be dropped. This value is decremented by the size of the file.
     */
    private static void drop(Candidate file, String owner, Map<String, Long> accounts, Map<String, Long> domains, List<UUID> chosen, long[] left)
    {
        chosen.add(file.file());
        accounts.merge(owner, -file.size(), Long::sum);
        domains.merge(domain(owner), -file.size(), Long::sum);
        left[0] -= file.size();
    }

    /**
     * Extracts the domain from an email address.
     *
     * @param address The email address from which to extract the domain. Must include an '@' symbol.
     * @return The domain part of the email address, which is the substring after the last '@' character.
     */
    private static String domain(String address)
    {
        return address.substring(address.lastIndexOf('@') + 1);
    }

    /**
     * Schedules a deferred deletion of files in the specified container. This method ensures that
     * the deletion is executed asynchronously after the current database transaction is committed.
     *
     * @param container The name of the container where the files are stored.
     * @param files A list of file identifiers (UUIDs) to potentially delete if they are unreferenced.
     */
    private static void deleteLater(String container, List<UUID> files)
    {
        DatabaseConnection.afterCommit(() -> SocialboxServer.EXECUTOR.execute(() -> files.forEach(file -> deleteIfUnreferenced(container, file))));
    }

    /**
     * Deletes a file when nothing carries it, under the space's lock so that nothing takes it up meanwhile.
     *
     * @param container The container whose references are checked.
     * @param file The file to delete if unreferenced.
     * @return True if it was deleted.
     */
    private static boolean deleteIfUnreferenced(String container, UUID file)
    {
        try
        {
            return locked(container, () -> !isReferenced(container, file) && delete(file));
        }
        catch(RuntimeException e)
        {
            // The sweep takes it up again
            log.warn("Failed to delete the unreferenced file {}", file, e);
            return false;
        }
    }

    /**
     * Deletes a file if it still exists.
     *
     * @param fileUuid The file to delete.
     * @return True if this call deleted it.
     */
    private static boolean delete(UUID fileUuid)
    {
        FileInfo file = FileManager.get(fileUuid);
        return file != null && FileManager.delete(file);
    }
}
