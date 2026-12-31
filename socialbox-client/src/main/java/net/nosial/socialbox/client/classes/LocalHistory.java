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

package net.nosial.socialbox.client.classes;

import net.nosial.socialbox.objects.spaces.SealedRecord;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.portable.AuthorProof;
import net.nosial.socialbox.client.objects.KeptAccount;
import net.nosial.socialbox.classes.UpdateStreams;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.interfaces.EventListenerInterface;
import net.nosial.socialbox.enums.Encoding;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.client.methods.ChatsMethods;
import net.nosial.socialbox.client.methods.InboxMethods;
import net.nosial.socialbox.files.Blobs;
import net.nosial.socialbox.files.FileFormat;
import net.nosial.socialbox.interfaces.FileKey;
import net.nosial.socialbox.files.SocialboxFileFormat;
import net.nosial.socialbox.files.archive.ArchiveOptions;
import net.nosial.socialbox.files.archive.ArchiveRecord;
import net.nosial.socialbox.files.archive.ArchiveSet;
import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.chats.ChatEnvelope;
import net.nosial.socialbox.objects.chats.KeptDirectEvent;
import net.nosial.socialbox.objects.files.FileReference;
import net.nosial.socialbox.objects.portable.MailFileInterface;
import net.nosial.socialbox.objects.updates.UpdateCursor;
import net.nosial.socialbox.objects.updates.UpdatePage;

