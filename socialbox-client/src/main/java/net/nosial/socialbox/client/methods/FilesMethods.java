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

package net.nosial.socialbox.client.methods;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.HexFormat;
import java.io.InputStream;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.files.SocialboxFileFormat;
import net.nosial.socialbox.files.Blobs;
import net.nosial.socialbox.interfaces.FileKey;
import net.nosial.socialbox.client.classes.FileStream;
import net.nosial.socialbox.client.classes.Retries;
import net.nosial.socialbox.enums.shareables.MediaType;
import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.classes.Uuids;
import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.classes.cryptography.FileCryptography;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.client.interfaces.TransferListenerInterface;
import net.nosial.socialbox.client.transports.DataTransferClient;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.files.FileStatus;
import net.nosial.socialbox.enums.inbox.InboxMessageType;
import net.nosial.socialbox.client.objects.inbox.MailDraft;
import net.nosial.socialbox.client.objects.inbox.MailboxEntry;
import net.nosial.socialbox.client.objects.inbox.OpenedMessage;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.TransportException;
import net.nosial.socialbox.files.FileFormat;
import net.nosial.socialbox.objects.Page;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileDownload;
import net.nosial.socialbox.objects.files.FileEntry;
import net.nosial.socialbox.objects.Folder;
import net.nosial.socialbox.classes.FolderTree;
import net.nosial.socialbox.objects.files.FileGrant;
import net.nosial.socialbox.objects.files.FileInfo;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.files.FileUpload;
import net.nosial.socialbox.objects.transfer.Transfer;

import java.util.function.UnaryOperator;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongConsumer;
import java.util.function.Supplier;

public final class FilesMethods extends AbstractMethods
{
    private static final long MAX_IN_MEMORY = 64L * 1024 * 1024;
    public static final String ENTRIES = FunctionSet.FILES.collection("entries");
    public static final String FOLDERS = FunctionSet.FILES.collection("folders");
    private static final int MAX_ATTEMPTS = 5;
    private volatile DataTransferClient data;
    private static final String COPY_MIME = SocialboxFileFormat.OBJECT_PREFIX + "file-copy";
    private static final String COPY_BLOB = "file";
    private static final long KEEP_RETRY = 600_000L;
    private final Object keepLock = new Object();
    private final AtomicBoolean keeping = new AtomicBoolean();
    private volatile Path keeper;
    private volatile boolean complete;
    private volatile long keptHead = -1;
    private volatile long keptAt;

    /**
     * Creates the method group.
     *
     * @param client The client.
     */
    public FilesMethods(SocialboxClient client)
    {
        super(client);
    }

    /**
     * Starts an upload.
     *
     * @param chunkSize The chunk size, the server's {@code files_chunk_size}.
     * @param chunkCount The chunk count.
     * @param finalSize The sealed size of the last chunk.
     * @param container The container, null for the account's own files.
     * @return The upload.
     */
    public FileUpload create(int chunkSize, long chunkCount, int finalSize, String container)
    {
        return this.create(chunkSize, chunkCount, finalSize, container, null);
    }

    /**
     * Starts an upload into a container that admits callers by proof (a private board's media).
     *
     * @param chunkSize The chunk size, the server's {@code files_chunk_size}.
     * @param chunkCount The chunk count.
     * @param finalSize The sealed size of the last chunk.
     * @param container The container.
     * @param containerProof The container's proof, null if none.
     * @return The upload.
     */
    public FileUpload create(int chunkSize, long chunkCount, int finalSize, String container, byte[] containerProof)
    {
        return this.call(StandardMethod.FILES_CREATE, parameters("chunk_size", chunkSize, "chunk_count", chunkCount, "final_size", finalSize,
                "container", container, "container_proof", containerProof), FileUpload.class);
    }

    /**
     * Returns an unfinished upload's missing chunks and a fresh upload transfer.
     *
     * @param fileUuid The file.
     * @return The upload.
     */
    public FileUpload getUpload(UUID fileUuid)
    {
        return this.call(StandardMethod.FILES_GET_UPLOAD, parameters("file_uuid", fileUuid), FileUpload.class);
    }

    /**
     * Completes an upload.
     *
     * @param fileUuid The file.
     * @return The complete file.
     */
    public FileInfo complete(UUID fileUuid)
    {
        return this.call(StandardMethod.FILES_COMPLETE, parameters("file_uuid", fileUuid), FileInfo.class);
    }

    /**
     * Opens a file for reading on this client's server.
     *
     * @param fileUuid The file.
     * @return The file and a download transfer.
     */
    public FileDownload open(UUID fileUuid)
    {
        return this.open(fileUuid, null);
    }

    /**
     * Opens a file of a container that admits callers by proof (a private board's media).
     *
     * @param fileUuid The file.
     * @param containerProof The container's proof, null if none.
     * @return The file and a download transfer.
     */
    public FileDownload open(UUID fileUuid, byte[] containerProof)
    {
        return this.call(StandardMethod.FILES_OPEN, parameters("file_uuid", fileUuid, "container_proof", containerProof), FileDownload.class);
    }

    /**
     * Describes a file this session may read without opening it. A file of a public space's container comes with the
     * items that reference it.
     *
     * @param fileUuid The file.
     * @return The file.
     * @throws SocialboxException With NOT_FOUND if the file is unknown, unfinished, deleted or not readable.
     */
    public FileInfo getInfo(UUID fileUuid)
    {
        return this.call(StandardMethod.FILES_GET_INFO, parameters("file_uuid", fileUuid), FileInfo.class);
    }

    /**
     * Deletes files.
     *
     * @param fileUuids The files.
     * @return The deleted files.
     */
    public List<UUID> delete(List<UUID> fileUuids)
    {
        return this.call(StandardMethod.FILES_DELETE, parameters("file_uuids", fileUuids), new TypeReference<>() {});
    }

    /**
     * Lists the account's files as the server holds them.
     *
     * @param page The page, from 1.
     * @param limit The page size, null for the server's.
     * @return The page.
     */
    public Page<FileInfo> list(int page, Integer limit)
    {
        return this.list(null, page, limit);
    }

    /**
     * Lists this account's files uploaded into a container (a board's or chat's files), newest first; they count toward
     * the account's own quota.
     *
     * @param container The container, null for the account's own files.
     * @param page The page, from 1.
     * @param limit The page size, null for the server's.
     * @return The page.
     */
    public Page<FileInfo> list(String container, int page, Integer limit)
    {
        return this.call(StandardMethod.FILES_LIST, parameters("page", page, "limit", limit, "container", container), new TypeReference<>() {});
    }

    /**
     * Grants peers access to download a file, also those it was taken back from before.
     *
     * @param fileUuid The file.
     * @param grantees The peers.
     * @return True on success.
     */
    public boolean grant(UUID fileUuid, Collection<PeerAddress> grantees)
    {
        this.refuse(fileUuid, grantees, false);
        return this.callBoolean(StandardMethod.FILES_GRANT, parameters("file_uuid", fileUuid, "grantees", List.copyOf(grantees)));
    }

    /**
     * Revokes peers' access to a file. They are not granted it again by asking a keeper for the file ({@link #answerRequests}).
     *
     * @param fileUuid The file.
     * @param grantees The peers.
     * @return True on success.
     */
    public boolean revoke(UUID fileUuid, Collection<PeerAddress> grantees)
    {
        // Noted first, so no keeper grants it again meanwhile
        this.refuse(fileUuid, grantees, true);
        return this.callBoolean(StandardMethod.FILES_REVOKE, parameters("file_uuid", fileUuid, "grantees", List.copyOf(grantees)));
    }

