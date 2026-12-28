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

package net.nosial.socialbox.server.classes.stores;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

final class Data
{
    /**
     * The types of collection.
     */
    enum CollectionType
    {
        MAP, STREAM, QUEUE;

        /**
         * Returns the collection type an operation belongs to.
         *
         * @param op The operation.
         * @return The collection type.
         */
        static CollectionType of(Record.Op op)
        {
            return switch(op)
            {
                case PUT, DELETE -> MAP;
                case APPEND, REMOVE, STATE -> STREAM;
                case ENQUEUE, RESCHEDULE, DEQUEUE -> QUEUE;
                case DROP -> MAP;
                case BATCH, META -> throw new IllegalStateException(op + " records belong to no collection");
            };
        }
    }

    /**
     * A map entry.
     *
     * @param value The value.
     * @param expires When it expires, 0 for never.
     */
    record MapEntry(Value value, long expires)
    {
    }

    /**
     * A stream entry.
     *
     * @param key Its key, empty for none.
     * @param value The value.
     */
    record StreamEntry(String key, Value value)
    {
    }

    /**
     * One owner's stream.
     */
    static final class OwnerStream
    {
        final NavigableMap<Long, StreamEntry> entries = new ConcurrentSkipListMap<>();
        final Map<String, Long> keys = new HashMap<>();
        volatile long next = 1;
        volatile long floor;
        volatile long bytes;
    }

    /**
     * A queue item.
     *
     * @param owner The owner.
     * @param key The key.
     * @param value The value.
     * @param notBefore When it may be claimed.
     */
    record QueueItem(String owner, String key, Value value, long notBefore)
    {
    }

    private static final Comparator<QueueItem> DUE = Comparator.comparingLong(QueueItem::notBefore).thenComparing(QueueItem::owner).thenComparing(QueueItem::key);

    final String name;
    final CollectionType collectionType;
    private static final int STRIPES = 256;

    private final ReentrantLock[] locks = new ReentrantLock[STRIPES];
    final Map<String, Map<String, MapEntry>> maps = new ConcurrentHashMap<>();
    final Map<String, OwnerStream> streams = new ConcurrentHashMap<>();
    final Map<String, Map<String, QueueItem>> queues = new ConcurrentHashMap<>();
    final TreeSet<QueueItem> due = new TreeSet<>(DUE);

    /**
     * Creates the data of a collection.
     *
     * @param name The name.
     * @param collectionType The collection type.
     */
    Data(String name, CollectionType collectionType)
    {
        this.name = name;
        this.collectionType = collectionType;
        for(int i = 0; i < STRIPES; i++)
        {
            this.locks[i] = new ReentrantLock();
        }
    }

    /**
     * Returns the lock guarding an owner's contents. Owners share a fixed set of stripes, so a group that holds one
     * owner's lock in each collection it touches (always in the same collection order) cannot deadlock.
     *
     * @param owner The owner.
     * @return The lock.
     */
    ReentrantLock lock(String owner)
    {
        return this.locks[(owner.hashCode() & 0x7fffffff) % STRIPES];
    }

    /**
     * Applies a record.
     *
     * @param record The record.
     * @param released Receives values no longer referenced.
     */
    void apply(Record record, Consumer<Value> released)
    {
        ReentrantLock lock = this.lock(record.owner());
        lock.lock();
        try
        {
            this.applyLocked(record, released);
        }
        finally
        {
            lock.unlock();
        }
    }

