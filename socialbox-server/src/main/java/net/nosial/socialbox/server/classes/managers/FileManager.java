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

package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.server.classes.PeerResolver;
import net.nosial.socialbox.enums.ProtocolConstant;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.FileCryptography;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileGrant;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.ContainerName;
import net.nosial.socialbox.server.classes.ContainerRefs;
import net.nosial.socialbox.server.classes.DataTransfers;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.EventJournal;
import net.nosial.socialbox.server.classes.FileStorage;
import net.nosial.socialbox.server.classes.ServerIdentity;
import net.nosial.socialbox.enums.EventType;
import net.nosial.socialbox.objects.files.FileChange;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.classes.stores.StoreMap;
import net.nosial.socialbox.server.classes.stores.TransientStore;
import net.nosial.socialbox.server.enums.DatabaseTable;
import net.nosial.socialbox.server.enums.ContainerType;
import net.nosial.socialbox.server.enums.ServerLimit;
import net.nosial.socialbox.server.classes.Locks;
import net.nosial.socialbox.server.interfaces.FileContainerProviderInterface;
import net.nosial.socialbox.server.objects.SessionRow;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class FileManager
{
    private static final StoreMap<Boolean> CHUNKS = TransientStore.map("file_chunks", Boolean.class);
    private static final StoreMap<Long> ACTIVITY = TransientStore.map("file_upload_activity", Long.class);
    private static final long ORPHAN_AGE = 3_600_000L;

    private static final String ERROR_NOT_FOUND = "No such file";
    private static final String ERROR_SHAPE = "The declared chunks do not have a shape this server accepts";
    private static final String ERROR_QUOTA = "The file storage is full";
    private static final String ERROR_PENDING = "Too many unfinished uploads";
    private static final String ERROR_SHARE = "Uploaders of this domain hold as much of this container as this server allows";
    private static final String ERROR_UNATTACHED = "Too many uploads to this space that nothing carries yet";
    private static final String ERROR_CONTAINER = "Uploads to this container are not allowed";

    private static final Map<ContainerType, FileContainerProviderInterface> PROVIDERS = new ConcurrentHashMap<>();
    private static final long OPENED_AGE = 3_600_000L;
    private static final Cache<UUID, Map<UUID, Long>> ACCESS = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterAccess(Duration.ofMillis(Math.max(1, Configuration.getFilesConfiguration().accessCacheTtl())))
            .build();
    private static final Cache<UUID, Map<UUID, Long>> OPENED = Caffeine.newBuilder()
            .maximumSize(50_000)
            .expireAfterAccess(Duration.ofMillis(OPENED_AGE))
            .build();

    /**
     * Registers the provider of a function set's types of containers, e.g. boards.
     *
     * @param provider The provider.
     */
    public static void registerProvider(FileContainerProviderInterface provider)
    {
        for(ContainerType type : provider.getTypes())
        {
            PROVIDERS.put(type, provider);
        }
    }

    /**
     * Returns the provider of a container.
     *
     * @param container The container, e.g. {@code !name@domain}.
     * @return The provider, or null if no function set provides it.
     */
    public static FileContainerProviderInterface getProvider(String container)
    {
        ContainerType type = ContainerName.typeOf(container);
        return type == null ? null : PROVIDERS.get(type);
    }

    /**
     * Checks that a session may use files at all. Authenticated sessions (local or of another domain) may, and so may
     * anonymous sessions, which only reach containers that admit them by proof. Sessions still registering or signing
     * in may not.
     *
     * @param session The session.
     * @throws SocialboxException With AUTHENTICATION_REQUIRED otherwise.
     */
    public static void requireCaller(SessionRow session)
    {
        if(!session.isAuthenticated() && !session.isAnonymous())
        {
            throw new SocialboxException(StandardError.AUTHENTICATION_REQUIRED, "Finish signing in first");
        }
    }

    /**
     * Starts an upload. It checks the declared shape and reserves the quota of the whole file at once, so an upload can
     * never run out of space half way.
     *
     * @param session The uploading session.
     * @param chunkSize The chunk size, one of {@code files_chunk_sizes}.
     * @param chunkCount The chunk count.
     * @param finalSize The sealed size of the last chunk.
     * @param container The container, null for the uploader's own files.
     * @param proof The container proof, null if none.
     * @return The new file.
     * @throws SocialboxException With RPC_INVALID_ARGUMENTS, LIMIT_EXCEEDED, QUOTA_EXCEEDED or FORBIDDEN.
     */
    public static FileInfo create(SessionRow session, int chunkSize, long chunkCount, int finalSize, String container, byte[] proof)
    {
        return create(session, chunkSize, chunkCount, finalSize, container, proof, null);
    }

    /**
     * Starts an upload under a uuid the file already has, so a moved account hosts its file again with the same sealed
     * chunks.
     *
     * @param session The uploading session.
     * @param chunkSize The chunk size.
     * @param chunkCount The chunk count.
     * @param finalSize The sealed size of the last chunk.
     * @param container The container, null for the uploader's own files.
     * @param proof The container proof, null if none.
     * @param existingUuid The file's existing uuid, null for a new one.
     * @return The new file.
     * @throws SocialboxException With CONFLICT when this server holds the uuid, and as {@link #create(SessionRow, int, long, int, String, byte[])}.
     */
    public static FileInfo create(SessionRow session, int chunkSize, long chunkCount, int finalSize, String container, byte[] proof, UUID existingUuid)
    {
        LimitsConfiguration limits = Configuration.getLimitsConfiguration();
        if(chunkCount < 1 || !FileCryptography.isWellFormedFinalChunk(finalSize, chunkSize))
        {
            throw new SocialboxException(StandardError.RPC_INVALID_ARGUMENTS, ERROR_SHAPE);
        }

        long maxFileSize = limits.get(ServerProperty.MAX_FILE_SIZE);
        if(chunkCount > maxFileSize / chunkSize + 1)
        {
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The file is larger than max_file_size");
        }

        long sealedSize = FileCryptography.sealedFileSize(chunkCount, chunkSize, finalSize);
        byte[] accountId = container != null || session.getAccountUuid() == null ? null :
                AccountLogManager.getState(AccountManager.getAccount(session.getAccountUuid())).getAccountId();
        byte[] owner = container != null ? Uuids.fileOwner(container) : accountId == null ? null :
                Uuids.fileOwner(accountId, RelationshipManager.salt(session.getAccountUuid()));
        if(existingUuid != null && (owner == null || !Uuids.isFileOf(existingUuid, owner)))
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "The file is not the caller's");
        }

        if(existingUuid != null && DatabaseConnection.count("SELECT COUNT(*) FROM files WHERE file_uuid=?", existingUuid) > 0)
        {
            throw new SocialboxException(StandardError.CONFLICT, "This server holds a file with that uuid");
        }

        UUID fileUuid = existingUuid != null ? existingUuid : owner == null ? Uuids.generate() : Uuids.file(owner);
        long now = System.currentTimeMillis();
        long expires = now + limits.get(ServerLimit.FILES_UPLOAD_LIFETIME);
        FileContainerProviderInterface provider = null;
        if(container != null)
        {
            // Containers belong to function sets, which decide who uploads into them
            provider = getProvider(container);
            if(provider == null || !provider.canUpload(session, container, sealedSize, proof))
            {
                throw new SocialboxException(StandardError.FORBIDDEN, ERROR_CONTAINER);
            }
        }

        UUID accountUuid = session.getAccountUuid();
        if(accountUuid == null)
        {
            if(provider == null)
            {
                throw new SocialboxException(StandardError.FORBIDDEN, ERROR_CONTAINER);
            }

            String domain = session.getAddress() == null ? null : session.getAddress().domain();
            String group = domain == null ? "session/" + session.getUuid() : "domain/" + domain;
            FileContainerProviderInterface reserving = provider;
            Locks.withLock("files/" + container + "/" + group, () ->
            {
                GroupUploads uploads = getGroupUploads(container, session.getUuid(), domain);
                if(uploads.bytes() + sealedSize > limits.get(ServerLimit.FILES_MAX_CONTAINER_SHARE))
                {
                    throw SocialboxException.limit(StandardError.QUOTA_EXCEEDED, ERROR_SHARE, limits.get(ServerLimit.FILES_MAX_CONTAINER_SHARE));
                }

                if(uploads.pending() + 1 > limits.get(ServerLimit.FILES_MAX_PENDING_UPLOADS) || uploads.pendingBytes() + sealedSize > maxFileSize)
                {
                    throw new SocialboxException(StandardError.LIMIT_EXCEEDED, ERROR_PENDING, Map.of("limit", limits.get(ServerLimit.FILES_MAX_PENDING_UPLOADS)));
                }

                requireFewUnattached(session, container);
                long capacity = reserving.getCapacity(container);
                if(capacity > 0)
                {
                    if(ContainerRefs.unattachedBytes(container) + sealedSize > capacity / 10)
                    {
                        throw SocialboxException.limit(StandardError.QUOTA_EXCEEDED, ERROR_UNATTACHED, capacity / 10);
                    }

                    ContainerRefs.makeRoom(container, session.getAddress(), sealedSize);
                }


                DatabaseConnection.transaction(() ->
                {
                    if(!reserving.reserve(container, sealedSize))
                    {
                        throw new SocialboxException(StandardError.QUOTA_EXCEEDED, ERROR_QUOTA);
                    }

                    DatabaseConnection.update("""
                            INSERT INTO files (file_uuid, owner_address, owner_session, owner_account_uuid, container, chunk_size, chunk_count, final_size,
                                sealed_size, status, created, expires)
                            VALUES (?, ?, ?, NULL, ?, ?, ?, ?, ?, ?, ?, ?)
                            """, fileUuid, session.getAddress(), session.getAddress() == null ? session.getUuid() : null, container, chunkSize, chunkCount,
                            finalSize, sealedSize, FileStatus.UPLOADING.getName(), now, expires);
                });
            });
            return get(fileUuid);
        }

        FilesState before = getState(accountUuid);
        if(!fits(before, sealedSize, limits))
        {
            releaseOrphans(accountUuid);
            DatabaseConnection.update("""
                    UPDATE account_state
                    SET files_pending=(SELECT COUNT(*) FROM files WHERE owner_account_uuid=? AND status=?)
                    WHERE account_uuid=?
                    """, accountUuid, FileStatus.UPLOADING.getName(), accountUuid);
        }

        DatabaseConnection.withPeerLock(accountUuid, () ->
        {
            requireFewUnattached(session, container);
            FilesState state = getState(accountUuid);
            if(state.pending() + 1 > limits.get(ServerLimit.FILES_MAX_PENDING_UPLOADS))
            {
                throw new SocialboxException(StandardError.LIMIT_EXCEEDED, ERROR_PENDING, Map.of("limit", limits.get(ServerLimit.FILES_MAX_PENDING_UPLOADS)));
            }

            if(state.files() + 1 > limits.get(ServerLimit.FILES_MAX_FILES) || state.bytes() + sealedSize > limits.get(ServerLimit.FILES_MAX_BYTES))
            {
                throw new SocialboxException(StandardError.QUOTA_EXCEEDED, ERROR_QUOTA, Map.of("limit", state.files() + 1 > limits.get(
                        ServerLimit.FILES_MAX_FILES) ? limits.get(ServerLimit.FILES_MAX_FILES) : limits.get(ServerLimit.FILES_MAX_BYTES), "files",
                        state.files(), "bytes", state.bytes(), "scopes", List.of()));
            }

            DatabaseConnection.update("""
                    INSERT INTO files (file_uuid, owner_address, owner_account_uuid, container, chunk_size, chunk_count, final_size, sealed_size,
                        status, created, expires)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, fileUuid, session.getAddress(), accountUuid, container, chunkSize, chunkCount, finalSize, sealedSize, FileStatus.UPLOADING.getName(),
                    now, expires);
            DatabaseConnection.update("""
                    INSERT INTO account_state (account_uuid, files, files_bytes, files_pending)
                    VALUES (?, 1, ?, 1)
                    ON DUPLICATE KEY UPDATE files=files+1, files_bytes=files_bytes+VALUES(files_bytes), files_pending=files_pending+1
                    """, accountUuid, sealedSize);
            return null;
        });

        return get(fileUuid);
    }

    /**
     * Checks that a session may upload into a container, and that the session's domain does not hold too many uploads
     * into it that nothing carries yet.
     *
     * @param session The session.
     * @param container The container, e.g. {@code !name@domain}.
     * @throws SocialboxException With FORBIDDEN if the session may not upload into the container, or LIMIT_EXCEEDED if
     *                            the session's domain holds too many unattached uploads into it.
     */
    private static void requireFewUnattached(SessionRow session, String container)
    {
        if(container != null && ContainerRefs.isCounted(container) &&
                ContainerRefs.countUnattached(container, session.getAddress(), session.getUuid()) >= SealedRecord.MAX_FILES)
        {
            throw SocialboxException.limit(StandardError.LIMIT_EXCEEDED, ERROR_UNATTACHED, SealedRecord.MAX_FILES);
        }
    }

    /**
     * Records a stored chunk.
     *
     * @param fileUuid The file.
     * @param index The chunk index.
     * @return True if the chunk was new.
     */
    public static boolean addChunk(UUID fileUuid, long index)
    {
        long now = System.currentTimeMillis();
        long expires = now + Configuration.getLimitsConfiguration().get(ServerLimit.FILES_UPLOAD_LIFETIME);
        boolean added = CHUNKS.putIfAbsent(fileUuid.toString(), Long.toString(index), Boolean.TRUE, expires);
        Long active = ACTIVITY.get(fileUuid.toString(), "");
        if(added && (active == null || now - active > 60_000))
        {
            ACTIVITY.put(fileUuid.toString(), "", now, expires);
        }

        return added;
    }

    /**
     * Returns how many chunks of a file are stored.
     *
     * @param fileUuid The file.
     * @return The number of stored chunks.
     */
    public static long countChunks(UUID fileUuid)
    {
        return CHUNKS.count(fileUuid.toString());
    }

    /**
     * Returns the lowest missing chunks of an upload.
     *
     * @param file The file.
     * @param limit The most indexes to return.
     * @return The missing indexes, lowest first.
     */
    public static List<Long> getMissingChunks(FileInfo file, int limit)
    {
        List<Long> stored = CHUNKS.list(file.fileUuid().toString()).keySet().stream().map(Long::parseLong).sorted().toList();
        List<Long> missing = new ArrayList<>();
        int next = 0;
        for(long index = 0; index < file.chunkCount() && missing.size() < limit; index++)
        {
            if(next < stored.size() && stored.get(next) == index)
            {
                next++;
                continue;
            }

            missing.add(index);
        }

        return missing;
    }

    /**
     * Completes an upload once every chunk is stored. The file becomes immutable.
     *
     * @param file The file.
     * @return The completed file.
     * @throws SocialboxException With FILE_NOT_COMPLETE if chunks are missing.
     */
    public static FileInfo complete(FileInfo file)
    {
        if(file.status() == FileStatus.COMPLETE)
        {
            return file;
        }

        if(countChunks(file.fileUuid()) != file.chunkCount())
        {
            throw new SocialboxException(StandardError.FILE_NOT_COMPLETE, "Chunks are missing");
        }

        DatabaseConnection.transaction(() ->
        {
            int updated = DatabaseConnection.update("UPDATE files SET status=?, completed=?, expires=0 WHERE file_uuid=? AND status=?",
                    FileStatus.COMPLETE.getName(), System.currentTimeMillis(), file.fileUuid(), FileStatus.UPLOADING.getName());
            if(updated > 0)
            {
                DatabaseConnection.update("""
                        UPDATE account_state s
                        JOIN files f ON f.owner_account_uuid=s.account_uuid
                        SET s.files_pending=GREATEST(0, s.files_pending-1)
                        WHERE f.file_uuid=?
                        """, file.fileUuid());
            }
        });

        return get(file.fileUuid());
    }

    /**
     * Returns a file that is not deleted.
     *
     * @param fileUuid The file.
     * @return The file, or null if unknown or deleted.
     */
    public static FileInfo get(UUID fileUuid)
    {
        FileInfo file = DatabaseConnection.queryOne("SELECT * FROM files WHERE file_uuid=?", FileManager::mapFile, fileUuid);
        return file == null || file.status() == FileStatus.DELETED ? null : file;
    }

    /**
     * Returns a file the session owns.
     *
     * @param session The session.
     * @param fileUuid The file.
     * @return The file.
     * @throws SocialboxException With NOT_FOUND if unknown or not the session's.
     */
    public static FileInfo requireOwned(SessionRow session, UUID fileUuid)
    {
        FileInfo file = get(fileUuid);
        if(file == null || !isOwner(session, file))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
        }

        return file;
    }

    /**
     * Returns a complete file the session may read.
     *
     * @param session The session.
     * @param fileUuid The file.
     * @param proof The container proof, null if none.
     * @return The file.
     * @throws SocialboxException With NOT_FOUND if unknown, unfinished or not readable by the session (the same
     *                            answer for each, so nobody learns whether a file exists).
     */
    public static FileInfo requireReadable(SessionRow session, UUID fileUuid, byte[] proof)
    {
        FileInfo file = get(fileUuid);
        if(file == null || file.status() != FileStatus.COMPLETE)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
        }

        if(canRead(session, file))
        {
            return file;
        }

        FileContainerProviderInterface provider = isAttached(file) ? getProvider(file.container()) : null;
        if(provider == null || !provider.canRead(session, file, proof))
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
        }

        long now = System.currentTimeMillis();
        remember(ACCESS, file.fileUuid(), session.getUuid(), now + Configuration.getFilesConfiguration().accessCacheTtl(), now);
        remember(OPENED, file.fileUuid(), session.getUuid(), now + OPENED_AGE, now);
        return file;
    }

    /**
     * Returns whether a session owns a file, which it does as a session of the local account that uploaded it, or of
     * the remote peer that uploaded it into a container.
     *
     * @param session The session.
     * @param file The file.
     * @return True if the owner.
     */
    public static boolean isOwner(SessionRow session, FileInfo file)
    {
        if(file.owner() == null)
        {
            return DatabaseConnection.count("SELECT COUNT(*) FROM files WHERE file_uuid=? AND owner_session=?", file.fileUuid(), session.getUuid()) > 0;
        }

        if(session.getAddress() == null || session.isHost() || !session.getAddress().equals(file.owner()))
        {
            return false;
        }

        return ServerIdentity.isLocal(file.owner()) || PeerResolver.givenToCurrent(file.owner(), file.created());
    }

    /**
     * Decides whether a session may read a file. The owner, a grantee, or whoever the container's provider allows may
     * read it.
     * Positive decisions are cached briefly.
     *
     * @param session The session.
     * @param file The file.
     * @return True if allowed.
     */
    public static boolean canRead(SessionRow session, FileInfo file)
    {
        if(isOwner(session, file))
        {
            return true;
        }

        long now = System.currentTimeMillis();
        Map<UUID, Long> decisions = ACCESS.getIfPresent(file.fileUuid());
        Long cached = decisions == null ? null : decisions.get(session.getUuid());
        if(cached != null && cached > now)
        {
            return true;
        }

        boolean allowed = false;
        long deadline = Long.MAX_VALUE;
        if(session.getAddress() != null && !session.isHost())
        {
            long since = PeerResolver.genesisTime(session.getAddress()) - ProtocolConstant.MAX_CLOCK_SKEW.getValue();
            long until = DatabaseConnection.count("""
                    SELECT IFNULL(MAX(IF(expires=0, ?, expires)), 0)
                    FROM file_grants
                    WHERE file_uuid=? AND grantee_address=? AND (expires=0 OR expires>?) AND created>=?
                    """, Long.MAX_VALUE, file.fileUuid(), session.getAddress(), now, since);
            allowed = until > now;
            deadline = allowed ? until : Long.MAX_VALUE;
        }

        if(!allowed && isAttached(file))
        {
            FileContainerProviderInterface provider = getProvider(file.container());
            allowed = provider != null && provider.canContinue(session, file);
        }

        if(allowed)
        {
            remember(ACCESS, file.fileUuid(), session.getUuid(), Math.min(deadline, now + Configuration.getFilesConfiguration().accessCacheTtl()), now);
        }

        return allowed;
    }

    /**
     * Remembers that a session may read a file until a deadline. The cache is limited to 256 sessions per file, and
     * expired entries are removed when the limit is reached.
     *
     * @param cache The cache.
     * @param fileUuid The file.
     * @param sessionUuid The session.
     * @param deadline The time until which the session may read the file.
     * @param now The current time.
     */
    private static void remember(Cache<UUID, Map<UUID, Long>> cache, UUID fileUuid, UUID sessionUuid, long deadline, long now)
    {
        Map<UUID, Long> sessions = cache.get(fileUuid, key -> new ConcurrentHashMap<>());
        sessions.put(sessionUuid, deadline);
        if(sessions.size() > 256)
        {
            sessions.values().removeIf(until -> until <= now);
        }
    }

    /**
     * Returns whether a file is attached to a container, and thus its provider may decide who reads it. A file is
     * attached if it has a container, and either the container is not counted or the file is referenced by the container.
     *
     * @param file The file.
     * @return True if attached.
     */
    private static boolean isAttached(FileInfo file)
    {
        return file.container() != null && (!ContainerRefs.isCounted(file.container()) || ContainerRefs.isReferenced(file.container(), file.fileUuid()));
    }

    /**
     * Lists a local account's own files, newest first.
     *
     * @param accountUuid The account.
     * @param page The page number, from 1.
     * @param size The page size.
     * @return The page.
     */
    public static Page<FileInfo> list(UUID accountUuid, String container, int page, int size)
    {
        return DatabaseConnection.queryPage("""
                SELECT *
                FROM files
                WHERE owner_account_uuid=? AND container<=>? AND status<>?
                ORDER BY created DESC, file_uuid
                """, FileManager::mapFile, page, size, accountUuid, container, FileStatus.DELETED.getName());
    }

    /**
     * What uploaders without a local account hold in a container, counted per domain or per anonymous session.
     *
     * @param pending The unfinished uploads.
     * @param pendingBytes Their bytes.
     * @param bytes The bytes of every upload, unfinished ones included.
     */
    private record GroupUploads(long pending, long pendingBytes, long bytes)
    {
    }

    /**
     * Returns what a domain's accounts, or an anonymous session, hold in a container.
     *
     * @param container The container.
     * @param session The uploading session.
     * @param domain The uploader's domain, null for an anonymous session.
     * @return The uploads.
     */
    private static GroupUploads getGroupUploads(String container, UUID session, String domain)
    {
        return DatabaseConnection.queryOne("""
                SELECT COUNT(IF(status=?, 1, NULL)) AS pending, COALESCE(SUM(IF(status=?, sealed_size, 0)), 0) AS pending_bytes,
                    COALESCE(SUM(sealed_size), 0) AS bytes
                FROM files
                WHERE container=? AND status<>? AND owner_account_uuid IS NULL
                    AND ((? IS NULL AND owner_session=?) OR SUBSTRING_INDEX(owner_address, '@', -1)=?)
                """, resultSet ->
                new GroupUploads(resultSet.getLong("pending"), resultSet.getLong("pending_bytes"), resultSet.getLong("bytes")), FileStatus.UPLOADING.getName(),
                FileStatus.UPLOADING.getName(), container, FileStatus.DELETED.getName(), domain, session, domain);
    }

    /**
     * Deletes a file. It is gone for everyone at once (its tickets and access decisions are dropped), its quota is
     * released, and its chunks are removed from disk by the next maintenance pass.
     *
     * @param file The file.
     * @return True if this call deleted it, false if it was already gone.
     */
    public static boolean delete(FileInfo file)
    {
        String[] ownerAccount = new String[1];
        boolean deleted = ContainerRefs.locked(file.container(), () ->
        {
            String[] row = DatabaseConnection.queryOne("SELECT status, owner_account_uuid FROM files WHERE file_uuid=? FOR UPDATE",
                    resultSet -> new String[]{resultSet.getString("status"), resultSet.getString("owner_account_uuid")}, file.fileUuid());
            String status = row == null ? null : row[0];
            ownerAccount[0] = row == null ? null : row[1];
            int updated = status == null || status.equals(FileStatus.DELETED.getName()) ? 0 :
                    DatabaseConnection.update("UPDATE files SET status=? WHERE file_uuid=?", FileStatus.DELETED.getName(), file.fileUuid());
            if(updated > 0)
            {
                int released = DatabaseConnection.update("""
                        UPDATE account_state s
                        JOIN files f ON f.owner_account_uuid=s.account_uuid
                        SET s.files=GREATEST(0, s.files-1), s.files_bytes=GREATEST(0, s.files_bytes-?), s.files_pending=GREATEST(0, s.files_pending-?)
                        WHERE f.file_uuid=?
                        """, file.sealedSize(), FileStatus.UPLOADING.getName().equals(status) ? 1 : 0, file.fileUuid());
                FileContainerProviderInterface provider = file.container() == null ? null : getProvider(file.container());
                if(released == 0 && provider != null)
                {
                    provider.release(file.container(), file.sealedSize());
                }
            }

            DatabaseConnection.update("DELETE FROM file_grants WHERE file_uuid=?", file.fileUuid());
            return updated > 0;
        });

        forgetAccess(file.fileUuid());
        if(deleted && ownerAccount[0] != null)
        {
            EventJournal.publish(UUID.fromString(ownerAccount[0]), EventType.FILES_CHANGED, List.of(new FileChange(file.fileUuid(), FileStatus.DELETED)));
        }

        return deleted;
    }

    /**
     * Deletes an account's orphaned files. These are unfinished uploads that stored no chunk for {@link #ORPHAN_AGE},
     * and its uploads into spaces' containers that nothing carried for as long. Its own files and its uploads into
     * direct chats are its to delete.
     *
     * @param accountUuid The account.
     * @return The bytes and files freed.
     */
    public static long[] releaseOrphans(UUID accountUuid)
    {
        long cutoff = System.currentTimeMillis() - ORPHAN_AGE;
        List<FileInfo> orphans = new ArrayList<>();
        for(FileInfo upload : DatabaseConnection.query("""
                SELECT *
                FROM files
                WHERE owner_account_uuid=? AND status=? AND created<?
                ORDER BY created LIMIT 1000
                """, FileManager::mapFile, accountUuid, FileStatus.UPLOADING.getName(), cutoff))
        {
            Long active = ACTIVITY.get(upload.fileUuid().toString(), "");
            if(active == null || active < cutoff)
            {
                orphans.add(upload);
            }
        }

        for(UUID fileUuid : ContainerRefs.unreferenced(accountUuid, cutoff))
        {
            FileInfo file = get(fileUuid);
            if(file != null)
            {
                orphans.add(file);
            }
        }

        long bytes = 0;
        long files = 0;
        for(FileInfo orphan : orphans)
        {
            if(get(orphan.fileUuid()) == null)
            {
                continue;
            }

            delete(orphan);
            DataTransfers.revoke(FileStorage.TARGET, orphan.fileUuid().toString());
            bytes += orphan.sealedSize();
            files++;
        }

        return new long[]{bytes, files};
    }

    /**
     * Determines whether the current file state can accommodate one additional sealed file without exceeding the configured pending upload, file count, and byte limits.
     *
     * @param state the current file state containing pending upload, file count, and byte totals
     * @param sealedSize the size in bytes of the sealed file to add
     * @param limits the configured server limits to check against
     * @return true if adding the file stays within all configured limits; false otherwise
     */
    private static boolean fits(FilesState state, long sealedSize, LimitsConfiguration limits)
    {
        return state.pending() + 1 <= limits.get(ServerLimit.FILES_MAX_PENDING_UPLOADS) && state.files() + 1 <= limits.get(ServerLimit.FILES_MAX_FILES) &&
                state.bytes() + sealedSize <= limits.get(ServerLimit.FILES_MAX_BYTES);
    }

    /**
     * Marks unfinished uploads past their lifetime as deleted.
     *
     * @return The expired uploads.
     */
    public static List<FileInfo> getExpiredUploads()
    {
        return DatabaseConnection.query("SELECT * FROM files WHERE status=? AND expires<? LIMIT 1000", FileManager::mapFile, FileStatus.UPLOADING.getName(),
                System.currentTimeMillis());
    }

    /**
     * Returns deleted files whose chunks still have to be removed.
     *
     * @param limit The most files.
     * @return The file identifiers.
     */
    public static List<UUID> getDeleted(int limit)
    {
        return DatabaseConnection.query("SELECT file_uuid FROM files WHERE status=? LIMIT ?", resultSet -> UUID.fromString(resultSet.getString("file_uuid")),
                FileStatus.DELETED.getName(), limit);
    }

    /**
     * Forgets a deleted file once its chunks are removed.
     *
     * @param fileUuid The file.
     */
    public static void purge(UUID fileUuid)
    {
        DatabaseConnection.update("DELETE FROM files WHERE file_uuid=? AND status=?", fileUuid, FileStatus.DELETED.getName());
    }

    /**
     * Grants peers access to download a file. Granting again updates the expiry.
     *
     * @param file The file.
     * @param grantees The peers.
     * @param expires When the grants end (ms), 0 for never.
     * @throws SocialboxException With LIMIT_EXCEEDED if the file would have more than {@code files_max_grants}.
     */
    public static void grant(FileInfo file, Collection<PeerAddress> grantees, long expires)
    {
        long now = System.currentTimeMillis();
        // The file's lock keeps parallel grants from passing the limit together
        DatabaseConnection.withRowLock(DatabaseTable.FILES, "file_uuid", file.fileUuid().toString(), () ->
        {
            for(PeerAddress grantee : grantees)
            {
                DatabaseConnection.update("""
                        INSERT INTO file_grants (file_uuid, grantee_address, created, expires)
                        VALUES (?, ?, ?, ?)
                        ON DUPLICATE KEY UPDATE created=VALUES(created), expires=VALUES(expires)
                        """, file.fileUuid(), grantee, now, expires);
            }

            if(DatabaseConnection.count("SELECT COUNT(*) FROM file_grants WHERE file_uuid=?", file.fileUuid()) >
                    Configuration.getLimitsConfiguration().get(ServerLimit.FILES_MAX_GRANTS))
            {
                throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "A file may be granted to at most files_max_grants peers");
            }

            return null;
        });
    }

    /**
     * Revokes peers' access to a file. Their transfers stop at the next chunk.
     *
     * @param file The file.
     * @param grantees The peers.
     */
    public static void revoke(FileInfo file, Collection<PeerAddress> grantees)
    {
        if(grantees.isEmpty())
        {
            return;
        }

        DatabaseConnection.update("DELETE FROM file_grants WHERE file_uuid=? AND grantee_address IN (?)", file.fileUuid(), grantees);
        forgetAccess(file.fileUuid());
    }

    /**
     * Lists the peers a file is granted to.
     *
     * @param file The file.
     * @return The grants.
     */
    public static List<FileGrant> getGrants(FileInfo file)
    {
        return DatabaseConnection.query("SELECT * FROM file_grants WHERE file_uuid=? ORDER BY created", resultSet ->
                new FileGrant(PeerAddress.parse(resultSet.getString("grantee_address")), resultSet.getLong("created"), resultSet.getLong("expires")),
                file.fileUuid());
    }

    /**
     * Returns whether a session opened a container file through {@link #requireReadable} within the last hour of use.
     *
     * @param session The session.
     * @param file The file.
     * @return True if opened.
     */
    public static boolean wasOpened(SessionRow session, FileInfo file)
    {
        long now = System.currentTimeMillis();
        Map<UUID, Long> sessions = OPENED.getIfPresent(file.fileUuid());
        Long until = sessions == null ? null : sessions.get(session.getUuid());
        if(until == null || until <= now)
        {
            return false;
        }

        sessions.put(session.getUuid(), now + OPENED_AGE);
        return true;
    }

    /**
     * Drops the cached access decisions of a file.
     *
     * @param fileUuid The file.
     */
    public static void forgetAccess(UUID fileUuid)
    {
        ACCESS.invalidate(fileUuid);
        OPENED.invalidate(fileUuid);
    }

    /**
     * Returns the counters of an account.
     *
     * @param accountUuid The account.
     * @return The counters.
     */
    private static FilesState getState(UUID accountUuid)
    {
        FilesState state = DatabaseConnection.queryOne("SELECT files, files_bytes, files_pending FROM account_state WHERE account_uuid=?", resultSet ->
                new FilesState(resultSet.getLong("files"), resultSet.getLong("files_bytes"), resultSet.getLong("files_pending")), accountUuid);
        return state == null ? new FilesState(0, 0, 0) : state;
    }

    /**
     * Maps a row of {@code files}.
     *
     * @param resultSet The row.
     * @return The file.
     * @throws SQLException If a column cannot be read.
     */
    private static FileInfo mapFile(ResultSet resultSet) throws SQLException
    {
        String owner = resultSet.getString("owner_address");
        return new FileInfo(UUID.fromString(resultSet.getString("file_uuid")), owner == null ? null : PeerAddress.parse(owner),
                resultSet.getString("container"), resultSet.getInt("chunk_size"), resultSet.getLong("chunk_count"), resultSet.getInt("final_size"),
                resultSet.getLong("sealed_size"), NamedEnumInterface.fromName(FileStatus.class, resultSet.getString("status")), resultSet.getLong("created"),
                resultSet.getLong("completed"), null);
    }

    /**
     * The per-account file counters.
     *
     * @param files The number of files.
     * @param bytes Their sealed bytes.
     * @param pending The unfinished uploads.
     */
    private record FilesState(long files, long bytes, long pending)
    {
    }
}