    /**
     * Keeps a file's grant revocation list in the local history, so a device that sees a record can verify it against
     * the list. The server is asked for the whole list, which is checked against the pinned head and applied to the
     * local history. The history is used to check a record's signature and time, and to keep the list available offline.
     *
     * @param fileUuid The file.
     * @param peers The peers.
     * @param refused Whether the peers are refused.
     */
    private void refuse(UUID fileUuid, Collection<PeerAddress> peers, boolean refused)
    {
        PeerAddress self = this.client.getAddress();

        // The entries are at home, and another server holds none of the account's own files
        if(self == null || !self.domain().equals(this.client.getDomain()))
        {
            return;
        }

        FileEntry entry = this.getEntry(self.domain(), fileUuid);
        if(entry == null || (refused ? entry.refused().containsAll(peers) : entry.refused().stream().noneMatch(peers::contains)))
        {
            return;
        }

        this.changeEntry(entry, current ->
        {
            Set<PeerAddress> changed = new LinkedHashSet<>(current.refused());
            if(refused)
            {
                changed.addAll(peers);
            }
            else
            {
                changed.removeAll(peers);
            }

            return new FileEntry(current.reference(), current.folderUuid(), current.media(), current.trashed(), current.starred(), current.created(), current.modified(),
                    List.copyOf(changed));
        });
    }

    /**
     * Lists the peers a file is granted to.
     *
     * @param fileUuid The file.
     * @return The grants.
     */
    public List<FileGrant> listGrants(UUID fileUuid)
    {
        return List.of(this.call(StandardMethod.FILES_LIST_GRANTS, parameters("file_uuid", fileUuid), FileGrant[].class));
    }

    /**
     * Encrypts and uploads a file into the account's own files, then files it under a folder. The entry (with the key)
     * is written before the first chunk, so an interrupted upload can be finished later from any session with
     * {@link #resume(FileEntry, Path)}.
     *
     * @param source The file to upload.
     * @param name The name to file it under.
     * @param contentType The media type.
     * @param folderUuid The folder, null for the root.
     * @return The entry of the uploaded file.
     */
    public FileEntry upload(Path source, String name, String contentType, UUID folderUuid)
    {
        return this.upload(source, name, contentType, folderUuid, null);
    }

    /**
     * Encrypts and uploads a file into the account's own files like {@link #upload(Path, String, String, UUID)},
     * reporting its progress.
     *
     * @param source The file to upload.
     * @param name The name to file it under.
     * @param contentType The media type.
     * @param folderUuid The folder, null for the root.
     * @param listener Told the progress, null for none.
     * @return The entry of the uploaded file.
     */
    public FileEntry upload(Path source, String name, String contentType, UUID folderUuid, TransferListenerInterface listener)
    {
        long size;
        try
        {
            size = Files.size(source);
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }

        int chunkSize = FileCryptography.chooseChunkSize(size, mediaType(contentType));
        FileCryptography.Digest digest = FileCryptography.digest(source, chunkSize);
        FileUpload upload = this.create(chunkSize, FileCryptography.chunkCount(size, chunkSize), FileCryptography.finalChunkSealedSize(size, chunkSize), null);
        FileReference reference = new FileReference(this.client.requireAddress().toString(), upload.file().fileUuid(), FileCryptography.generateKey(), name, contentType, size, chunkSize, digest.hash());
        long now = System.currentTimeMillis();
        FileEntry entry = FileEntry.of(reference, folderUuid, now);
        this.putEntry(entry);
        this.transferChunks(reference, source, digest.last(), upload, listener);
        this.complete(reference.fileUuid());
        return entry;
    }

    /**
     * Encrypts and uploads a file into a function set's container on this client's server, such as a board's media.
     * Nothing is filed among the account's own files; the returned reference (with the key) goes into the
     * function set's content.
     *
     * @param source The file to upload.
     * @param name The file name.
     * @param contentType The media type.
     * @param container The container, e.g. {@code !technology@coffee.com}; it is the location of the file, except a
     *                  direct chat's, whose files are located at their uploader.
     * @param proof Makes the container's proof for filesCreate, null for containers that need none.
     * @return The uploaded file.
     */
    public FileReference uploadToContainer(Path source, String name, String contentType, String container, Supplier<byte[]> proof)
    {
        return this.uploadToContainer(source, name, contentType, container, proof, null);
    }

    /**
     * Encrypts and uploads a file into a function set's container like
     * {@link #uploadToContainer(Path, String, String, String, Supplier)}, reporting its progress.
     *
     * @param source The file to upload.
     * @param name The file name.
     * @param contentType The media type.
     * @param container The container.
     * @param proof Makes the container's proof for filesCreate, null for containers that need none.
     * @param listener Told the progress, null for none.
     * @return The uploaded file.
     */
    public FileReference uploadToContainer(Path source, String name, String contentType, String container, Supplier<byte[]> proof,
                                           TransferListenerInterface listener)
    {
        return this.uploadToContainer(source, name, contentType, mediaType(contentType), container, proof, listener);
    }

    /**
     * Encrypts and uploads a file into a function set's container like
     * {@link #uploadToContainer(Path, String, String, String, Supplier, TransferListenerInterface)}, as the media it will
     * be shared as. Its chunk size follows the media, so a voice note uses the smallest chunks and starts playing at once.
     *
     * @param source The file to upload.
     * @param name The file name.
     * @param contentType The media type.
     * @param media What the file will be shared as, null for a plain file.
     * @param container The container.
     * @param proof Makes the container's proof for filesCreate, null for containers that need none.
     * @param listener Told the progress, null for none.
     * @return The uploaded file.
     */
    public FileReference uploadToContainer(Path source, String name, String contentType, MediaType media, String container, Supplier<byte[]> proof,
                                           TransferListenerInterface listener)
    {
        long size;
        try
        {
            size = Files.size(source);
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }

        int chunkSize = FileCryptography.chooseChunkSize(size, media);
        FileCryptography.Digest digest = FileCryptography.digest(source, chunkSize);
        FileUpload upload = this.create(chunkSize, FileCryptography.chunkCount(size, chunkSize), FileCryptography.finalChunkSealedSize(size, chunkSize), container, proof == null ? null : proof.get());
        String location = container != null && container.indexOf('@') > 0 ? container : this.client.requireAddress().toString();
        FileReference reference = new FileReference(location, upload.file().fileUuid(), FileCryptography.generateKey(), name, contentType, size, chunkSize, digest.hash());
        this.transferChunks(reference, source, digest.last(), upload, listener);
        this.complete(reference.fileUuid());
        return reference;
    }

    /**
     * Finishes an interrupted upload by uploading the chunks still missing and completing the file.
     *
     * @param entry The file's entry, written when the upload started.
     * @param source The same file the upload started with.
     */
    public void resume(FileEntry entry, Path source)
    {
        this.resume(entry, source, null);
    }

    /**
     * Finishes an interrupted upload like {@link #resume(FileEntry, Path)}, reporting its progress from what the
     * server already stored.
     *
     * @param entry The file's entry, written when the upload started.
     * @param source The same file the upload started with.
     * @param listener Told the progress, null for none.
     */
    public void resume(FileEntry entry, Path source, TransferListenerInterface listener)
    {
        byte[] last = requireSource(entry.reference(), source);
        FileUpload upload = this.getUpload(entry.reference().fileUuid());
        this.transferChunks(entry.reference(), source, last, upload, listener);
        this.complete(entry.reference().fileUuid());
    }

