package net.nosial.socialbox.client.methods;

import net.nosial.socialbox.client.classes.Retries;
import net.nosial.socialbox.exceptions.CryptographyException;

import net.nosial.socialbox.enums.ProtocolConstant;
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
    private volatile Function<FileEntry, Path> keeper;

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
     * Grants peers access to download a file.
     *
     * @param fileUuid The file.
     * @param grantees The peers.
     * @return True on success.
     */
    public boolean grant(UUID fileUuid, Collection<PeerAddress> grantees)
    {
        return this.callBoolean(StandardMethod.FILES_GRANT, parameters("file_uuid", fileUuid, "grantees", List.copyOf(grantees)));
    }

    /**
     * Revokes peers' access to a file.
     *
     * @param fileUuid The file.
     * @param grantees The peers.
     * @return True on success.
     */
    public boolean revoke(UUID fileUuid, Collection<PeerAddress> grantees)
    {
        return this.callBoolean(StandardMethod.FILES_REVOKE, parameters("file_uuid", fileUuid, "grantees", List.copyOf(grantees)));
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

        int chunkSize = (int) ProtocolConstant.FILES_CHUNK_SIZE.getValue();
        FileUpload upload = this.create(chunkSize, FileCryptography.chunkCount(size, chunkSize), FileCryptography.finalChunkSealedSize(size, chunkSize), null);
        FileReference reference = new FileReference(this.client.requireAddress().toString(), upload.file().fileUuid(), FileCryptography.generateKey(), name, contentType, size, chunkSize);
        long now = System.currentTimeMillis();
        FileEntry entry = FileEntry.of(reference, folderUuid, now);
        this.putEntry(entry);
        this.transferChunks(reference, source, upload, listener);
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
        long size;
        try
        {
            size = Files.size(source);
        }
        catch(IOException e)
        {
            throw new UncheckedIOException(e);
        }

        int chunkSize = (int) ProtocolConstant.FILES_CHUNK_SIZE.getValue();
        FileUpload upload = this.create(chunkSize, FileCryptography.chunkCount(size, chunkSize), FileCryptography.finalChunkSealedSize(size, chunkSize), container, proof == null ? null : proof.get());
        String location = container != null && container.indexOf('@') > 0 ? container : this.client.requireAddress().toString();
        FileReference reference = new FileReference(location, upload.file().fileUuid(), FileCryptography.generateKey(), name, contentType, size, chunkSize);
        this.transferChunks(reference, source, upload, listener);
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
        FileUpload upload = this.getUpload(entry.reference().fileUuid());
        this.transferChunks(entry.reference(), source, upload, listener);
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
     * @param upload the current upload state containing the active transfer and missing chunk list
     * @param listener told the progress, null for none
     * @throws UncheckedIOException if the source file cannot be opened or read
     */
    private void transferChunks(FileReference reference, Path source, FileUpload upload, TransferListenerInterface listener)
    {
        DataTransferClient data = this.data();
        AtomicReference<Transfer> transfer = new AtomicReference<>(upload.transfer());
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
                Semaphore slots = new Semaphore(data.maxTransfers());
                for(long index : missing)
                {
                    slots.acquireUninterruptibly();
                    futures.add(executor.submit(() ->
                    {
                        data.acquire();
                        try
                        {
                            boolean last = index == chunkCount - 1;
                            int plaintextSize = plaintextSize(reference, index, chunkCount);
                            byte[] plaintext = FileFormat.readFully(channel, index * reference.chunkSize(), plaintextSize).array();
                            byte[] sealed = FileCryptography.sealChunk(reference.key(), reference.fileUuid(), index, last, reference.chunkSize(), plaintext);
                            this.withRetries(transfer, () -> this.getUpload(reference.fileUuid()).transfer(),
                                    current -> progress.attempt(plaintextSize, sealed.length, sent -> data.put(current, index, sealed, sent)));
                        }
                        finally
                        {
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
     * Makes this device a keeper: it answers {@code files.request} messages for the account's own
     * files by hosting them again from local copies. Chunks sealed again with the file's key and uuid open with the
     * references peers hold, so nothing else has to change.
     *
     * @param source Finds the local copy of a file, null when this device has none; null to stop keeping.
     */
    public void setKeeper(Function<FileEntry, Path> source)
    {
        this.keeper = source;
    }

    /**
     * Hosts a file this account owned before moving here again, under its uuid, from a local copy.
     *
     * @param reference The file's reference.
     * @param source The local copy of its contents.
     */
    public void rehost(FileReference reference, Path source)
    {
        int chunkSize = reference.chunkSize();
        FileUpload upload = this.call(StandardMethod.FILES_REHOST, parameters("file_uuid", reference.fileUuid(), "chunk_size", chunkSize, "chunk_count",
                FileCryptography.chunkCount(reference.size(), chunkSize), "final_size", FileCryptography.finalChunkSealedSize(reference.size(), chunkSize)),
                FileUpload.class);
        this.transferChunks(reference, source, upload, null);
        this.complete(reference.fileUuid());
    }

    /**
     * Answers {@code files.request} messages when this device is a keeper: a file of this account's own files that a
     * contact asks for is hosted again and granted to it. Answered messages leave the mailbox.
     *
     * @param entries The mailbox entries to look at.
     * @return The files hosted again.
     */
    public List<UUID> answerRequests(List<MailboxEntry> entries)
    {
        Function<FileEntry, Path> source = this.keeper;
        List<UUID> hosted = new ArrayList<>();
        List<MailboxEntry> done = new ArrayList<>();
        for(MailboxEntry entry : entries)
        {
            if(source == null || entry.summary() == null || entry.summary().type() != InboxMessageType.FILE_REQUEST || entry.stamp() == null ||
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
                // shortcut: any contact may ask, not only the peers the file was shared with; tighten to the file's past
                // grants once the keeper keeps them
                FileEntry file = this.listEntries().stream().filter(candidate -> candidate.reference().fileUuid().equals(fileUuid)).findFirst().orElse(null);
                Path copy = file == null || this.client.contacts().get(requester) == null ? null : source.apply(file);
                if(copy == null)
                {
                    continue;
                }

                try
                {
                    this.rehost(file.reference(), copy);
                }
                catch(SocialboxException e)
                {
                    if(!e.is(StandardError.CONFLICT))
                    {
                        throw e;
                    }
                }

                this.grant(fileUuid, List.of(requester));
                hosted.add(fileUuid);
            }
            catch(SocialboxException | IllegalArgumentException | CryptographyException | UncheckedIOException e)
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
        try(FileChannel channel = FileChannel.open(temporary, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor())
        {
            List<Future<?>> futures = new ArrayList<>();
            Semaphore slots = new Semaphore(data.maxTransfers());
            for(long chunk = 0; chunk < chunkCount; chunk++)
            {
                long index = chunk;
                slots.acquireUninterruptibly();
                futures.add(executor.submit(() ->
                {
                    data.acquire();
                    try
                    {
                        byte[] plaintext = this.fetchChunk(host, reference, download.file(), transfer, data, index, chunkCount, proof, progress);
                        FileFormat.writeFully(channel, index * reference.chunkSize(), plaintext);
                    }
                    finally
                    {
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
        for(long index = 0; index < chunkCount; index++)
        {
            data.acquire();
            try
            {
                buffer.put(this.fetchChunk(host, reference, download.file(), transfer, data, index, chunkCount, proof, progress));
            }
            finally
            {
                data.release();
            }
        }

        return buffer.array();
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
     * @return the decrypted bytes of the requested chunk
     * @throws CryptographyException if the fetched sealed chunk size does not match the expected size
     */
    private byte[] fetchChunk(FilesMethods host, FileReference reference, FileInfo file, AtomicReference<Transfer> transfer,
                              DataTransferClient data, long index, long chunkCount, Supplier<byte[]> proof, Progress progress)
    {
        boolean last = index == chunkCount - 1;
        long expected = FileCryptography.sealedChunkSize(index, chunkCount, reference.chunkSize(), file.finalSize());
        byte[] sealed = this.withRetries(transfer, () -> host.open(reference.fileUuid(), proof.get()).transfer(),
                current -> progress.attempt(plaintextSize(reference, index, chunkCount), expected, received -> data.get(current, index, (int) expected, received)));
        if(sealed.length != expected)
        {
            throw new CryptographyException("A chunk does not have the size its position requires");
        }

        return FileCryptography.openChunk(reference.key(), reference.fileUuid(), index, last, reference.chunkSize(), sealed);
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
                current.starred(), current.created(), now));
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
                current.created(), now));
    }

    /**
     * Deletes every file in the trash for good.
     *
     * @return The number of files deleted.
     */
    public int emptyTrash()
    {
        List<FileEntry> trash = this.listTrash();
        trash.forEach(this::deleteEntry);
        return trash.size();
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
                    reference.chunkSize()), folderUuid, current.media(), current.trashed(), current.starred(), current.created(), now);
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
        for(UUID folderUuid : removed.reversed())
        {
            for(FileEntry entry : this.listEntries(folderUuid))
            {
                this.setTrashed(this.moveEntry(entry, entry.reference().name(), null), true);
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
     * Runs a chunk transfer, renewing the ticket when it expired and retrying passing failures (busy server, lost
     * connection) with growing waits. A ticket that cannot be renewed means access ended; that error is final.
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
                    // Renewing fails with NOT_FOUND if the file is gone or access ended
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
     * If one or more futures complete exceptionally, the first failure is rethrown after
     * all futures have been awaited. Runtime causes are rethrown directly; non-runtime
     * causes are wrapped in a RuntimeException.
     *
     * If the current thread is interrupted while waiting, the interrupt status is
     * restored and a SocialboxException is thrown.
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
