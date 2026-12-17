package net.nosial.socialbox.server.classes.managers;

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
import net.nosial.socialbox.server.classes.Configuration;
import net.nosial.socialbox.server.classes.ContainerName;
import net.nosial.socialbox.server.classes.ContainerRefs;
import net.nosial.socialbox.server.classes.DataTransfers;
import net.nosial.socialbox.server.classes.DatabaseConnection;
import net.nosial.socialbox.server.classes.FileStorage;
import net.nosial.socialbox.server.classes.configuration.LimitsConfiguration;
import net.nosial.socialbox.server.classes.stores.StoreMap;
import net.nosial.socialbox.server.classes.stores.TransientStore;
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
    private static final String ERROR_CONTAINER = "Uploads to this container are not allowed";

    private static final Map<ContainerType, FileContainerProviderInterface> PROVIDERS = new ConcurrentHashMap<>();
    // Each positive decision holds until a deadline, the end of the grant it rests on, so an expiring grant ends on time
    private static final Cache<String, Long> ACCESS = Caffeine.newBuilder()
            .maximumSize(200_000)
            .expireAfterWrite(Duration.ofMillis(Math.max(1, Configuration.getFilesConfiguration().accessCacheTtl())))
            .build();
    private static final Cache<String, Boolean> OPENED = Caffeine.newBuilder()
            .maximumSize(200_000)
            .expireAfterAccess(Duration.ofHours(1))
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
     * @param chunkSize The chunk size, this server's {@code files_chunk_size}.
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
            throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "The file is larger than files_max_file_size");
        }

        long sealedSize = FileCryptography.sealedFileSize(chunkCount, chunkSize, finalSize);
        if(existingUuid != null && DatabaseConnection.count("SELECT COUNT(*) FROM files WHERE file_uuid=?", existingUuid.toString()) > 0)
        {
            throw new SocialboxException(StandardError.CONFLICT, "This server holds a file with that uuid");
        }

        UUID fileUuid = existingUuid == null ? Uuids.generate() : existingUuid;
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
                long[] pending = DatabaseConnection.queryOne("SELECT COUNT(*), COALESCE(SUM(sealed_size), 0) FROM files WHERE container=? AND status=? AND " +
                                "owner_account_uuid IS NULL AND " + (domain == null ? "owner_session=?" : "SUBSTRING_INDEX(owner_address, '@', -1)=?"),
                        resultSet -> new long[]{resultSet.getLong(1), resultSet.getLong(2)}, container, FileStatus.UPLOADING.getName(),
                        domain == null ? session.getUuid().toString() : domain);
                long held = DatabaseConnection.count("SELECT COALESCE(SUM(sealed_size), 0) FROM files WHERE container=? AND status<>? AND owner_account_uuid IS NULL AND " +
                                (domain == null ? "owner_session=?" : "SUBSTRING_INDEX(owner_address, '@', -1)=?"), container, FileStatus.DELETED.getName(),
                        domain == null ? session.getUuid().toString() : domain);
                if(held + sealedSize > limits.get(ServerLimit.FILES_MAX_CONTAINER_SHARE))
                {
                    throw SocialboxException.limit(StandardError.QUOTA_EXCEEDED, ERROR_SHARE, limits.get(ServerLimit.FILES_MAX_CONTAINER_SHARE));
                }

                if(pending != null && (pending[0] + 1 > limits.get(ServerLimit.FILES_MAX_PENDING_UPLOADS) ||
                        pending[1] + sealedSize > maxFileSize))
                {
                    throw new SocialboxException(StandardError.LIMIT_EXCEEDED, ERROR_PENDING, Map.of("limit", limits.get(ServerLimit.FILES_MAX_PENDING_UPLOADS)));
                }

                if(!reserving.reserve(container, sealedSize))
                {
                    throw new SocialboxException(StandardError.QUOTA_EXCEEDED, ERROR_QUOTA);
                }

                DatabaseConnection.update("INSERT INTO files (file_uuid, owner_address, owner_session, owner_account_uuid, container, chunk_size, chunk_count, " +
                                "final_size, sealed_size, status, created, expires) VALUES (?, ?, ?, NULL, ?, ?, ?, ?, ?, ?, ?, ?)", fileUuid.toString(),
                        session.getAddress() == null ? null : session.getAddress().toString(), session.getAddress() == null ? session.getUuid().toString() :
                                null, container, chunkSize, chunkCount, finalSize, sealedSize, FileStatus.UPLOADING.getName(), now, expires);
            });
            return get(fileUuid);
        }

        FilesState before = getState(accountUuid);
        if(!fits(before, sealedSize, limits))
        {
            releaseOrphans(accountUuid);
            DatabaseConnection.update("UPDATE account_state SET files_pending=(SELECT COUNT(*) FROM files WHERE owner_account_uuid=? AND status=?) " +
                    "WHERE account_uuid=?", accountUuid.toString(), FileStatus.UPLOADING.getName(), accountUuid.toString());
        }

        DatabaseConnection.withPeerLock(accountUuid, () ->
        {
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

            DatabaseConnection.update("INSERT INTO files (file_uuid, owner_address, owner_account_uuid, container, chunk_size, chunk_count, final_size, " +
                            "sealed_size, status, created, expires) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", fileUuid.toString(), session.getAddress().toString(),
                    accountUuid.toString(), container, chunkSize, chunkCount, finalSize, sealedSize, FileStatus.UPLOADING.getName(), now, expires);
            DatabaseConnection.update("INSERT INTO account_state (account_uuid, files, files_bytes, files_pending) VALUES (?, 1, ?, 1) ON DUPLICATE KEY UPDATE " +
                    "files=files+1, files_bytes=files_bytes+VALUES(files_bytes), files_pending=files_pending+1", accountUuid.toString(), sealedSize);
            return null;
        });

        return get(fileUuid);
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
                    FileStatus.COMPLETE.getName(), System.currentTimeMillis(), file.fileUuid().toString(), FileStatus.UPLOADING.getName());
            if(updated > 0)
            {
                DatabaseConnection.update("UPDATE account_state s JOIN files f ON f.owner_account_uuid=s.account_uuid SET s.files_pending=GREATEST(0, s.files_pending-1) " +
                        "WHERE f.file_uuid=?", file.fileUuid().toString());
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
        FileInfo file = DatabaseConnection.queryOne("SELECT * FROM files WHERE file_uuid=?", FileManager::mapFile, fileUuid.toString());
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
        boolean allowed = file != null && file.status() == FileStatus.COMPLETE && (file.published() || canRead(session, file) || (file.container() != null &&
                getProvider(file.container()) != null && getProvider(file.container()).canRead(session, file, proof)));
        if(allowed && file.container() != null)
        {
            ACCESS.put(session.getUuid() + "/" + file.fileUuid(), Long.MAX_VALUE);
            OPENED.put(session.getUuid() + "/" + file.fileUuid(), true);
        }

        if(!allowed)
        {
            throw new SocialboxException(StandardError.NOT_FOUND, ERROR_NOT_FOUND);
        }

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
            return DatabaseConnection.count("SELECT COUNT(*) FROM files WHERE file_uuid=? AND owner_session=?", file.fileUuid().toString(), session.getUuid().toString()) > 0;
        }

        return session.getAddress() != null && !session.isHost() && session.getAddress().equals(file.owner());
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
        if(file.published() || isOwner(session, file))
        {
            return true;
        }

        String key = session.getUuid() + "/" + file.fileUuid();
        long now = System.currentTimeMillis();
        Long cached = ACCESS.getIfPresent(key);
        if(cached != null && cached > now)
        {
            return true;
        }

        boolean allowed = false;
        long deadline = Long.MAX_VALUE;
        if(session.getAddress() != null && !session.isHost())
        {
            long until = DatabaseConnection.count("SELECT IFNULL(MAX(IF(expires=0, ?, expires)), 0) FROM file_grants WHERE file_uuid=? AND grantee_address=? AND " +
                    "(expires=0 OR expires>?)", Long.MAX_VALUE, file.fileUuid().toString(), session.getAddress().toString(), now);
            allowed = until > now;
            deadline = allowed ? until : Long.MAX_VALUE;
        }

        if(!allowed && file.container() != null)
        {
            FileContainerProviderInterface provider = getProvider(file.container());
            allowed = provider != null && provider.canContinue(session, file);
        }

        if(allowed)
        {
            ACCESS.put(key, deadline);
        }

        return allowed;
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
        List<FileInfo> rows = DatabaseConnection.query("SELECT * FROM files WHERE owner_account_uuid=? AND container " +
                        (container == null ? "IS NULL" : "=?") + " AND status<>? ORDER BY created DESC, file_uuid LIMIT ? OFFSET ?", FileManager::mapFile,
                container == null ? new Object[]{accountUuid.toString(), FileStatus.DELETED.getName(), size + 1, (long) (page - 1) * size} :
                        new Object[]{accountUuid.toString(), container, FileStatus.DELETED.getName(), size + 1, (long) (page - 1) * size});
        return Page.of(rows, page, size);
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
        boolean[] deleted = new boolean[1];
        DatabaseConnection.transaction(() ->
        {
            String status = DatabaseConnection.queryOne("SELECT status FROM files WHERE file_uuid=? FOR UPDATE", resultSet -> resultSet.getString("status"),
                    file.fileUuid().toString());
            int updated = status == null || status.equals(FileStatus.DELETED.getName()) ? 0 :
                    DatabaseConnection.update("UPDATE files SET status=? WHERE file_uuid=?", FileStatus.DELETED.getName(), file.fileUuid().toString());
            if(updated > 0)
            {
                int released = DatabaseConnection.update("UPDATE account_state s JOIN files f ON f.owner_account_uuid=s.account_uuid SET " +
                                "s.files=GREATEST(0, s.files-1), s.files_bytes=GREATEST(0, s.files_bytes-?), s.files_pending=GREATEST(0, s.files_pending-?) " +
                                "WHERE f.file_uuid=?",
                        file.sealedSize(), FileStatus.UPLOADING.getName().equals(status) ? 1 : 0, file.fileUuid().toString());
                FileContainerProviderInterface provider = file.container() == null ? null : getProvider(file.container());
                if(released == 0 && provider != null)
                {
                    provider.release(file.container(), file.sealedSize());
                }
            }

            DatabaseConnection.update("DELETE FROM file_grants WHERE file_uuid=?", file.fileUuid().toString());
            PictureManager.forgetFile(file.fileUuid());
            deleted[0] = updated > 0;
        });

        forgetAccess(file.fileUuid());
        return deleted[0];
    }

    /**
     * Publishes or unpublishes a complete file. A published file may be read by anyone.
     *
     * @param fileUuid The file.
     * @param published Whether it is published.
     */
    public static void setPublished(UUID fileUuid, boolean published)
    {
        DatabaseConnection.update("UPDATE files SET published=? WHERE file_uuid=?", published, fileUuid.toString());
        DatabaseConnection.afterCommit(() -> forgetAccess(fileUuid));
    }

    /**
     * Marks the one file of a private space's container that Auto Cleanup must keep (the space's picture), and unmarks
     * every other file of the container.
     *
     * @param container The private space's address.
     * @param fileUuid The file to keep, null to keep none.
     * @return False if the file is not a complete file of the container.
     */
    public static boolean setKept(String container, UUID fileUuid)
    {
        if(fileUuid != null && DatabaseConnection.count("SELECT COUNT(*) FROM files WHERE file_uuid=? AND container=? AND status=?",
                fileUuid.toString(), container, FileStatus.COMPLETE.getName()) == 0)
        {
            return false;
        }

        DatabaseConnection.transaction(() ->
        {
            DatabaseConnection.update("UPDATE files SET keep=0 WHERE container=? AND keep=1", container);
            if(fileUuid != null)
            {
                DatabaseConnection.update("UPDATE files SET keep=1 WHERE file_uuid=?", fileUuid.toString());
            }
        });

        return true;
    }

    /**
     * Records a complete file the server itself stores for an owner that has no account and uploads nothing over RPC.
     * That owner is the host ({@code host@domain}), whose picture comes from the configuration. No session owns it, so
     * no call can change or delete it; the server stores its chunks itself.
     *
     * @param owner The owner's address.
     * @param chunkSize The chunk size.
     * @param chunkCount The chunk count.
     * @param finalSize The sealed size of the last chunk.
     * @return The new file, still uploading until {@link #completeHosted(UUID)}.
     */
    public static FileInfo createHosted(PeerAddress owner, int chunkSize, long chunkCount, int finalSize)
    {
        UUID fileUuid = Uuids.generate();
        long sealedSize = FileCryptography.sealedFileSize(chunkCount, chunkSize, finalSize);
        DatabaseConnection.update("INSERT INTO files (file_uuid, owner_address, owner_session, owner_account_uuid, container, chunk_size, chunk_count, " +
                        "final_size, sealed_size, status, created, expires) VALUES (?, ?, NULL, NULL, NULL, ?, ?, ?, ?, ?, ?, ?)", fileUuid.toString(),
                owner.toString(), chunkSize, chunkCount, finalSize, sealedSize, FileStatus.UPLOADING.getName(), System.currentTimeMillis(),
                System.currentTimeMillis() + Configuration.getLimitsConfiguration().get(ServerLimit.FILES_UPLOAD_LIFETIME));
        return get(fileUuid);
    }

    /**
     * Completes a file the server stored itself.
     *
     * @param fileUuid The file.
     * @return The completed file.
     */
    public static FileInfo completeHosted(UUID fileUuid)
    {
        DatabaseConnection.update("UPDATE files SET status=?, completed=?, expires=0 WHERE file_uuid=? AND status=?", FileStatus.COMPLETE.getName(),
                System.currentTimeMillis(), fileUuid.toString(), FileStatus.UPLOADING.getName());
        return get(fileUuid);
    }

    /**
     * Deletes an account's orphaned files. These are unfinished uploads that stored no chunk for {@link #ORPHAN_AGE},
     * and its uploads into public spaces' containers that nothing referenced for as long. Its own files and its uploads
     * into private spaces and direct chats are its to delete.
     *
     * @param accountUuid The account.
     * @return The bytes and files freed.
     */
    public static long[] releaseOrphans(UUID accountUuid)
    {
        long cutoff = System.currentTimeMillis() - ORPHAN_AGE;
        List<FileInfo> orphans = new ArrayList<>();
        for(FileInfo upload : DatabaseConnection.query("SELECT * FROM files WHERE owner_account_uuid=? AND status=? AND created<? ORDER BY created " +
                "LIMIT 1000", FileManager::mapFile, accountUuid.toString(), FileStatus.UPLOADING.getName(), cutoff))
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
        return DatabaseConnection.query("SELECT * FROM files WHERE status=? AND expires<? LIMIT 1000", FileManager::mapFile,
                FileStatus.UPLOADING.getName(), System.currentTimeMillis());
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
        DatabaseConnection.update("DELETE FROM files WHERE file_uuid=? AND status=?", fileUuid.toString(), FileStatus.DELETED.getName());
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
        DatabaseConnection.transaction(() ->
        {
            for(PeerAddress grantee : grantees)
            {
                DatabaseConnection.update("INSERT INTO file_grants (file_uuid, grantee_address, created, expires) VALUES (?, ?, ?, ?) " +
                        "ON DUPLICATE KEY UPDATE expires=VALUES(expires)", file.fileUuid().toString(), grantee.toString(), now, expires);
            }

            if(DatabaseConnection.count("SELECT COUNT(*) FROM file_grants WHERE file_uuid=?", file.fileUuid().toString()) >
                    Configuration.getLimitsConfiguration().get(ServerLimit.FILES_MAX_GRANTS))
            {
                throw new SocialboxException(StandardError.LIMIT_EXCEEDED, "A file may be granted to at most files_max_grants peers");
            }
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

        List<Object> parameters = new ArrayList<>();
        parameters.add(file.fileUuid().toString());
        grantees.forEach(grantee -> parameters.add(grantee.toString()));
        DatabaseConnection.update("DELETE FROM file_grants WHERE file_uuid=? AND grantee_address IN (" + DatabaseConnection.placeholders(grantees.size()) + ")",
                parameters.toArray());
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
                file.fileUuid().toString());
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
        return OPENED.getIfPresent(session.getUuid() + "/" + file.fileUuid()) != null;
    }

    /**
     * Drops the cached access decisions of a file.
     *
     * @param fileUuid The file.
     */
    public static void forgetAccess(UUID fileUuid)
    {
        String suffix = "/" + fileUuid;
        ACCESS.asMap().keySet().removeIf(key -> key.endsWith(suffix));
        OPENED.asMap().keySet().removeIf(key -> key.endsWith(suffix));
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
                new FilesState(resultSet.getLong("files"), resultSet.getLong("files_bytes"), resultSet.getLong("files_pending")), accountUuid.toString());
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
                resultSet.getLong("completed"), resultSet.getBoolean("published"), null);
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