    /**
     * Transfers all missing encrypted chunks for the specified file upload.
     * <p>
     * Reads the source file by chunk index, encrypts each chunk using the file reference metadata,
     * uploads chunks in parallel, and refreshes the upload state until no chunks are reported
     * missing. Transfer tokens are refreshed between retry attempts when needed.
     *
     * @param reference the file metadata used to determine chunk size, file size, encryption key, and file identifier
     * @param source the path to the local file whose contents are transferred
     * @param last the last chunk's plaintext, the tail followed by the chunk index
     * @param upload the current upload state containing the active transfer and missing chunk list
     * @param listener told the progress, null for none
     * @throws UncheckedIOException if the source file cannot be opened or read
     */
    private void transferChunks(FileReference reference, Path source, byte[] last, FileUpload upload, TransferListenerInterface listener)
    {
        DataTransferClient data = this.data();
        AtomicReference<Transfer> transfer = new AtomicReference<>(upload.transfer());
        this.client.hold(transfer);
        long chunkCount = FileCryptography.chunkCount(reference.size(), reference.chunkSize());
        // Chunks past the listed missing ones count as whole chunks, so a huge resumed upload starts near its truth
        long missingBytes = (upload.missingCount() - upload.missing().size()) * reference.chunkSize();
        for(long index : upload.missing())
        {
            missingBytes += plaintextSize(reference, index, chunkCount);
        }

        Progress progress = new Progress(listener, reference.size(), reference.size() - missingBytes);
        try(FileChannel channel = FileChannel.open(source, StandardOpenOption.READ);
            ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor())
        {
            List<Long> missing = upload.missing();
            while(!missing.isEmpty())
            {
                List<Future<?>> futures = new ArrayList<>();
                AtomicBoolean failed = new AtomicBoolean();
                Semaphore slots = new Semaphore(data.maxTransfers());
                for(long index : missing)
                {
                    slots.acquireUninterruptibly();
                    if(failed.get())
                    {
                        break;
                    }

                    futures.add(executor.submit(() ->
                    {
                        data.acquire();
                        boolean done = false;
                        try
                        {
                            if(failed.get())
                            {
                                return null;
                            }

                            boolean isLast = index == chunkCount - 1;
                            int plaintextSize = plaintextSize(reference, index, chunkCount);
                            byte[] plaintext = isLast ? last : FileFormat.readFully(channel, index * reference.chunkSize(), plaintextSize).array();
                            byte[] sealed = FileCryptography.sealChunk(reference.key(), reference.fileUuid(), index, isLast, reference.chunkSize(), plaintext);
                            this.withRetries(transfer, () -> this.getUpload(reference.fileUuid()).transfer(),
                                    current -> progress.attempt(plaintextSize, sealed.length, sent -> data.put(current, index, sealed, sent)));
                            done = true;
                        }
                        finally
                        {
                            if(!done)
                            {
                                failed.set(true);
                            }

                            data.release();
                            slots.release();
                        }

                        return null;
                    }));
                }

                await(futures);
                FileUpload refreshed = this.getUpload(reference.fileUuid());
                transfer.set(refreshed.transfer());
                missing = refreshed.missing();
            }

            progress.finish();
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
        finally
        {
            this.client.release(transfer);
        }
    }

    /**
     * Downloads and decrypts a file wherever it is hosted, writing it to a temporary file next to the target and
     * moving it into place once every chunk opened. A file hosted on another server is fetched by signing in there
     * with this session; the hosting server checks that the file was granted to this account.
     *
     * @param reference The file.
     * @param target Where to write it.
     * @throws SocialboxException With NOT_FOUND if the file is gone or no longer shared with this account.
     * @throws SocialboxException If the server serves something other than the referenced file.
     */
    public void download(FileReference reference, Path target)
    {
        this.download(reference, target, null);
    }

    /**
     * Downloads and decrypts a file wherever it is hosted like {@link #download(FileReference, Path)}, reporting its
     * progress.
     *
     * @param reference The file.
     * @param target Where to write it.
     * @param listener Told the progress, null for none.
     */
    public void download(FileReference reference, Path target, TransferListenerInterface listener)
    {
        String host = this.client.contacts().currentHost(reference);
        try
        {
            this.download(this.client.forDomain(host).files(), reference, target, () -> null, listener);
        }
        catch(SocialboxException e)
        {
            if(e.is(StandardError.NOT_FOUND) && !host.equals(reference.host()))
            {
                this.request(reference);
            }

            throw e;
        }
    }

    /**
     * Asks the owner of a file whose account moved to host it again ({@code files.request}). Its keeper device answers
     * by hosting the file at the owner's new server and granting it to this account.
     *
     * @param reference The file.
     */
    public void request(FileReference reference)
    {
        if(!(reference.address() instanceof PeerAddress owner))
        {
            return;
        }

        this.client.inbox().send(new MailDraft(InboxMessageType.FILE_REQUEST, List.of(this.client.contacts().currentAddress(owner)), null, null, null,
                null, Map.of("file_uuid", reference.fileUuid().toString()), null, null, null, null, null));
    }

    /**
     * Makes this device a keeper, which holds a copy of every file the account owns, so they outlive its server. Copies are made in
     * the background as files appear, each locked with its file's own key, and go when the file is deleted for good. A
     * keeper also answers {@code files.request} messages by hosting files again after a move. Chunks sealed again with the file's
     * key and uuid open with the references peers hold, so nothing else has to change.
     *
     * @param directory Where to keep the copies, null to stop keeping. What is there already stays.
     */
    public void keep(Path directory)
    {
        this.keeper = directory;
        this.complete = false;
        this.keptHead = -1;
        this.keepSoon();
    }

    /**
     * Returns whether this device holds a copy of every file the account owned when it last looked, which its heartbeat tells
     * the account's other devices.
     *
     * @return True if it does.
     */
    public boolean isKeeper()
    {
        return this.keeper != null && this.complete;
    }

    /**
     * Brings a keeper's copies up to date now. A file that cannot be fetched is tried again later, and the copies made so far
     * stay.
     *
     * @return The files this device still has no copy of.
     * @throws IllegalStateException If this device is no keeper.
     */
    public List<FileEntry> updateCopies()
    {
        Path root = this.keeper;
        if(root == null)
        {
            throw new IllegalStateException("This device keeps no files");
        }

        synchronized(this.keepLock)
        {
            boolean fresh = true;
            try
            {
                this.client.sync().pull();
            }
            catch(TransportException e)
            {
                fresh = false;
            }

            long head = this.client.sync().head(ENTRIES);
            List<FileEntry> entries = this.listEntries();
            List<FileEntry> missing = new ArrayList<>();
            Set<String> names = new HashSet<>();
            try
            {
                Path directory = Files.createDirectories(this.copies(root));
                for(FileEntry entry : entries)
                {
                    Path copy = copyPath(directory, entry.reference());
                    names.add(copy.getFileName().toString());
                    if(!Files.exists(copy) && !this.makeCopy(entry.reference(), copy))
                    {
                        missing.add(entry);
                    }
                }

                if(fresh)
                {
                    // The verified store no longer names them, so the account deleted them for good
                    try(var held = Files.list(directory))
                    {
                        held.filter(path -> !names.contains(path.getFileName().toString())).toList().forEach(FilesMethods::deleteQuietly);
                    }
                }
            }
            catch(IOException e)
            {
                throw new UncheckedIOException(e);
            }

            this.keptHead = head;
            this.keptAt = System.currentTimeMillis();
            this.complete = missing.isEmpty();
            return missing;
        }
    }

    /**
     * Called by sync after it caught up. Starts {@link #updateCopies()} in the background on a keeper when the files changed or some
     * were missing a while ago.
     *
     * @param head The head of the file entries, null if there are none.
     */
    public void onSynced(Long head)
    {
        if(this.keeper != null && ((head != null && head != this.keptHead) || (!this.complete && System.currentTimeMillis() - this.keptAt > KEEP_RETRY)))
        {
            this.keepSoon();
        }
    }

    private void keepSoon()
    {
        if(this.keeper != null && this.keeping.compareAndSet(false, true))
        {
            Thread.ofVirtual().name("socialbox-keeper").start(() ->
            {
                try
                {
                    this.updateCopies();
                }
                catch(RuntimeException e)
                {
                    this.keptAt = System.currentTimeMillis();
                }
                finally
                {
                    this.keeping.set(false);
                }
            });
        }
    }

    /**
     * Returns the directory where this device keeps copies of the account's files, which is under the specified root and named after the account's id.
     *
     * @param root The root.
     * @return The directory.
     */
    private Path copies(Path root)
    {
        return root.resolve(HexFormat.of().formatHex(this.client.resolveOwnState().getAccountId(), 0, 16));
    }

    /**
     * Returns the path of a copy of a file under the specified directory, which is named after the file's uuid and has the
     * {@code .socialbox} extension.
     *
     * @param directory The directory.
     * @param reference The file.
     * @return The path.
     */
    private static Path copyPath(Path directory, FileReference reference)
    {
        return directory.resolve(reference.fileUuid() + SocialboxFileFormat.OBJECT_EXTENSION);
    }

    /**
     * Makes a copy of a file under the specified path, encrypted with the file's own key. The copy is made in a temporary
     * file next to the target and moved into place once every chunk opened.
     *
     * @param reference The file.
     * @param copy Where to write it.
     * @return True on success.
     */
    private boolean makeCopy(FileReference reference, Path copy)
    {
        Path plain = copy.resolveSibling(reference.fileUuid() + ".part");
        try
        {
            this.download(this.client.forDomain(this.client.contacts().currentHost(reference)).files(), reference, plain, () -> null, null);
            SocialboxFileFormat.write(copy, COPY_MIME, null, new byte[0], List.of(new Blobs.Source(COPY_BLOB, null, Files.size(plain),
                    () -> Files.newInputStream(plain))), List.of(FileKey.secret(COPY_BLOB, reference.key())));
            return true;
        }
        catch(IOException | SocialboxException | CryptographyException | VerificationException | UncheckedIOException e)
        {
            return false;
        }
        finally
        {
            deleteQuietly(plain);
        }
    }

    /**
     * Opens a keeper's copy of a file, checked against the file's hash. It needs no server, so the files of an account whose server is
     * gone are read this way too.
     *
     * @param reference The file.
     * @param target Where to write it.
     * @return False if this device has no good copy. A damaged one is deleted, so it is fetched again.
     */
    public boolean restoreCopy(FileReference reference, Path target)
    {
        Path root = this.keeper;
        Path copy = root == null ? null : copyPath(this.copies(root), reference);
        if(copy == null || !Files.exists(copy))
        {
            return false;
        }

        try(SocialboxFileFormat.Reader reader = SocialboxFileFormat.open(copy, FileKey.secret(COPY_BLOB, reference.key())); InputStream plain = reader.openBlob(COPY_BLOB))
        {
            Files.copy(plain, target, StandardCopyOption.REPLACE_EXISTING);
            requireSource(reference, target);
            return true;
        }
        catch(IOException | UncheckedIOException e)
        {
            // A full disk says nothing about the copy
            deleteQuietly(target);
            return false;
        }
        catch(CryptographyException | VerificationException | SocialboxException | IllegalArgumentException e)
        {
            deleteQuietly(target);
            deleteQuietly(copy);
            this.complete = false;
            return false;
        }
    }

    /**
     * Hosts a file this account owned before moving here again, under its uuid, from a local copy.
     *
     * @param reference The file's reference.
     * @param source The local copy of its contents.
     */
    public void rehost(FileReference reference, Path source)
    {
        byte[] last = requireSource(reference, source);
        int chunkSize = reference.chunkSize();
        FileUpload upload = this.call(StandardMethod.FILES_REHOST, parameters("file_uuid", reference.fileUuid(), "chunk_size", chunkSize, "chunk_count",
                FileCryptography.chunkCount(reference.size(), chunkSize), "final_size", FileCryptography.finalChunkSealedSize(reference.size(), chunkSize)),
                FileUpload.class);
        this.transferChunks(reference, source, last, upload, null);
        this.complete(reference.fileUuid());
    }

    /**
     * Answers {@code files.request} messages when this device is a keeper: a file of this account's own files that a
     * contact asks for is hosted again and granted to it. A contact whose access was taken back is refused. Answered messages leave the mailbox.
     *
     * @param entries The mailbox entries to look at.
     * @return The files hosted again.
     */
    public List<UUID> answerRequests(List<MailboxEntry> entries)
    {
        boolean keeps = this.keeper != null;
        List<UUID> hosted = new ArrayList<>();
        List<MailboxEntry> done = new ArrayList<>();
        Map<UUID, FileEntry> own = null;
        for(MailboxEntry entry : entries)
        {
            if(!keeps || entry.summary() == null || entry.summary().type() != InboxMessageType.FILE_REQUEST || entry.stamp() == null ||
                    !entry.verification().isVerified())
            {
                continue;
            }

            try
            {
                OpenedMessage message = this.client.inbox().open(entry);
                PeerAddress requester = message.message().from();
                UUID fileUuid = UUID.fromString(String.valueOf(message.message().content().get("file_uuid")));
                done.add(entry);
                if(own == null)
                {
                    own = new HashMap<>();
                    for(FileEntry candidate : this.listEntries())
                    {
                        own.putIfAbsent(candidate.reference().fileUuid(), candidate);
                    }
                }

                FileEntry file = own.get(fileUuid);
                boolean mine = requester.equals(this.client.getAddress());
                if(file == null || file.refused().contains(requester) || (!mine && this.client.contacts().get(requester) == null))
                {
                    continue;
                }

                Path directory = Files.createTempDirectory("socialbox-keeper");
                Path plain = directory.resolve("file");
                try
                {
                    if(!this.restoreCopy(file.reference(), plain))
                    {
                        continue;
                    }

                    this.rehost(file.reference(), plain);
                }
                catch(SocialboxException e)
                {
                    if(!e.is(StandardError.CONFLICT))
                    {
                        throw e;
                    }
                }
                finally
                {
                    deleteQuietly(plain);
                    deleteQuietly(directory);
                }

                if(!mine)
                {
                    this.grant(fileUuid, List.of(requester));
                }

                hosted.add(fileUuid);
            }
            catch(SocialboxException | IllegalArgumentException | CryptographyException | IOException | UncheckedIOException e)
            {
                // Left for the requester to ask again
            }
        }

        if(!done.isEmpty())
        {
            this.client.inbox().deleteForGood(done);
        }

        return hosted;
    }

    /**
     * Downloads and decrypts a file wherever it is hosted into a new temporary file the caller deletes.
     *
     * @param reference The file.
     * @return The temporary file.
     */
    public Path downloadToTemporary(FileReference reference)
    {
        return this.downloadToTemporary(target -> this.download(reference, target));
    }

    /**
     * Saves a copy of a file someone shared (an attachment, a board's file) among this account's own files. It is
     * downloaded, sealed again under a new key and uploaded to this account's server, so the copy stays when the
     * original is deleted or no longer shared.
     *
     * @param reference The file.
     * @param folderUuid The folder, null for the top.
     * @return The account's copy.
     */
    public FileEntry saveCopy(FileReference reference, UUID folderUuid)
    {
        return this.saveCopy(reference, folderUuid, target -> this.download(reference, target));
    }

    /**
     * Saves a copy of a file among this account's own files, fetching it with a given download (for files reached
     * through a container proof, such as a private board's).
     *
     * @param reference The file.
     * @param folderUuid The folder, null for the top.
     * @param downloader Writes the file's plaintext to the path it is given.
     * @return The account's copy.
     */
    public FileEntry saveCopy(FileReference reference, UUID folderUuid, Consumer<Path> downloader)
    {
        Path copy = this.downloadToTemporary(downloader);
        try
        {
            return this.upload(copy, reference.name(), reference.contentType(), folderUuid);
        }
        finally
        {
            deleteQuietly(copy);
        }
    }

    /**
     * Downloads content to a temporary file and returns the path to the downloaded file.
     *
     * @param downloader the operation that writes the downloaded content to the provided temporary target path
     * @return the path to the temporary file containing the downloaded content
     */
    private Path downloadToTemporary(Consumer<Path> downloader)
    {
        Path target;
        try
        {
            Path directory = Files.createTempDirectory("socialbox-copy");
            directory.toFile().deleteOnExit();
            target = directory.resolve("file");
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }

        downloader.accept(target);
        return target;
    }

    /**
     * Downloads a file of a container that admits callers by proof from this client's server (a private board's
     * media, through the anonymous session that reaches the board).
     *
     * @param reference The file.
     * @param target Where to write it.
     * @param proof Makes the container's proof for filesOpen.
     */
    public void downloadHere(FileReference reference, Path target, Supplier<byte[]> proof)
    {
        this.downloadHere(reference, target, proof, null);
    }

    /**
     * Downloads a file of a container that admits callers by proof like
     * {@link #downloadHere(FileReference, Path, Supplier)}, reporting its progress.
     *
     * @param reference The file.
     * @param target Where to write it.
     * @param proof Makes the container's proof for filesOpen.
     * @param listener Told the progress, null for none.
     */
    public void downloadHere(FileReference reference, Path target, Supplier<byte[]> proof, TransferListenerInterface listener)
    {
        this.download(this, reference, target, proof, listener);
    }

    /**
     * Downloads the file identified by the supplied reference from the specified host and writes it
     * to the target path.
     * <p>
     * The file is downloaded in parallel chunks into a temporary sibling file, verified against the
     * referenced file shape, flushed to disk, and then atomically moved into place. If the download or
     * write fails, the temporary file is deleted on a best-effort basis.
     *
     * @param host the remote file service used to open the download and retrieve chunk data
     * @param reference the file reference containing the file identifier, chunk size, and expected metadata
     * @param target the destination path to replace with the completed downloaded file
     * @param proof a supplier that provides proof bytes required to authorize download operations
     * @param listener told the progress, null for none
     * @throws UncheckedIOException if an I/O error occurs while creating, writing, deleting, or moving files
     * @throws RuntimeException if opening the download, validating the file shape, fetching chunks, or awaiting transfers fails
     */
    private void download(FilesMethods host, FileReference reference, Path target, Supplier<byte[]> proof, TransferListenerInterface listener)
    {
        FileDownload download = host.open(reference.fileUuid(), proof.get());
        long chunkCount = requireShape(reference, download.file());
        DataTransferClient data = host.data();
        AtomicReference<Transfer> transfer = new AtomicReference<>(download.transfer());
        Progress progress = new Progress(listener, reference.size(), 0);
        Path temporary = target.resolveSibling(target.getFileName() + ".part-" + Uuids.generate());
        host.client.hold(transfer);
        try(FileChannel channel = FileChannel.open(temporary, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor())
        {
            // The last chunk comes first, since its index checks every other chunk as it arrives
            byte[] last = this.fetchLast(host, reference, download.file(), transfer, data, chunkCount, proof, progress);
            FileFormat.writeFully(channel, (chunkCount - 1) * reference.chunkSize(), FileCryptography.tail(last, reference.size(), reference.chunkSize()));
            List<Future<?>> futures = new ArrayList<>();
            AtomicBoolean failed = new AtomicBoolean();
            Semaphore slots = new Semaphore(data.maxTransfers());
            for(long chunk = 0; chunk < chunkCount - 1; chunk++)
            {
                long index = chunk;
                slots.acquireUninterruptibly();
                if(failed.get())
                {
                    break;
                }

                futures.add(executor.submit(() ->
                {
                    data.acquire();
                    boolean done = false;
                    try
                    {
                        if(failed.get())
                        {
                            return null;
                        }

                        byte[] plaintext = this.fetchChunk(host, reference, download.file(), transfer, data, index, chunkCount, proof, progress, last);
                        FileFormat.writeFully(channel, index * reference.chunkSize(), plaintext);
                        done = true;
                    }
                    finally
                    {
                        if(!done)
                        {
                            failed.set(true);
                        }

                        data.release();
                        slots.release();
                    }

                    return null;
                }));
            }

            await(futures);
            channel.force(true);
            progress.finish();
        }
        catch(IOException | RuntimeException e)
        {
            try
            {
                Files.deleteIfExists(temporary);
            }
            catch(IOException ignored)
            {
                // Best effort
            }

            if(e instanceof IOException io)
            {
                throw new UncheckedIOException(io);
            }

            throw (RuntimeException) e;
        }
        finally
        {
            host.client.release(transfer);
        }

        try
        {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Downloads and decrypts a small file into memory.
     *
     * @param reference The file.
     * @return The plaintext.
     * @throws IllegalArgumentException If the file is larger than 64 MiB.
     */
    public byte[] downloadBytes(FileReference reference)
    {
        return this.downloadBytes(this.client.forDomain(this.client.contacts().currentHost(reference)).files(), reference, () -> null);
    }

    /**
     * Downloads a small file of a container that admits callers by proof from this client's server into memory.
     *
     * @param reference The file.
     * @param proof Makes the container's proof for filesOpen.
     * @return The plaintext.
     */
    public byte[] downloadBytesHere(FileReference reference, Supplier<byte[]> proof)
    {
        return this.downloadBytes(this, reference, proof);
    }

    /**
     * Downloads a small file into memory through the files methods of the hosting server's client.
     */
    private byte[] downloadBytes(FilesMethods host, FileReference reference, Supplier<byte[]> proof)
    {
        if(reference.size() > MAX_IN_MEMORY)
        {
            throw new IllegalArgumentException("Files larger than 64 MiB are downloaded to a path");
        }

        FileDownload download = host.open(reference.fileUuid(), proof.get());
        long chunkCount = requireShape(reference, download.file());
        AtomicReference<Transfer> transfer = new AtomicReference<>(download.transfer());
        DataTransferClient data = host.data();
        Progress progress = new Progress(null, reference.size(), 0);
        ByteBuffer buffer = ByteBuffer.allocate((int) reference.size());
        byte[] last = this.fetchLast(host, reference, download.file(), transfer, data, chunkCount, proof, progress);
        for(long index = 0; index < chunkCount - 1; index++)
        {
            data.acquire();
            try
            {
                buffer.put(this.fetchChunk(host, reference, download.file(), transfer, data, index, chunkCount, proof, progress, last));
            }
            finally
            {
                data.release();
            }
        }

        buffer.put(FileCryptography.tail(last, reference.size(), reference.chunkSize()));
        return buffer.array();
    }

    /**
     * Opens a file wherever it is hosted for reading as it downloads, such as a video or a voice note that plays while
     * the rest arrives. Every byte the stream returns was checked against the reference first, and seeking fetches
     * from the new position on.
     *
     * @param reference The file.
     * @return The stream, which the caller closes.
     * @throws SocialboxException With NOT_FOUND if the file is gone or no longer shared with this account.
     */
    public FileStream stream(FileReference reference)
    {
        return this.stream(this.client.forDomain(this.client.contacts().currentHost(reference)).files(), reference, () -> null);
    }

    /**
     * Opens a file of a container that admits callers by proof from this client's server for reading as it downloads,
     * like {@link #stream(FileReference)}.
     *
     * @param reference The file.
     * @param proof Makes the container's proof for filesOpen.
     * @return The stream, which the caller closes.
     */
    public FileStream streamHere(FileReference reference, Supplier<byte[]> proof)
    {
        return this.stream(this, reference, proof);
    }

    /**
     * Opens a file for reading as it downloads through the files methods of the hosting server's client.
     *
     * @param host the remote file service used to open the download and retrieve chunk data
     * @param reference the file reference containing the file identifier, chunk size, and expected metadata
     * @param proof a supplier that provides proof bytes required to authorize download operations
     * @return the stream, which the caller closes
     */
    private FileStream stream(FilesMethods host, FileReference reference, Supplier<byte[]> proof)
    {
        FileDownload download = host.open(reference.fileUuid(), proof.get());
        long chunkCount = requireShape(reference, download.file());
        AtomicReference<Transfer> transfer = new AtomicReference<>(download.transfer());
        DataTransferClient data = host.data();
        Progress progress = new Progress(null, reference.size(), 0);
        byte[] last = this.fetchLast(host, reference, download.file(), transfer, data, chunkCount, proof, progress);
        byte[] tail = FileCryptography.tail(last, reference.size(), reference.chunkSize());
        return new FileStream(reference.size(), reference.chunkSize(), index ->
        {
            if(index == chunkCount - 1)
            {
                return tail;
            }

            data.acquire();
            try
            {
                return this.fetchChunk(host, reference, download.file(), transfer, data, index, chunkCount, proof, progress, last);
            }
            finally
            {
                data.release();
            }
        });
    }

    /**
     * Refuses to upload anything but the same contents under a file's existing reference.
     *
     * @return The last chunk's plaintext, the tail followed by the chunk index.
     */
    private static byte[] requireSource(FileReference reference, Path source)
    {
        FileCryptography.Digest digest = FileCryptography.digest(source, reference.chunkSize());
        if(!Arrays.equals(digest.hash(), reference.hash()))
        {
            throw new IllegalArgumentException("The source is not the file its reference names");
        }

        return digest.last();
    }

    /**
     * Fetches a file's last chunk and checks it against the reference's hash. The server of a public space knows its
     * files' keys, so a chunk that opens proves nothing about who wrote it, but the hash does.
     *
     * @return The last chunk's plaintext, the tail followed by the chunk index.
     */
    private byte[] fetchLast(FilesMethods host, FileReference reference, FileInfo file, AtomicReference<Transfer> transfer, DataTransferClient data,
                             long chunkCount, Supplier<byte[]> proof, Progress progress)
    {
        data.acquire();
        try
        {
            return this.fetchChunk(host, reference, file, transfer, data, chunkCount - 1, chunkCount, proof, progress, null);
        }
        finally
        {
            data.release();
        }
    }

    /**
     * Fetches, validates, and decrypts a sealed file chunk from the remote transfer.
     *
     * @param host the file service used to open or resume the transfer
     * @param reference the reference containing the file identifier, encryption key, and chunk size
     * @param file the file metadata used to determine the expected final chunk size
     * @param transfer the current transfer reference, updated or reused during retry handling
     * @param data the data transfer client used to retrieve the sealed chunk bytes
     * @param index the zero-based index of the chunk to fetch
     * @param chunkCount the total number of chunks in the file
     * @param proof a supplier that provides the proof required to open the transfer
     * @param progress counts the chunk's bytes as they arrive
     * @param last the checked last chunk's plaintext whose index checks this chunk, null when fetching the last chunk
     * @return the decrypted bytes of the requested chunk, checked against the reference, or the last chunk's whole plaintext
     * @throws CryptographyException if the chunk has the wrong size or is not the one the reference names
     */
    private byte[] fetchChunk(FilesMethods host, FileReference reference, FileInfo file, AtomicReference<Transfer> transfer,
                              DataTransferClient data, long index, long chunkCount, Supplier<byte[]> proof, Progress progress, byte[] last)
    {
        boolean isLast = index == chunkCount - 1;
        long expected = FileCryptography.sealedChunkSize(index, chunkCount, reference.chunkSize(), file.finalSize());
        byte[] sealed = this.withRetries(transfer, () -> host.open(reference.fileUuid(), proof.get()).transfer(),
                current -> progress.attempt(plaintextSize(reference, index, chunkCount), expected, received -> data.get(current, index, (int) expected, received)));
        if(sealed.length != expected)
        {
            throw new CryptographyException("A chunk does not have the size its position requires");
        }

        if(isLast)
        {
            return FileCryptography.openLast(reference.key(), reference.fileUuid(), reference.size(), reference.chunkSize(), reference.hash(), sealed);
        }

        byte[] plaintext = FileCryptography.openChunk(reference.key(), reference.fileUuid(), index, false, reference.chunkSize(), sealed);
        FileCryptography.requireChunk(last, reference.size(), reference.chunkSize(), index, plaintext);
        return plaintext;
    }

    /**
     * Checks that what the server holds has the shape the reference describes, before anything is downloaded.
     *
     * @return The chunk count.
     */
    private static long requireShape(FileReference reference, FileInfo file)
    {
        long chunkCount = FileCryptography.chunkCount(reference.size(), reference.chunkSize());
        if(!reference.fileUuid().equals(file.fileUuid()) || file.chunkSize() != reference.chunkSize() || file.chunkCount() != chunkCount ||
                file.finalSize() != FileCryptography.finalChunkSealedSize(reference.size(), reference.chunkSize()))
        {
            throw new CryptographyException("The server's file does not have the shape of the referenced file");
        }

        return chunkCount;
    }

    /**
     * Writes a file's entry.
     *
     * @param entry The entry.
     */
    public void putEntry(FileEntry entry)
    {
        this.client.contacts().keepSalt();
        this.client.sync().put(ENTRIES, entryName(entry.reference()), Codec.encode(Encoding.MSGPACK, entry));
    }

    /**
     * Changes a file's entry from its current value, so what another device changed meanwhile (a star, a move, the trash)
     * is kept (refetch, merge and retry).
     *
     * @param entry The entry as this device read it.
     * @param change Computes the new entry from the current one.
     * @return The entry written, null if it was deleted meanwhile.
     */
    private FileEntry changeEntry(FileEntry entry, UnaryOperator<FileEntry> change)
    {
        byte[] written = this.client.sync().update(ENTRIES, entryName(entry.reference()), current ->
                current == null ? null : Codec.encode(Encoding.MSGPACK, change.apply(Codec.decode(Encoding.MSGPACK, current, FileEntry.class))));
        return written == null ? null : Codec.decode(Encoding.MSGPACK, written, FileEntry.class);
    }

    /**
     * Returns a file's entry.
     *
     * @param host The hosting domain.
     * @param fileUuid The file.
     * @return The entry, null if none.
     */
    public FileEntry getEntry(String host, UUID fileUuid)
    {
        byte[] value = this.client.sync().get(ENTRIES, host + "/" + fileUuid);
        return value == null ? null : Codec.decode(Encoding.MSGPACK, value, FileEntry.class);
    }

    /**
     * Lists the account's file entries.
     *
     * @return The entries.
     */
    public List<FileEntry> listEntries()
    {
        List<FileEntry> entries = new ArrayList<>();
        for(byte[] value : this.client.sync().getAll(ENTRIES).values())
        {
            entries.add(Codec.decode(Encoding.MSGPACK, value, FileEntry.class));
        }

        return entries;
    }

    /**
     * Lists the entries of one folder, leaving out the trash.
     *
     * @param folderUuid The folder, null for the top.
     * @return The entries.
     */
    public List<FileEntry> listEntries(UUID folderUuid)
    {
        return this.listEntries().stream().filter(entry -> !entry.isTrashed() && Objects.equals(entry.folderUuid(), folderUuid)).toList();
    }

    /**
     * Lists the trash.
     *
     * @return The trashed entries, newest first.
     */
    public List<FileEntry> listTrash()
    {
        return this.listEntries().stream().filter(FileEntry::isTrashed).sorted(Comparator.comparing(FileEntry::trashed).reversed()).toList();
    }

    /**
     * Moves a file to the trash, or restores it; only the sealed entry changes.
     *
     * @param entry The entry.
     * @param trashed True to trash, false to restore.
     * @return The updated entry.
     */
    public FileEntry setTrashed(FileEntry entry, boolean trashed)
    {
        long now = System.currentTimeMillis();
        return this.changeEntry(entry, current -> new FileEntry(current.reference(), current.folderUuid(), current.media(), trashed ? now : null,
                current.starred(), current.created(), now, current.refused()));
    }

    /**
     * Stars or unstars a file.
     *
     * @param entry The entry.
     * @param starred Whether starred.
     * @return The updated entry.
     */
    public FileEntry setStarred(FileEntry entry, boolean starred)
    {
        long now = System.currentTimeMillis();
        return this.changeEntry(entry, current -> new FileEntry(current.reference(), current.folderUuid(), current.media(), current.trashed(), starred,
                current.created(), now, current.refused()));
    }

    /**
     * Deletes every file in the trash for good.
     *
     * @return The number of files deleted.
     */
    public int emptyTrash()
    {
        int deleted = 0;
        List<UUID> hosted = new ArrayList<>();
        for(FileEntry entry : this.listTrash())
        {
            // The entry goes first and only while still trashed, so a file another device restored meanwhile is kept
            boolean[] removed = {false};
            this.client.sync().update(ENTRIES, entryName(entry.reference()), current ->
            {
                removed[0] = current != null && Codec.decode(Encoding.MSGPACK, current, FileEntry.class).isTrashed();
                return removed[0] ? null : current;
            });
            if(!removed[0])
            {
                continue;
            }

            deleted++;
            if(entry.reference().host().equals(this.client.getDomain()))
            {
                hosted.add(entry.reference().fileUuid());
            }
        }

        // A file whose delete fails here has no entry left, and reconcile() finds it
        for(int from = 0; from < hosted.size(); from += 100)
        {
            this.delete(hosted.subList(from, Math.min(hosted.size(), from + 100)));
        }

        return deleted;
    }

    /**
     * Compares this account's entries with the files its server holds, as {@code filesList} answers. Nothing is changed;
     * a server could leave files out of its answer, so the app decides what to do with each.
     *
     * @return The entries of files hosted here that the server no longer holds, and the server's complete files of
     *         this account that no entry names.
     */
    public Reconciliation reconcile()
    {
        Map<UUID, FileInfo> stored = new HashMap<>();
        for(int page = 1; ; page++)
        {
            Page<FileInfo> files = this.list(page, null);
            files.items().forEach(file -> stored.put(file.fileUuid(), file));
            if(!files.more() || files.items().isEmpty())
            {
                break;
            }
        }

        List<FileEntry> missing = new ArrayList<>();
        Set<UUID> named = new HashSet<>();
        for(FileEntry entry : this.listEntries())
        {
            if(!this.client.getDomain().equals(entry.reference().host()))
            {
                continue;
            }

            named.add(entry.reference().fileUuid());
            if(!stored.containsKey(entry.reference().fileUuid()))
            {
                missing.add(entry);
            }
        }

        // Unfinished uploads are left out, since a device writes the entry only after filesCreate answers
        List<FileInfo> unnamed = stored.values().stream().filter(file -> !named.contains(file.fileUuid()) &&
                file.status() == FileStatus.COMPLETE).toList();
        return new Reconciliation(missing, unnamed);
    }

    /**
     * What {@link #reconcile()} found.
     *
     * @param missing Entries of files hosted here that the server no longer holds.
     * @param unnamed The server's complete files of this account that no entry names.
     */
    public record Reconciliation(List<FileEntry> missing, List<FileInfo> unnamed)
    {
    }

    /**
     * Renames a file or moves it to another folder; only the sealed entry changes.
     *
     * @param entry The entry.
     * @param name The new name.
     * @param folderUuid The new folder, null for the root.
     * @return The updated entry.
     */
    public FileEntry moveEntry(FileEntry entry, String name, UUID folderUuid)
    {
        long now = System.currentTimeMillis();
        return this.changeEntry(entry, current ->
        {
            FileReference reference = current.reference();
            return new FileEntry(new FileReference(reference.location(), reference.fileUuid(), reference.key(), name, reference.contentType(), reference.size(),
                    reference.chunkSize(), reference.hash()), folderUuid, current.media(), current.trashed(), current.starred(), current.created(), now, current.refused());
        });
    }

    /**
     * Deletes a file from the server when this account hosts it, and deletes its entry.
     *
     * @param entry The entry.
     */
    public void deleteEntry(FileEntry entry)
    {
        if(entry.reference().host().equals(this.client.getDomain()))
        {
            this.delete(List.of(entry.reference().fileUuid()));
        }

        this.client.sync().delete(ENTRIES, entryName(entry.reference()));
    }

    /**
     * Creates a folder, at the top or inside another.
     *
     * @param name The name.
     * @param parentUuid The parent, null for the top.
     * @return The folder.
     */
    public Folder createFolder(String name, UUID parentUuid)
    {
        long now = System.currentTimeMillis();
        Folder folder = new Folder(Uuids.generate(), name, parentUuid, now, now);
        if(!folder.isWellFormed() || (parentUuid != null && !this.folderTree().canMove(folder.folderUuid(), parentUuid)))
        {
            throw new IllegalArgumentException("Not a valid folder");
        }

        this.client.sync().put(FOLDERS, folder.folderUuid().toString(), Codec.encode(Encoding.MSGPACK, folder));
        return folder;
    }

    /**
     * Renames or moves a folder; a move never puts a folder inside itself or deeper than allowed.
     *
     * @param folder The folder.
     * @param name The new name.
     * @param parentUuid The new parent, null for the top.
     * @return The updated folder.
     */
    public Folder updateFolder(Folder folder, String name, UUID parentUuid)
    {
        if(!this.folderTree().canMove(folder.folderUuid(), parentUuid))
        {
            throw new IllegalArgumentException("A folder cannot move inside itself or deeper than " + FolderTree.MAX_DEPTH + " levels");
        }

        // Applied to the newest copy, so a change another device made meanwhile is not undone
        byte[] written = this.client.sync().update(FOLDERS, folder.folderUuid().toString(), current -> current == null ? null :
                Codec.encode(Encoding.MSGPACK, Codec.decode(Encoding.MSGPACK, current, Folder.class).with(name, parentUuid)));
        if(written == null)
        {
            throw new IllegalArgumentException("The folder was deleted");
        }

        return Codec.decode(Encoding.MSGPACK, written, Folder.class);
    }

    /**
     * Lists the folders.
     *
     * @return The folders.
     */
    public List<Folder> listFolders()
    {
        List<Folder> folders = new ArrayList<>();
        for(byte[] value : this.client.sync().getAll(FOLDERS).values())
        {
            Folder folder = Codec.decode(Encoding.MSGPACK, value, Folder.class);
            if(folder.isWellFormed())
            {
                folders.add(folder);
            }
        }

        return folders;
    }

    /**
     * Returns the folders as a tree, for paths, children and moves.
     *
     * @return The tree.
     */
    public FolderTree folderTree()
    {
        return new FolderTree(this.listFolders());
    }

    /**
     * Deletes a folder with everything in it. Its files go to the trash, and its folders are deleted.
     *
     * @param folder The folder.
     */
    public void deleteFolder(Folder folder)
    {
        List<UUID> removed = new ArrayList<>(this.folderTree().descendants(folder.folderUuid()));
        removed.addFirst(folder.folderUuid());
        List<FileEntry> entries = this.listEntries();
        for(UUID folderUuid : removed.reversed())
        {
            for(FileEntry entry : entries)
            {
                if(entry.isTrashed() || !folderUuid.equals(entry.folderUuid()))
                {
                    continue;
                }

                long now = System.currentTimeMillis();
                this.changeEntry(entry, current -> new FileEntry(current.reference(), null, current.media(), now, current.starred(), current.created(), now, current.refused()));
            }

            this.client.sync().delete(FOLDERS, folderUuid.toString());
        }
    }

    /**
     * Returns the data plane client of this client's server.
     *
     * @return The data plane client.
     */
    public DataTransferClient data()
    {
        DataTransferClient current = this.data;
        if(current == null)
        {
            synchronized(this)
            {
                current = this.data;
                if(current == null)
                {
                    boolean http3 = this.client.getTransportType() == TransportType.HTTP3;
                    current = new DataTransferClient(this.client.getServer().record().getEndpoint(http3 ? TransportType.HTTP3 : TransportType.HTTP), this.client.getTunnel(),
                            (int) this.client.getServer().information().getProperty(ServerProperty.MAX_TRANSFERS), http3);
                    this.data = current;
                }
            }
        }

        return current;
    }

    /**
     * Closes the data plane client.
     */
    public void closeData()
    {
        DataTransferClient current = this.data;
        this.data = null;
        if(current != null)
        {
            current.close();
        }
    }

    /**
     * Returns the media a content type names, which picks a file's chunk size when the caller gives none.
     *
     * @param contentType The content type.
     * @return The media type, null for anything else.
     */
    private static MediaType mediaType(String contentType)
    {
        String type = contentType == null ? "" : contentType.toLowerCase(java.util.Locale.ROOT);
        return type.startsWith("video/") ? MediaType.VIDEO : type.startsWith("audio/") ? MediaType.AUDIO : type.startsWith("image/") ? MediaType.IMAGE : null;
    }

    /**
     * Returns the plaintext size of one chunk; the last is the remainder, possibly empty.
     *
     * @param reference The file.
     * @param index The chunk index.
     * @param chunkCount The file's chunk count.
     * @return The size.
     */
    private static int plaintextSize(FileReference reference, long index, long chunkCount)
    {
        return index == chunkCount - 1 ? (int) (reference.size() % reference.chunkSize()) : reference.chunkSize();
    }

    /**
     * Counts a transfer's plaintext bytes for its listener. Each chunk attempt scales its wire bytes to the chunk's
     * plaintext, so seal overhead and the last chunk's padding never show, and takes back what it counted if it fails.
     */
    private static final class Progress
    {
        private final TransferListenerInterface listener;
        private final long total;
        private final AtomicLong done;

        /**
         * Creates the counter.
         *
         * @param listener The listener, null to count nothing.
         * @param total The file's plaintext size.
         * @param done What is already transferred.
         */
        private Progress(TransferListenerInterface listener, long total, long done)
        {
            this.listener = listener;
            this.total = total;
            this.done = new AtomicLong(Math.clamp(done, 0, total));
        }

        /**
         * Runs one attempt at a chunk, counting what it moves.
         *
         * @param plaintext The chunk's plaintext size.
         * @param sealed The chunk's size on the wire.
         * @param action The attempt, given where to report the wire bytes it moved.
         * @return The attempt's result.
         */
        private <T> T attempt(long plaintext, long sealed, Function<LongConsumer, T> action)
        {
            if(this.listener == null)
            {
                return action.apply(bytes -> {});
            }

            long[] counted = new long[2]; // Wire bytes, and the plaintext bytes reported for them
            try
            {
                return action.apply(bytes ->
                {
                    counted[0] += bytes;
                    long reported = plaintext * Math.min(counted[0], sealed) / sealed;
                    this.add(reported - counted[1]);
                    counted[1] = reported;
                });
            }
            catch(RuntimeException e)
            {
                this.add(-counted[1]);
                throw e;
            }
        }

        /**
         * Reports the transfer finished.
         */
        private void finish()
        {
            this.done.set(this.total);
            this.report(this.total);
        }

        /**
         * Counts bytes and reports the new total.
         *
         * @param delta The bytes, negative to take some back.
         */
        private void add(long delta)
        {
            if(delta != 0)
            {
                this.report(Math.clamp(this.done.addAndGet(delta), 0, this.total));
            }
        }

        /**
         * Tells the listener.
         *
         * @param value The bytes transferred.
         */
        private void report(long value)
        {
            if(this.listener == null)
            {
                return;
            }

            try
            {
                this.listener.onProgress(value, this.total);
            }
            catch(RuntimeException ignored)
            {
                // A failing listener must not fail the transfer
            }
        }
    }

    /**
     * Runs an action with a transfer, retrying when the transfer is invalid or the server is busy.
     *
     * @param transfer The current transfer reference, updated or reused during retry handling
     * @param renew How to open a new transfer when the current one is invalid
     * @param action The action to run with the current transfer
     * @return The action's result
     */
    private <T> T withRetries(AtomicReference<Transfer> transfer, Supplier<Transfer> renew, Function<Transfer, T> action)
    {
        for(int attempt = 1; ; attempt++)
        {
            Transfer current = transfer.get();
            try
            {
                if(current.expires() - System.currentTimeMillis() < 5_000)
                {
                    current = renew.get();
                    transfer.set(current);
                }

                return action.apply(current);
            }
            catch(SocialboxException e)
            {
                if(attempt >= MAX_ATTEMPTS)
                {
                    throw e;
                }

                if(e.getError() == StandardError.TRANSFER_INVALID)
                {
                    transfer.set(renew.get());
                    continue;
                }

                if(e.getError() != StandardError.RATE_LIMITED && e.getError() != StandardError.SERVER_UNAVAILABLE &&
                        !(e instanceof TransportException))
                {
                    throw e;
                }

                // The server's retry_after when it gave one, a growing wait with jitter otherwise
                long wait = Retries.delay(e, attempt + 1);
                sleep(wait < 0 ? 250L << attempt : Math.min(60_000L, wait));
            }
        }
    }

    /**
     * Returns the entry name for the specified file reference by combining its host
     * and file UUID with a slash separator.
     *
     * @param reference the file reference used to create the entry name
     * @return the entry name in the form host/fileUuid
     */
    private static String entryName(FileReference reference)
    {
        return reference.host() + "/" + reference.fileUuid();
    }

    /**
     * Waits for all supplied futures to complete.
     *
     * @param futures the futures to wait for
     * @throws SocialboxException if the current thread is interrupted while waiting
     * @throws RuntimeException if a future completes exceptionally
     */
    private static void await(List<Future<?>> futures)
    {
        RuntimeException failure = null;
        for(Future<?> future : futures)
        {
            try
            {
                future.get();
            }
            catch(ExecutionException e)
            {
                if(failure == null)
                {
                    failure = e.getCause() instanceof RuntimeException runtime ? runtime : new RuntimeException(e.getCause());
                }
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
                throw new SocialboxException(StandardError.SERVER_UNAVAILABLE, "Interrupted");
            }
        }

        if(failure != null)
        {
            throw failure;
        }
    }

    /**
     * Pauses the current thread for the specified number of milliseconds.
     * If the thread is interrupted while sleeping, the interrupt status is restored.
     *
     * @param millis the length of time to sleep in milliseconds
     */
    private static void sleep(long millis)
    {
        try
        {
            Thread.sleep(millis);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Deletes a file if it exists, leaving a temporary file behind when that fails.
     *
     * @param file The file.
     */
    public static void deleteQuietly(Path file)
    {
        try
        {
            Files.deleteIfExists(file);
        }
        catch(IOException ignored)
        {
            // A leftover temporary file
        }
    }
}