    /**
     * Applies the supplied record to the in-memory state while the corresponding owner lock is held.
     * Updates map, stream, and queue contents according to the record operation, and reports any
     * values that are replaced, removed, dropped, trimmed, or otherwise no longer referenced.
     *
     * @param record The record to apply.
     * @param released Receives values that are no longer referenced after applying the record.
     */
    private void applyLocked(Record record, Consumer<Value> released)
    {
        switch(record.op())
        {
            case PUT ->
            {
                MapEntry previous = this.maps.computeIfAbsent(record.owner(), ignored -> new ConcurrentHashMap<>())
                        .put(record.key(), new MapEntry(record.value(), record.time()));
                if(previous != null)
                {
                    released.accept(previous.value());
                }
            }
            case DELETE ->
            {
                Map<String, MapEntry> owner = this.maps.get(record.owner());
                MapEntry previous = owner == null ? null : owner.remove(record.key());
                if(previous != null)
                {
                    released.accept(previous.value());
                }

                if(owner != null && owner.isEmpty())
                {
                    this.maps.remove(record.owner());
                }
            }
            case APPEND ->
            {
                OwnerStream stream = this.streams.computeIfAbsent(record.owner(), ignored -> new OwnerStream());
                if(record.seq() <= stream.floor)
                {
                    // Replayed over a snapshot that already trimmed past it
                    released.accept(record.value());
                    stream.next = Math.max(stream.next, record.seq() + 1);
                    return;
                }

                if(!record.key().isEmpty())
                {
                    Long previous = stream.keys.put(record.key(), record.seq());
                    if(previous != null)
                    {
                        StreamEntry old = stream.entries.remove(previous);
                        if(old != null)
                        {
                            stream.bytes -= old.value().length();
                            released.accept(old.value());
                        }
                    }
                }

                stream.entries.put(record.seq(), new StreamEntry(record.key(), record.value()));
                stream.bytes += record.value().length();
                stream.next = Math.max(stream.next, record.seq() + 1);
            }
            case REMOVE ->
            {
                OwnerStream stream = this.streams.get(record.owner());
                if(stream != null)
                {
                    this.removeEntry(stream, record.seq(), released);
                }
            }
            case STATE ->
            {
                OwnerStream stream = this.streams.computeIfAbsent(record.owner(), ignored -> new OwnerStream());
                stream.next = Math.max(stream.next, Math.max(record.seq(), record.time() + 1));
                if(record.time() > stream.floor)
                {
                    stream.floor = record.time();
                    for(Long seq : new ArrayList<>(stream.entries.headMap(stream.floor, true).keySet()))
                    {
                        this.removeEntry(stream, seq, released);
                    }
                }
            }
            case ENQUEUE ->
            {
                QueueItem item = new QueueItem(record.owner(), record.key(), record.value(), record.time());
                QueueItem previous = this.queues.computeIfAbsent(record.owner(), ignored -> new ConcurrentHashMap<>()).put(record.key(), item);
                synchronized(this.due)
                {
                    if(previous != null)
                    {
                        this.due.remove(previous);
                    }

                    this.due.add(item);
                }

                if(previous != null && previous.value() != record.value())
                {
                    released.accept(previous.value());
                }
            }
            case RESCHEDULE ->
            {
                Map<String, QueueItem> owner = this.queues.get(record.owner());
                QueueItem previous = owner == null ? null : owner.get(record.key());
                if(previous != null)
                {
                    QueueItem moved = new QueueItem(previous.owner(), previous.key(), previous.value(), record.time());
                    owner.put(record.key(), moved);
                    synchronized(this.due)
                    {
                        this.due.remove(previous);
                        this.due.add(moved);
                    }
                }
            }
            case DEQUEUE ->
            {
                Map<String, QueueItem> owner = this.queues.get(record.owner());
                QueueItem previous = owner == null ? null : owner.remove(record.key());
                if(previous != null)
                {
                    synchronized(this.due)
                    {
                        this.due.remove(previous);
                    }

                    released.accept(previous.value());
                }

                if(owner != null && owner.isEmpty())
                {
                    this.queues.remove(record.owner());
                }
            }
            case DROP ->
            {
                Map<String, MapEntry> map = this.maps.remove(record.owner());
                if(map != null)
                {
                    map.values().forEach(entry -> released.accept(entry.value()));
                }

                OwnerStream stream = this.streams.remove(record.owner());
                if(stream != null)
                {
                    stream.entries.values().forEach(entry -> released.accept(entry.value()));
                }

                Map<String, QueueItem> queue = this.queues.remove(record.owner());
                if(queue != null)
                {
                    synchronized(this.due)
                    {
                        queue.values().forEach(this.due::remove);
                    }

                    queue.values().forEach(item -> released.accept(item.value()));
                }
            }
        }
    }

    /**
     * Removes the stream entry with the supplied sequence number, if present.
     * Updates the stream key index and byte count, then passes the removed value
     * to the release handler.
     *
     * @param stream The owner stream to remove the entry from.
     * @param seq The sequence number of the entry to remove.
     * @param released Receives the removed value when an entry is found.
     */
    private void removeEntry(OwnerStream stream, long seq, Consumer<Value> released)
    {
        StreamEntry old = stream.entries.remove(seq);
        if(old == null)
        {
            return;
        }

        if(!old.key().isEmpty())
        {
            stream.keys.remove(old.key(), seq);
        }

        stream.bytes -= old.value().length();
        released.accept(old.value());
    }

