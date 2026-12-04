package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.interfaces.EventListenerInterface;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.files.Blobs;
import net.nosial.socialbox.files.FileFormat;
import net.nosial.socialbox.interfaces.FileKey;
import net.nosial.socialbox.files.SocialboxFileFormat;
import net.nosial.socialbox.files.archive.ArchiveFile;
import net.nosial.socialbox.files.archive.ArchiveOptions;
import net.nosial.socialbox.files.archive.ArchiveRecord;
import net.nosial.socialbox.files.archive.ArchiveSet;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.portable.MailFileInterface;
import net.nosial.socialbox.objects.updates.UpdatePage;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class LocalHistory implements EventListenerInterface, Closeable
{
    private static final String CURSORS = "cursors.sbx";
    private static final String CURSORS_MIME = SocialboxFileFormat.OBJECT_PREFIX + "history-cursors";
    private static final String STATE_MIME = SocialboxFileFormat.OBJECT_PREFIX + "history-state";
    private static final String MAIL_MARK = "mail";
    private static final String SEQ_MARK = "seq:";
    private static final String SET_ASIDE = "set-aside";
    private static final long RETRY_INTERVAL = 15_000L;
    private static final Logger LOGGER = Logger.getLogger(LocalHistory.class.getName());
    public static final String MAIL = "mail";

    private final SocialboxClient client;
    private final Path directory;
    private final Map<String, ArchiveSet> open;
    private final Map<String, Long> cursors;
    private final Map<String, Long> marks;
    private final ScheduledExecutorService flusher;
    private volatile boolean dirty;
    private volatile boolean unlocked;
    private volatile RuntimeException problem;
    private volatile long attempted;
    private volatile Path setAside;

    /**
     * Opens the history of an account in a directory. It opens without the server when the client already knows the
     * archive keys; if a key cannot be had yet, the history still opens, reports why in {@link #getProblem()}, and
     * tries again when it is next used.
     *
     * @param client The account's client.
     * @param directory Where the archives live.
     * @throws IOException If the directory cannot be used.
     */
    public LocalHistory(SocialboxClient client, Path directory) throws IOException
    {
        this.client = client;
        this.directory = directory;
        this.open = new ConcurrentHashMap<>();
        this.cursors = new ConcurrentHashMap<>();
        this.marks = new ConcurrentHashMap<>();
        Files.createDirectories(directory);
        this.unlock();
        this.flusher = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("socialbox-history").factory());
        this.flusher.scheduleWithFixedDelay(() ->
        {
            try
            {
                this.flush();
            }
            catch(RuntimeException e)
            {
                LOGGER.log(Level.WARNING, "The history could not be flushed", e);
            }
        }, 1, 1, TimeUnit.SECONDS);
        client.attachHistory(this);
    }

    /**
     * Makes everything kept so far durable, then saves the cursors and positions that depend on it. Runs once a
     * second by itself; call it to be sure now.
     */
    public synchronized void flush()
    {
        if(!this.dirty || !this.unlocked)
        {
            return;
        }

        for(Map.Entry<String, ArchiveSet> archive : this.open.entrySet())
        {
            archive.getValue().flush();
            // The newest sequence number is remembered beside the cursors, an archive found shorter later was rolled back
            this.marks.put(SEQ_MARK + archive.getKey(), archive.getValue().getLastSeq());
        }

        this.saveCursors();
        this.dirty = false;
    }

    /**
     * Returns the directory the archives live in.
     *
     * @return The directory.
     */
    public Path getDirectory()
    {
        return this.directory;
    }

    /**
     * Returns the cursors to open an update stream with, so it resumes where the history left off.
     *
     * @return The cursors by stream.
     */
    public Map<String, Long> getCursors()
    {
        return new HashMap<>(this.cursors);
    }

    /**
     * Opens an update stream that resumes from the history's cursors and feeds the history. The history and the given
     * listeners are attached before the stream starts, so none of them misses the first pages.
     *
     * @param listeners Further listeners, called after the history has stored each page.
     * @return The started stream.
     */
    public UpdateStream follow(EventListenerInterface... listeners)
    {
        // Without its keys the history cannot keep anything. The stream starts with what is new and the history stays
        // out of it, so its saved cursors still point at what it lacks and the next start fetches it
        boolean keeping = this.unlock();
        Map<String, Long> streams = new LinkedHashMap<>();
        for(String stream : UpdateStream.ownStreams(this.client))
        {
            streams.put(stream, keeping ? this.cursors.getOrDefault(stream, 0L) : null);
        }

        if(keeping)
        {
            this.cursors.forEach(streams::putIfAbsent);
        }

        UpdateStream stream = new UpdateStream(this.client, streams);
        if(keeping)
        {
            stream.addListener(this);
        }
        for(EventListenerInterface listener : listeners)
        {
            stream.addListener(listener);
        }

        stream.start();
        return stream;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void onEvent(Event event)
    {
        // Account events arrive as pages too
    }

    /**
     * Appends a page's items to its stream's archive and moves the stream's cursor.
     *
     * @param page The page.
     */
    @Override
    public synchronized void onUpdate(UpdatePage page)
    {
        if(!this.unlocked)
        {
            // Not kept, and the saved cursors stay behind it, so the page is delivered again once the history opens
            return;
        }

        long kept = this.cursors.getOrDefault(page.stream(), 0L);
        if(page.items().isEmpty() && page.cursor() == kept)
        {
            return;
        }

        if(!page.reset() && page.cursor() <= kept)
        {
            // A page delivered again is already kept, so it never doubles the archive
            return;
        }

        ArchiveSet archive = this.archive(page.stream());
        long seq = page.after();
        for(Object item : page.items())
        {
            seq++;
            archive.append(toRecord(page.stream(), seq, item));
        }

        this.cursors.put(page.stream(), page.cursor());
        this.dirty = true;
    }

    /**
     * {@inheritDoc}
     * <p>
     * The stream's position is no longer covered by the server. What the archive kept stays, and the stream continues
     * from where the server stands now (the follower reloads it from there).
     */
    @Override
    public synchronized void onReset(String stream)
    {
        this.cursors.remove(stream);
        this.dirty = true;
    }

    /**
     * Appends an object to an archive directly, for what does not come through the update stream (for example mail
     * opened and verified, or an exported conversation).
     *
     * @param name The archive.
     * @param record The record.
     * @return Its sequence number.
     */
    public synchronized long append(String name, ArchiveRecord record)
    {
        long seq = this.archive(name).append(record);
        this.dirty = true;
        return seq;
    }

    /**
     * Returns an archive of this history for reading and searching.
     *
     * @param name The archive, usually a stream ({@code inbox}, {@code direct}, a space's address).
     * @return The archive.
     */
    public ArchiveSet archive(String name)
    {
        this.requireUnlocked();
        return this.open.computeIfAbsent(fileName(name), file ->
        {
            try
            {
                // Every part opens with the archive key of its own generation; new parts get the newest
                ArchiveSet archive = ArchiveSet.open(this.directory, file, ArchiveOptions.of(name, List.of(this.lock())), header ->
                        this.client.archiveKeyFor(FileFormat.secretIds(header)));
                Long remembered = this.marks.get(SEQ_MARK + file);
                if(remembered != null && archive.getLastSeq() < remembered)
                {
                    archive.close();
                    throw new VerificationException(VerificationException.Reason.INTEGRITY,
                            "The archive " + name + " is shorter than this device left it: it was rolled back or damaged");
                }

                return archive;
            }
            catch(IOException e)
            {
                throw new UncheckedIOException("Failed to open the archive " + name, e);
            }
        });
    }

    /**
     * Returns whether this device kept any record of an archive that is not deleted. Reads at most the newest blocks;
     * an archive never written to is not created by asking.
     *
     * @param name The archive, usually a space's address.
     * @return True if it holds at least one live record.
     */
    public boolean has(String name)
    {
        if(!Files.exists(ArchiveSet.partPath(this.directory, fileName(name), 1)))
        {
            return false;
        }

        this.flush();
        return this.archive(name).latest().iterator().hasNext();
    }

    /**
     * Returns the archives of this history.
     *
     * @return The archive names, as stored.
     * @throws IOException If listing fails.
     */
    public List<String> list() throws IOException
    {
        List<String> names = new ArrayList<>();
        for(String file : ArchiveSet.list(this.directory))
        {
            String name = nameOf(file);
            if(name != null)
            {
                names.add(name);
            }
        }

        return names;
    }

    /**
     * Exports an archive as a portable archive locked with a password (or in the clear), for keeping elsewhere or
     * handing to another application.
     *
     * @param name The archive.
     * @param target The directory to write the export into.
     * @param password The password, null for no encryption.
     * @return The exported archive's name in the target directory.
     * @throws IOException If writing fails.
     */
    public String export(String name, Path target, String password) throws IOException
    {
        return this.export(name, target, password, false);
    }

    /**
     * Exports an archive as a portable archive with only the newest version of each record, deletions left out and
     * blobs included. It is locked with a password, or in the clear.
     *
     * @param name The archive.
     * @param target The directory to write the export into.
     * @param password The password, null for no encryption.
     * @param replace Whether to replace an export of the same name; otherwise one that exists is refused.
     * @return The exported archive's name in the target directory.
     * @throws IOException If writing fails, or the export exists and is not to be replaced.
     */
    public String export(String name, Path target, String password, boolean replace) throws IOException
    {
        String file = fileName(name);
        if(target.toAbsolutePath().normalize().equals(this.directory.toAbsolutePath().normalize()))
        {
            throw new IllegalArgumentException("Export into another directory than the history's own");
        }

        this.flush();
        List<FileKey> locks = password == null ? List.of() : List.of(FileKey.password(password));
        ArchiveSet.copyLatest(this.archive(name), target, file, ArchiveOptions.of(name, locks), replace);
        return file;
    }

    // Mail

    /**
     * Keeps the mail that arrived since the last call. Each message is stored as its portable file, then the server is
     * told this device has it (so it may let it go after the account's retention). Blocks; call it after syncing.
     *
     * @param attachments Whether to embed the attachments' bytes too.
     * @return The number of messages kept.
     */
    public synchronized int keepMail(boolean attachments)
    {
        this.client.inbox().setArchived(this.marks.getOrDefault(MAIL_MARK, 0L));
        ArchiveSet archive = this.archive(MAIL);
        // Attachments are kept beside the message as blobs, never inside it; the server is told only once they are durable
        int kept = this.client.inbox().archive(file ->
        {
            List<Blobs.Source> blobs = new ArrayList<>();
            for(var embedded : file.files())
            {
                blobs.add(Blobs.Source.of(embedded.reference().fileUuid().toString(), embedded.reference().contentType(),
                        embedded.data()));
            }

            archive.append(new ArchiveRecord(file.stamp().deliveryUuid().toString(), 0, MAIL, file.received(), false,
                    file.withFiles(List.of()).toBytes((String) null)), blobs);
        }, attachments, () ->
        {
            this.dirty = true;
            this.flush();
        });
        this.marks.put(MAIL_MARK, this.client.inbox().getArchived());
        this.dirty = true;
        this.flush();
        return kept;
    }

    /**
     * Returns a kept message.
     *
     * @param deliveryUuid The delivery.
     * @return The file, or null if this device did not keep it (or forgot it).
     */
    public MailFileInterface mail(UUID deliveryUuid)
    {
        ArchiveRecord record = this.archive(MAIL).get(deliveryUuid.toString());
        return record == null || record.deleted() ? null : MailFileInterface.fromBytes(record.object(), null);
    }

    /**
     * Returns every kept message, newest last change winning, deleted ones left out. Each is decoded as it is read.
     *
     * @return The files.
     */
    public List<MailFileInterface> mail()
    {
        List<MailFileInterface> files = new ArrayList<>();
        for(ArchiveRecord record : this.archive(MAIL).latest())
        {
            files.add(MailFileInterface.fromBytes(record.object(), null));
        }

        return files;
    }

    /**
     * Opens an attachment kept with a message (by {@code keepMail(true)}), as a stream checked while it is read.
     *
     * @param deliveryUuid The message's delivery.
     * @param fileUuid The attachment's file.
     * @return The stream, or null if it was not kept.
     */
    public InputStream mailAttachment(UUID deliveryUuid, UUID fileUuid)
    {
        ArchiveSet archive = this.archive(MAIL);
        ArchiveRecord record = archive.get(deliveryUuid.toString());
        if(record == null || record.deleted())
        {
            return null;
        }

        for(var blob : record.blobs())
        {
            if(blob.name().equals(fileUuid.toString()))
            {
                return archive.openBlob(blob);
            }
        }

        return null;
    }

    /**
     * Forgets a kept message (the user deleted it), so it no longer shows; the archive keeps a deletion record.
     *
     * @param deliveryUuid The delivery.
     */
    public void forgetMail(UUID deliveryUuid)
    {
        this.forget(MAIL, deliveryUuid.toString());
    }

    // Handing history over between the account's devices

    /**
     * The sync collection of requests for kept history. A late device asks, and another device of the account answers.
     */
    public static final String HANDOFF = FunctionSet.INBOX.collection("handoff");

    private static final long HANDOFF_LIFETIME = 7L * 24 * 3600 * 1000;

    /**
     * Asks the account's other devices for messages the server let go before this device kept them. The request is a
     * sealed sync record; a device that kept them answers with an archive in the account's own files, locked under the
     * account's archive key, so no server reads either.
     *
     * @param deliveryUuids The deliveries this device lacks.
     */
    public void requestMail(List<UUID> deliveryUuids)
    {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("session", this.sessionId());
        request.put("archive", MAIL);
        request.put("keys", deliveryUuids.stream().map(UUID::toString).toList());
        request.put("created", System.currentTimeMillis());
        this.client.sync().put(HANDOFF, Uuids.generate().toString(), Codec.encode(Encoding.MSGPACK, request));
    }

    /**
     * Answers the account's other devices that asked for kept history this device has. The records they lack (blobs
     * included) go into an archive locked under the account's archive key, uploaded to the account's own files, and the
     * request points at it. Requests nobody answered for a week are dropped.
     *
     * @return The requests answered.
     */
    public int answerHandoffs()
    {
        int answered = 0;
        for(Map.Entry<String, byte[]> record : this.client.sync().getAll(HANDOFF).entrySet())
        {
            Map<?, ?> request = Codec.decode(Encoding.MSGPACK, record.getValue(), Map.class);
            if(request == null || request.get("file") != null || this.sessionId().equals(request.get("session")))
            {
                continue;
            }

            if(request.get("created") instanceof Number created && System.currentTimeMillis() - created.longValue() > HANDOFF_LIFETIME)
            {
                this.client.sync().delete(HANDOFF, record.getKey());
                continue;
            }

            String name = String.valueOf(request.get("archive"));
            if(!(request.get("keys") instanceof List<?> keys) || !Files.exists(ArchiveSet.partPath(this.directory, fileName(name), 1)))
            {
                continue;
            }

            ArchiveSet source = this.archive(name);
            List<ArchiveRecord> found = new ArrayList<>();
            for(Object key : keys)
            {
                ArchiveRecord kept = source.get(String.valueOf(key));
                if(kept != null && !kept.deleted())
                {
                    found.add(kept);
                }
            }

            if(found.isEmpty())
            {
                continue;
            }

            Path temporary = null;
            try
            {
                temporary = Files.createTempDirectory("socialbox-handoff");
                try(ArchiveSet handoff = ArchiveSet.open(temporary, "handoff", ArchiveOptions.of(name, List.of(this.lock())),
                        header -> this.client.archiveKeyFor(FileFormat.secretIds(header))))
                {
                    for(ArchiveRecord kept : found)
                    {
                        List<Blobs.Source> blobs = new ArrayList<>();
                        for(var blob : kept.blobs())
                        {
                            blobs.add(new Blobs.Source(blob.name(), blob.contentType(), blob.size(), () -> source.openBlob(blob)));
                        }

                        handoff.append(new ArchiveRecord(kept.key(), 0, kept.type(), kept.time(), false, kept.object()), blobs);
                    }
                }

                var file = this.client.files().upload(ArchiveSet.partPath(temporary, "handoff", 1), "history-handoff" + ArchiveSet.EXTENSION,
                        "application/octet-stream", null);
                Map<String, Object> answer = new LinkedHashMap<>();
                request.forEach((key, value) -> answer.put(String.valueOf(key), value));
                answer.put("file", Codec.toMap(file.reference()));
                this.client.sync().put(HANDOFF, record.getKey(), Codec.encode(Encoding.MSGPACK, answer));
                answered++;
            }
            catch(IOException e)
            {
                throw new UncheckedIOException(e);
            }
            finally
            {
                deleteTree(temporary);
            }
        }

        return answered;
    }

    /**
     * Takes in what the account's other devices handed over for this device's requests. Their records join this
     * device's archives, and the temporary file and the request are deleted.
     *
     * @return The records taken in.
     */
    public int completeHandoffs()
    {
        int taken = 0;
        for(Map.Entry<String, byte[]> record : this.client.sync().getAll(HANDOFF).entrySet())
        {
            Map<?, ?> request = Codec.decode(Encoding.MSGPACK, record.getValue(), Map.class);
            if(request == null || !this.sessionId().equals(request.get("session")) || request.get("file") == null)
            {
                continue;
            }

            var reference = Codec.convert(request.get("file"), FileReference.class);
            Path temporary = null;
            try
            {
                temporary = Files.createTempDirectory("socialbox-handoff");
                this.client.files().download(reference, ArchiveSet.partPath(temporary, "handoff", 1));
                ArchiveSet target = this.archive(String.valueOf(request.get("archive")));
                try(ArchiveSet handoff = ArchiveSet.read(temporary, "handoff", header ->
                        this.client.archiveKeyFor(FileFormat.secretIds(header))))
                {
                    for(ArchiveRecord kept : handoff.latest())
                    {
                        List<Blobs.Source> blobs = new ArrayList<>();
                        for(var blob : kept.blobs())
                        {
                            blobs.add(new Blobs.Source(blob.name(), blob.contentType(), blob.size(), () -> handoff.openBlob(blob)));
                        }

                        synchronized(this)
                        {
                            target.append(new ArchiveRecord(kept.key(), 0, kept.type(), kept.time(), false, kept.object()), blobs);
                            this.dirty = true;
                        }

                        taken++;
                    }
                }

                this.flush();
                var entry = this.client.files().getEntry(reference.host(), reference.fileUuid());
                this.client.files().delete(List.of(reference.fileUuid()));
                if(entry != null)
                {
                    this.client.files().deleteEntry(entry);
                }

                this.client.sync().delete(HANDOFF, record.getKey());
            }
            catch(IOException e)
            {
                throw new UncheckedIOException(e);
            }
            finally
            {
                deleteTree(temporary);
            }
        }

        return taken;
    }

    private String sessionId()
    {
        return String.valueOf(this.client.getIdentityKeyPair().publicKey());
    }

    private static void deleteTree(Path directory)
    {
        if(directory == null)
        {
            return;
        }

        try(var files = Files.walk(directory))
        {
            for(Path path : files.sorted(Comparator.reverseOrder()).toList())
            {
                Files.deleteIfExists(path);
            }
        }
        catch(IOException ignored)
        {
            // A temporary directory left behind
        }
    }

    // Spaces and other content

    /**
     * Keeps an object an application showed, for example a chat message or a board post, so it can be shown again once
     * the server has removed it. Keeping the same key again supersedes the older copy (an edit); pass the object's
     * original time so pages stay in order.
     *
     * @param name The archive, usually the space's address.
     * @param key The object's key (its UUID).
     * @param time When the object was made (ms).
     * @param object The object, encoded as msgpack.
     */
    public synchronized void keep(String name, String key, long time, Object object)
    {
        this.archive(name).append(new ArchiveRecord(key, 0, name, time, false, Codec.encode(Encoding.MSGPACK, object)));
        this.dirty = true;
    }

    /**
     * Forgets a kept object (deleted or removed by moderation), so it no longer shows.
     *
     * @param name The archive.
     * @param key The object's key.
     */
    public synchronized void forget(String name, String key)
    {
        ArchiveSet archive = this.archive(name);
        ArchiveRecord kept = archive.get(key);
        archive.append(new ArchiveRecord(key, 0, name, kept == null ? System.currentTimeMillis() : kept.time(), true, new byte[0]));
        this.dirty = true;
    }

    /**
     * Returns a kept object.
     *
     * @param name The archive.
     * @param key The key.
     * @param type The object's type.
     * @param <T> The type.
     * @return The object, or null if not kept or forgotten.
     */
    public <T> T get(String name, String key, Class<T> type)
    {
        ArchiveRecord record = this.archive(name).get(key);
        return record == null || record.deleted() ? null : Codec.decode(Encoding.MSGPACK, record.object(), type);
    }

    /**
     * Returns a page of kept objects older than a time, newest first, for the older history of a chat or board. It
     * reads the archive a block at a time and holds only the page, so it stays light on archives of any size.
     *
     * @param name The archive.
     * @param before Only objects made before this time (ms); {@link Long#MAX_VALUE} for the newest.
     * @param limit The page size.
     * @param type The objects' type.
     * @param <T> The type.
     * @return The objects, newest first.
     */
    public <T> List<T> before(String name, long before, int limit, Class<T> type)
    {
        if(limit <= 0 || !Files.exists(this.directory.resolve(fileName(name) + ArchiveSet.EXTENSION)))
        {
            return List.of();
        }

        List<T> objects = new ArrayList<>();
        for(ArchiveRecord record : this.archive(name).before(before, limit))
        {
            objects.add(Codec.decode(Encoding.MSGPACK, record.object(), type));
        }

        return objects;
    }

    // State

    /**
     * Saves a small state object beside the archives, locked under the archive key, replacing the previous one.
     *
     * @param name The state's name.
     * @param state The object.
     * @throws IOException If it cannot be written.
     */
    public void saveState(String name, Object state) throws IOException
    {
        this.requireUnlocked();
        // Written beside its path, synced, then moved into place
        SocialboxFileFormat.of(STATE_MIME, null, state, null).save(this.directory.resolve("state-" + fileName(name) + SocialboxFileFormat.OBJECT_EXTENSION),
                List.of(this.lock()));
    }

    /**
     * Loads a state object saved with {@link #saveState}.
     *
     * @param name The state's name.
     * @param type Its type.
     * @param <T> The type.
     * @return The object, or null if none was saved.
     * @throws IOException If it cannot be read or does not open with this account's keys.
     */
    public <T> T loadState(String name, Class<T> type) throws IOException
    {
        Path file = this.directory.resolve("state-" + fileName(name) + SocialboxFileFormat.OBJECT_EXTENSION);
        if(!Files.exists(file))
        {
            return null;
        }

        this.requireUnlocked();
        byte[] bytes = Files.readAllBytes(file);
        FileKey key = this.client.archiveKeyFor(FileFormat.secretIds(SocialboxFileFormat.peek(bytes)));
        return SocialboxFileFormat.fromBytes(bytes, key).require(STATE_MIME).object(type);
    }

    /**
     * Writes everything buffered and closes the archives.
     *
     * @throws IOException If closing fails.
     */
    @Override
    public void close() throws IOException
    {
        this.flusher.shutdownNow();
        this.dirty = true;
        this.flush();
        IOException failure = null;
        for(ArchiveSet archive : this.open.values())
        {
            try
            {
                archive.close();
            }
            catch(IOException e)
            {
                failure = e;
            }
        }

        this.open.clear();
        this.client.detachHistory(this);
        if(failure != null)
        {
            throw failure;
        }
    }

    // Keys and cursors

    /**
     * Returns whether the history is open with its keys, so its cursors are loaded (or it is new) and it can keep and
     * read records.
     *
     * @return True if it can be used.
     */
    public boolean isUnlocked()
    {
        return this.unlocked;
    }

    /**
     * Returns why the history could not be opened with its keys, for the application to show. For example the server
     * could not be reached to fetch an archive key this session does not know yet, or this session was left out of the
     * account's generation and no key is known. Cleared once the history opens.
     *
     * @return The problem, or null if there is none.
     */
    public RuntimeException getProblem()
    {
        return this.problem;
    }

    /**
     * Returns where this history's previous set was moved when it was set aside on opening, because none of the
     * account's keys this session can have opened it. The files there are left exactly as they were, so they can be
     * opened again once the keys are back (for example after the session was included again).
     *
     * @return The directory, or null if nothing was set aside.
     */
    public Path getSetAside()
    {
        return this.setAside;
    }

    /**
     * Opens the history with its keys now if it is not yet open, asking the server only for a key this session does
     * not know.
     *
     * @return True if the history is open with its keys.
     */
    public boolean unlock()
    {
        return this.unlock(true);
    }

    private synchronized boolean unlock(boolean force)
    {
        if(this.unlocked)
        {
            return true;
        }

        long now = System.currentTimeMillis();
        if(!force && now - this.attempted < RETRY_INTERVAL)
        {
            return false;
        }

        this.attempted = now;
        try
        {
            this.openSet();
            this.unlocked = true;
            this.problem = null;
            return true;
        }
        catch(RuntimeException e)
        {
            this.problem = e;
            LOGGER.log(Level.WARNING, "The local history cannot be opened yet; it is tried again when next used", e);
            return false;
        }
    }

    /**
     * Throws why the history cannot be used, after trying again if the last attempt is a while ago.
     */
    private void requireUnlocked()
    {
        if(!this.unlocked && !this.unlock(false))
        {
            RuntimeException cause = this.problem;
            throw cause != null ? cause : new IllegalStateException("The local history is not open");
        }
    }

    /**
     * Loads the cursors with the account's archive key, recovering what can be recovered. A damaged cursors file is
     * kept aside and the streams are read again; a set none of the account's keys opens is set aside whole.
     */
    private void openSet()
    {
        Path file = this.directory.resolve(CURSORS);
        if(!Files.exists(file))
        {
            return;
        }

        byte[] bytes;
        List<String> ids;
        try
        {
            bytes = Files.readAllBytes(file);
            ids = FileFormat.secretIds(SocialboxFileFormat.peek(bytes));
        }
        catch(IOException | RuntimeException e)
        {
            this.recoverCursors(file, e);
            return;
        }

        FileKey key;
        try
        {
            key = this.client.archiveKeyFor(ids);
        }
        catch(VerificationException e)
        {
            if(e.getReason() != VerificationException.Reason.SESSION_EXCLUDED)
            {
                throw e;
            }

            this.setAside("this session was left out of the generation that locks it", e);
            return;
        }

        if(key == null)
        {
            this.setAside("it is locked by keys that are not this account's", null);
            return;
        }

        Cursors stored;
        try
        {
            stored = SocialboxFileFormat.fromBytes(bytes, key).require(CURSORS_MIME).object(Cursors.class);
        }
        catch(RuntimeException e)
        {
            // The key is the right one by its id, so if the archives open with the same keys only the cursors are
            // damaged
            if(this.archivesOpen())
            {
                this.recoverCursors(file, e);
            }
            else
            {
                this.setAside("it does not open with this account's archive key", e);
            }

            return;
        }

        if(stored != null && stored.cursors() != null)
        {
            this.cursors.putAll(stored.cursors());
        }

        if(stored != null && stored.marks() != null)
        {
            this.marks.putAll(stored.marks());
        }
    }

    /**
     * Returns whether the archives of this history open with the account's keys (true when there are none).
     */
    private boolean archivesOpen()
    {
        List<String> names;
        try
        {
            names = ArchiveSet.list(this.directory);
        }
        catch(IOException e)
        {
            return true;
        }

        if(names.isEmpty())
        {
            return true;
        }

        for(String name : names)
        {
            try(ArchiveSet archive = ArchiveSet.read(this.directory, name, header -> this.client.archiveKeyFor(FileFormat.secretIds(header))))
            {
                archive.getLastSeq();
                return true;
            }
            catch(IOException | RuntimeException ignored)
            {
                // Tried with the next one
            }
        }

        return false;
    }

    /**
     * Keeps a damaged cursors file aside and starts the streams over. What they deliver again supersedes the records of
     * the same keys, so the archives gain nothing twice that has a UUID, and lose nothing.
     */
    private void recoverCursors(Path file, Exception cause)
    {
        Path kept = this.directory.resolve(CURSORS + ".damaged-" + System.currentTimeMillis());
        try
        {
            Files.move(file, kept);
        }
        catch(IOException e)
        {
            throw new UncheckedIOException("The damaged history cursors could not be moved aside", e);
        }

        this.cursors.clear();
        this.marks.clear();
        LOGGER.log(Level.WARNING, "The history cursors were damaged; kept as " + kept.getFileName() +
                ", the streams are read again from the start", cause);
    }

    /**
     * Moves every file of the current set into {@code set-aside/<time>/}, untouched, and starts a new set. Refuses (by
     * throwing) when no archive key is known to lock the new set with, leaving everything in place.
     */
    private void setAside(String reason, RuntimeException cause)
    {
        // Throws if there is nothing to lock a new set with, and then nothing is moved
        this.client.archiveLock();
        Path target = this.directory.resolve(SET_ASIDE).resolve(System.currentTimeMillis() + "-" + Uuids.generate()
                .toString().substring(0, 8));
        try
        {
            Files.createDirectories(target);
            try(var files = Files.list(this.directory))
            {
                for(Path path : files.filter(Files::isRegularFile).toList())
                {
                    Files.move(path, target.resolve(path.getFileName()));
                }
            }
        }
        catch(IOException e)
        {
            throw new UncheckedIOException("The unreadable history could not be set aside", e);
        }

        this.cursors.clear();
        this.marks.clear();
        this.setAside = target;
        LOGGER.log(Level.WARNING, "The local history was set aside to " + target + " because " + reason +
                "; a new history was started", cause);
    }

    /**
     * Returns the lock new archive parts get, which is the newest archive key the client knows.
     */
    private FileKey lock()
    {
        return this.client.archiveLock();
    }

    private synchronized void saveCursors()
    {
        if(!this.unlocked)
        {
            // Never written over the cursors of a set that is not open
            return;
        }

        try
        {
            SocialboxFileFormat.of(CURSORS_MIME, null, new Cursors(new HashMap<>(this.cursors), new HashMap<>(this.marks)), null)
                    .save(this.directory.resolve(CURSORS), List.of(this.lock()));
        }
        catch(IOException e)
        {
            throw new UncheckedIOException("Failed to save the history cursors", e);
        }
    }

    /**
     * The cursors file's object.
     *
     * @param cursors The cursors by stream.
     * @param marks How far other kept content reached (for example the mailbox position kept), by name.
     */
    public record Cursors(Map<String, Long> cursors, Map<String, Long> marks)
    {
    }

    // Records

    /**
     * Turns an update item into an archive record, keyed by the item's UUID where it has one, otherwise by its position
     * in the stream.
     */
    private static ArchiveRecord toRecord(String stream, long seq, Object item)
    {
        String key = null;
        long time = System.currentTimeMillis();
        boolean deleted = false;
        if(item instanceof Map<?, ?> map)
        {
            for(String field : List.of("item_uuid", "message_uuid", "event_uuid", "record_uuid", "file_uuid", "uuid"))
            {
                if(map.get(field) != null)
                {
                    key = String.valueOf(map.get(field));
                    break;
                }
            }

            for(String field : List.of("received", "created", "time", "updated"))
            {
                if(map.get(field) instanceof Number number)
                {
                    time = number.longValue();
                    break;
                }
            }

            deleted = Boolean.TRUE.equals(map.get("deleted"));
        }

        return new ArchiveRecord(key == null ? stream + "#" + seq : key, 0, stream, time, deleted, Codec.encode(Encoding.MSGPACK, item));
    }

    /**
     * Returns the file name of an archive. It is the stream's name with every character outside
     * {@code A-Z a-z 0-9 @ . + -} written as {@code _} and the two hexadecimal digits of each of its UTF-8 bytes.
     * Different names never share a file. For example, {@code !tech@coffee.com} is {@code _21tech@coffee.com} and
     * {@code #tech@coffee.com} is {@code _23tech@coffee.com}.
     *
     * @param name The archive's name.
     * @return The file name.
     */
    public static String fileName(String name)
    {
        StringBuilder file = new StringBuilder(name.length() + 8);
        for(byte value : name.getBytes(StandardCharsets.UTF_8))
        {
            char c = (char) (value & 0xff);
            if((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '@' || c == '.' || c == '+' || c == '-')
            {
                file.append(c);
            }
            else
            {
                file.append('_').append(HexFormat.of().toHexDigits(value));
            }
        }

        return file.toString();
    }

    /**
     * Returns the archive name a file name stands for, the inverse of {@link #fileName(String)}.
     *
     * @param file The file name, without its extension.
     * @return The name, or null if the file name is not one {@link #fileName(String)} makes.
     */
    public static String nameOf(String file)
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(file.length());
        for(int i = 0; i < file.length(); i++)
        {
            char c = file.charAt(i);
            if(c != '_')
            {
                bytes.write(c);
                continue;
            }

            if(i + 2 >= file.length() || !HexFormat.isHexDigit(file.charAt(i + 1)) ||
                    !HexFormat.isHexDigit(file.charAt(i + 2)))
            {
                return null;
            }

            bytes.write(HexFormat.fromHexDigits(file, i + 1, i + 3));
            i += 2;
        }

        String name = bytes.toString(StandardCharsets.UTF_8);
        return fileName(name).equals(file) ? name : null;
    }

    /**
     * Returns whether a directory holds archives of this type.
     *
     * @param directory The directory.
     * @return True if it has any archive.
     */
    public static boolean hasHistory(Path directory)
    {
        try(var files = Files.list(directory))
        {
            return files.anyMatch(ArchiveFile::isArchive);
        }
        catch(IOException e)
        {
            return false;
        }
    }
}