import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.Set;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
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
    private static final String AUTHORS = "authors";
    private static final String ACCOUNT = "account.sbx";
    private static final String ACCOUNT_MIME = SocialboxFileFormat.OBJECT_PREFIX + "account";
    private static final String CURSORS_MIME = SocialboxFileFormat.OBJECT_PREFIX + "history-cursors";
    private static final String STATE_MIME = SocialboxFileFormat.OBJECT_PREFIX + "history-state";
    private static final String MAIL_MARK = "mail";
    private static final String ARRIVALS_MARK = "arrivals";
    private static final String DIRECT_ARRIVALS_MARK = "direct-arrivals";
    private static final String SEALED_DIRECT_MARK = "direct-sealed";
    private static final String SEQ_MARK = "seq:";
    private static final String SET_ASIDE = "set-aside";
    private static final long RETRY_INTERVAL = 15_000L;
    private static final Logger LOGGER = Logger.getLogger(LocalHistory.class.getName());
    public static final String HANDOFF = FunctionSet.INBOX.collection("handoff");
    private static final long HANDOFF_LIFETIME = 7L * 24 * 3600 * 1000;
    public static final String MAIL = "mail";


    private final SocialboxClient client;
    private final Map<String, String> authors = new ConcurrentHashMap<>();
    private final Path directory;
    private final Map<String, ArchiveSet> open;
    private final Map<String, Long> cursors;
    private final Map<String, Long> marks;
    private final Set<String> askedArrivals = ConcurrentHashMap.newKeySet();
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

    @Override
    public void onEvent(Event event)
    {
        // Account events arrive as pages too
    }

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
            archive.append(UpdateStreams.DIRECT.equals(page.stream()) ? this.directRecord(this.client.chats().openDirect(Codec.convert(item, ChatEnvelope.class))) : toRecord(page.stream(), seq, item));
        }

        this.cursors.put(page.stream(), page.cursor());
        this.dirty = true;
    }

    @Override
    public synchronized void onReset(String stream)
    {
        this.cursors.remove(stream);
        if(UpdateStreams.DIRECT.equals(stream))
        {
            this.marks.put(DIRECT_ARRIVALS_MARK, System.currentTimeMillis());
        }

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
     * Forgets a kept message (the user deleted it), so it no longer shows; the archive keeps a deletion record.
     *
     * @param deliveryUuid The delivery.
     */
    public void forgetMail(UUID deliveryUuid)
    {
        this.forget(MAIL, deliveryUuid.toString());
    }

    /**
     * Checks this device's kept mail against the account's arrival ledger (inbox section 4.2). A delivery another device
     * kept, of a day after this device started keeping mail, that this device neither kept nor saw deleted was hidden
     * from it by its server, since a server lets mail go only once every device kept it. Those are asked for from the
     * account's other devices, once each, and reported. Ledger days past the account's retention are dropped. It keeps
     * the mail that arrived first, after reading the ledger, so whatever the ledger names arrived before this device
     * synced.
     *
     * @param attachments Whether to embed the attachments of the mail it keeps.
     * @throws VerificationException With INBOX_WITHHELD naming the hidden deliveries, after asking for them.
     */
    public synchronized void checkArrivals(boolean attachments)
    {
        long now = System.currentTimeMillis();
        long since = this.marks.computeIfAbsent(ARRIVALS_MARK, name -> now);
        if(since == now)
        {
            this.dirty = true;
            this.flush();
        }

        long retention = this.client.inbox().getSettings().retention();
        if(retention > 0)
        {
            this.client.inbox().expireArrivals(now - retention - 86_400_000L);
        }

        // The day this device started is partial, so only the days after it are compared
        long firstDay = Long.parseLong(InboxMethods.arrivalDay(since)) + 1;
        Map<Long, List<UUID>> ledger = this.client.inbox().listArrivals();
        this.keepMail(attachments);
        ArchiveSet archive = this.archive(MAIL);
        List<UUID> hidden = new ArrayList<>();
        ledger.forEach((day, deliveries) ->
        {
            if(day >= firstDay)
            {
                deliveries.stream().filter(uuid -> archive.get(uuid.toString()) == null).forEach(hidden::add);
            }
        });
        if(hidden.isEmpty())
        {
            return;
        }

        List<UUID> unasked = hidden.stream().filter(uuid -> this.askedArrivals.add(uuid.toString())).toList();
        if(!unasked.isEmpty())
        {
            this.requestMail(unasked);
        }

        throw new VerificationException(VerificationException.Reason.INBOX_WITHHELD, String.format("%d message(s) another device of this account kept were " +
                "hidden from this device by its server", hidden.size()));
    }

    /**
     * Checks this device's kept direct chats against the account's arrival ledger (chats section 6), as
     * {@link #checkArrivals} does for mail. It first reads the ledger and then the rest of the account's relay, so
     * whatever the ledger names was there for this device to read. Missing events are asked for from the account's other
     * devices, once each, and reported. A device whose position fell below the relay's floor missed events honestly and
     * already asked for them, so only later days count for it. Does nothing if this history keeps no direct chats.
     *
     * @throws VerificationException With CHATS_WITHHELD, after asking for the events.
     */
    public synchronized void checkDirectArrivals()
    {
        if(!this.cursors.containsKey(UpdateStreams.DIRECT))
        {
            return;
        }

        long now = System.currentTimeMillis();
        this.marks.putIfAbsent(DIRECT_ARRIVALS_MARK, now);
        Map<Long, List<String>> ledger = this.client.chats().listArrivals();
        boolean more = true;
        while(more)
        {
            long cursor = this.cursors.getOrDefault(UpdateStreams.DIRECT, 0L);
            UpdatePage page = this.client.updates().poll(List.of(UpdateCursor.of(UpdateStreams.DIRECT, cursor)), null, null).streams().getFirst();
            if(page.reset() || (page.floor() != null && page.floor() > cursor))
            {
                this.marks.put(DIRECT_ARRIVALS_MARK, now);
            }

            this.onUpdate(page);
            more = page.more() && page.cursor() > cursor;
        }

        this.dirty = true;
        this.flush();
        long firstDay = Long.parseLong(InboxMethods.arrivalDay(this.marks.get(DIRECT_ARRIVALS_MARK))) + 1;
        ArchiveSet archive = this.archive(UpdateStreams.DIRECT);
        List<String> hidden = ledger.entrySet().stream().filter(day -> day.getKey() >= firstDay).flatMap(day -> day.getValue().stream())
                .filter(id -> archive.get(id) == null).toList();
        if(hidden.isEmpty())
        {
            return;
        }

        List<String> unasked = hidden.stream().filter(this.askedArrivals::add).toList();
        if(!unasked.isEmpty())
        {
            this.client.chats().requestEvents(unasked);
        }

        throw new VerificationException(VerificationException.Reason.CHATS_WITHHELD, String.format("%d direct chat event(s) another device of this account " +
                "received were hidden from this device by its server", hidden.size()));
    }

    /**
     * Keeps direct chat events another device of the account handed over.
     *
     * @param events The events.
     */
    public synchronized void keepDirect(List<KeptDirectEvent> events)
    {
        if(!this.unlocked)
        {
            return;
        }

        ArchiveSet archive = this.archive(UpdateStreams.DIRECT);
        events.stream().filter(event -> archive.get(ChatsMethods.arrivalId(event.envelope())) == null).forEach(event -> archive.append(this.directRecord(event)));
        this.dirty = true;
    }

    /**
     * Opens the direct chat events this history still keeps sealed, before their keys are deleted.
     */
    public synchronized void openSealedDirect()
    {
        if(!this.unlocked || !this.marks.containsKey(SEALED_DIRECT_MARK))
        {
            return;
        }

        this.marks.remove(SEALED_DIRECT_MARK);
        ArchiveSet archive = this.archive(UpdateStreams.DIRECT);
        for(ArchiveRecord kept : archive.latest())
        {
            KeptDirectEvent event = kept.deleted() ? null : Codec.decode(Encoding.MSGPACK, kept.object(), KeptDirectEvent.class);
            if(event == null || event.event() != null)
            {
                continue;
            }

            KeptDirectEvent opened = this.client.chats().openDirect(event.envelope());
            if(opened.event() != null)
            {
                archive.append(this.directRecord(opened));
            }
        }

        this.dirty = true;
    }

    /**
     * Returns a record for a direct chat event, for appending to the direct archive. If the event is sealed, it marks
     * that this history has sealed events.
     *
     * @param event The event.
     * @return The record.
     */
    private ArchiveRecord directRecord(KeptDirectEvent event)
    {
        if(event.event() == null)
        {
            this.marks.putIfAbsent(SEALED_DIRECT_MARK, System.currentTimeMillis());
        }

        return new ArchiveRecord(ChatsMethods.arrivalId(event.envelope()), 0, UpdateStreams.DIRECT, System.currentTimeMillis(), false, Codec.encode(Encoding.MSGPACK, event));
    }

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
                // Answered only while the request stands unanswered, so a second answer or a withdrawn request leaves no file behind
                byte[] written = this.client.sync().update(HANDOFF, record.getKey(), current ->
                {
                    Map<?, ?> standing = current == null ? null : Codec.decode(Encoding.MSGPACK, current, Map.class);
                    return standing == null || standing.get("file") != null ? current : Codec.encode(Encoding.MSGPACK, answer);
                });
                if(written == null || !Arrays.equals(written, Codec.encode(Encoding.MSGPACK, answer)))
                {
                    var entry = this.client.files().getEntry(file.reference().host(), file.reference().fileUuid());
                    this.client.files().delete(List.of(file.reference().fileUuid()));
                    if(entry != null)
                    {
                        this.client.files().deleteEntry(entry);
                    }

                    continue;
                }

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
                try
                {
                    this.client.files().download(reference, ArchiveSet.partPath(temporary, "handoff", 1));
                }
                catch(SocialboxException e)
                {
                    if(!e.is(StandardError.NOT_FOUND))
                    {
                        throw e;
                    }

                    // The file is gone for good, and what is still missing is asked for again
                    this.client.sync().delete(HANDOFF, record.getKey());
                    continue;
                }

                ArchiveSet target = this.archive(String.valueOf(request.get("archive")));
                Set<String> asked = request.get("keys") instanceof List<?> keys ? keys.stream().map(String::valueOf).collect(Collectors.toSet()) : Set.of();
                try(ArchiveSet handoff = ArchiveSet.read(temporary, "handoff", header ->
                        this.client.archiveKeyFor(FileFormat.secretIds(header))))
                {
                    for(ArchiveRecord kept : handoff.latest())
                    {
                        // Only what this device asked for and still lacks, so a handoff never replaces what it kept
                        if(!asked.contains(kept.key()) || target.get(kept.key()) != null)
                        {
                            continue;
                        }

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

    /**
     * Returns a string that identifies this device's session, so other devices of the account can hand over kept history
     * to it. It is the public key of this device's identity key pair.
     *
     * @return The session ID.
     */
    private String sessionId()
    {
        return String.valueOf(this.client.getIdentityKeyPair().publicKey());
    }

    /**
     * Deletes a directory and everything in it, ignoring errors. Used for temporary directories.
     *
     * @param directory The directory.
     */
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
     * Keeps the account log of someone whose signature this device checked, so it still checks when that server is gone.
     *
     * @param proof The verified log.
     */
    public void keepAuthor(AuthorProof proof)
    {
        if(!this.unlocked || proof.entries().isEmpty())
        {
            return;
        }

        String address = proof.address().toString();
        String head = HexFormat.of().formatHex(proof.entries().getLast().signature());
        synchronized(this)
        {
            String kept = this.authors.get(address);
            if(kept == null)
            {
                AuthorProof held = this.author(proof.address());
                kept = held == null ? "" : HexFormat.of().formatHex(held.entries().getLast().signature());
            }

            if(!kept.equals(head))
            {
                this.keep(AUTHORS, address, System.currentTimeMillis(), proof);
            }

            this.authors.put(address, head);
        }
    }

    /**
     * Returns the account log kept of an author.
     *
     * @param address The author.
     * @return The log, null if none was kept.
     */
    public AuthorProof author(PeerAddress address)
    {
        return this.unlocked && this.has(AUTHORS) ? this.get(AUTHORS, address.toString(), AuthorProof.class) : null;
    }

    /**
     * Keeps the sealed records of a private space this device does not have yet, whether or not its stream is followed.
     *
     * @param space The space's address.
     * @param records The records as the origin serves them.
     */
    public synchronized void keepRecords(String space, List<SealedRecord> records)
    {
        if(!this.unlocked || records.isEmpty())
        {
            return;
        }

        ArchiveSet archive = this.archive(space);
        for(SealedRecord record : records)
        {
            if(archive.get(record.recordUuid().toString()) == null)
            {
                archive.append(new ArchiveRecord(record.recordUuid().toString(), 0, space, record.stored(), false, Codec.encode(Encoding.MSGPACK, record)));
                this.dirty = true;
            }
        }
    }

    /**
     * Returns the sealed records this device kept of a private space, in the origin's order.
     *
     * @param space The space's address.
     * @return The records, empty if none were kept.
     */
    public List<SealedRecord> records(String space)
    {
        List<SealedRecord> records = new ArrayList<>();
        if(this.unlocked && this.has(space))
        {
            for(ArchiveRecord record : this.archive(space).latest())
            {
                if(!record.deleted())
                {
                    records.add(record.object(SealedRecord.class));
                }
            }
        }

        records.sort(Comparator.comparingLong(SealedRecord::modseq));
        return records;
    }

    /**
     * Saves what the identity file needs to open this history without a server.
     *
     * @param account The account.
     * @throws IOException If it cannot be written.
     */
    public void saveAccount(KeptAccount account) throws IOException
    {
        this.requireUnlocked();
        SocialboxFileFormat.of(ACCOUNT_MIME, null, account, null).save(this.directory.resolve(ACCOUNT), List.of());
    }

    /**
     * Returns the account a history directory belongs to, unchecked.
     *
     * @param directory The directory.
     * @return The account, null if none was saved.
     * @throws IOException If it cannot be read.
     */
    public static KeptAccount loadAccount(Path directory) throws IOException
    {
        Path file = directory.resolve(ACCOUNT);
        return Files.exists(file) ? SocialboxFileFormat.load(file, null).require(ACCOUNT_MIME).object(KeptAccount.class) : null;
    }

    /**
     * Returns the directory this history lives in.
     *
     * @return The directory.
     */
    public Path getDirectory()
    {
        return this.directory;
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
        if(this.client.getHistory() == this)
        {
            this.client.sync().keepWritten();
        }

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

    /**
     * Opens the history with its keys now if it is not yet open, asking the server only for a key this session does
     * not know. If the last attempt was less than a minute ago, it does nothing and returns false.
     *
     * @param force Whether to try even if the last attempt was less than a minute ago.
     * @return True if the history is open with its keys.
     */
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
     * Returns a lock for the account's archive key, so the cursors file can be written beside the archives.
     *
     * @return The lock.
     */
    private FileKey lock()
    {
        return this.client.archiveLock();
    }

    /**
     * Saves the cursors file, locked under the account's archive key. Does nothing if the history is not open with its
     * keys.
     */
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
}