    /**
     * Writes the collection's contents as records. Each owner is copied under its own lock and written after it is
     * released, so writers of other owners never wait for the snapshot and none waits for its disk writes.
     *
     * @param now The time; expired map entries are left out.
     * @param out Receives the records.
     */
    void snapshot(long now, Consumer<Record> out)
    {
        List<Record> copied = new ArrayList<>();
        for(String owner : this.maps.keySet())
        {
            this.withOwner(owner, () ->
            {
                Map<String, MapEntry> entries = this.maps.get(owner);
                if(entries != null)
                {
                    for(Map.Entry<String, MapEntry> entry : entries.entrySet())
                    {
                        if(entry.getValue().expires() == 0 || entry.getValue().expires() > now)
                        {
                            copied.add(new Record(Record.Op.PUT, this.name, owner, entry.getKey(), 0, entry.getValue().expires(), entry.getValue().value()));
                        }
                    }
                }
            });
            copied.forEach(out);
            copied.clear();
        }

        for(String owner : this.streams.keySet())
        {
            this.withOwner(owner, () ->
            {
                OwnerStream stream = this.streams.get(owner);
                if(stream != null)
                {
                    copied.add(new Record(Record.Op.STATE, this.name, owner, "", stream.next, stream.floor, null));
                    for(Map.Entry<Long, StreamEntry> entry : stream.entries.entrySet())
                    {
                        copied.add(new Record(Record.Op.APPEND, this.name, owner, entry.getValue().key(), entry.getKey(), 0, entry.getValue().value()));
                    }
                }
            });
            copied.forEach(out);
            copied.clear();
        }

        for(String owner : this.queues.keySet())
        {
            this.withOwner(owner, () ->
            {
                Map<String, QueueItem> items = this.queues.get(owner);
                if(items != null)
                {
                    for(QueueItem item : items.values())
                    {
                        copied.add(new Record(Record.Op.ENQUEUE, this.name, item.owner(), item.key(), 0, item.notBefore(), item.value()));
                    }
                }
            });
            copied.forEach(out);
            copied.clear();
        }
    }

    /**
     * Runs the supplied body while holding the lock guarding the owner's contents.
     * The lock is released after the body completes, including when the body throws an exception.
     *
     * @param owner The owner whose contents are guarded.
     * @param body The action to run while the owner's lock is held.
     */
    private void withOwner(String owner, Runnable body)
    {
        ReentrantLock lock = this.lock(owner);
        lock.lock();
        try
        {
            body.run();
        }
        finally
        {
            lock.unlock();
        }
    }

    /**
     * Moves spilled values (compaction), one owner at a time under that owner's lock.
     *
     * @param move Returns a value's new place, or the same.
     */
    void relocate(UnaryOperator<Value.Spilled> move)
    {
        for(String owner : this.maps.keySet())
        {
            this.withOwner(owner, () ->
            {
                Map<String, MapEntry> entries = this.maps.get(owner);
                if(entries != null)
                {
                    entries.replaceAll((key, entry) -> entry.value() instanceof Value.Spilled spilled ? new MapEntry(move.apply(spilled), entry.expires()) : entry);
                }
            });
        }

        for(String owner : this.streams.keySet())
        {
            this.withOwner(owner, () ->
            {
                OwnerStream stream = this.streams.get(owner);
                if(stream != null)
                {
                    stream.entries.replaceAll((seq, entry) -> entry.value() instanceof Value.Spilled spilled ? new StreamEntry(entry.key(), move.apply(spilled)) : entry);
                }
            });
        }

        for(String owner : this.queues.keySet())
        {
            this.withOwner(owner, () ->
            {
                Map<String, QueueItem> items = this.queues.get(owner);
                if(items != null)
                {
                    items.replaceAll((key, item) ->
                    {
                        if(!(item.value() instanceof Value.Spilled spilled))
                        {
                            return item;
                        }

                        // The due order ignores the value, so the moved item takes the old one's place
                        QueueItem relocated = new QueueItem(item.owner(), item.key(), move.apply(spilled), item.notBefore());
                        synchronized(this.due)
                        {
                            this.due.remove(item);
                            this.due.add(relocated);
                        }

                        return relocated;
                    });
                }
            });
        }
    }
}
