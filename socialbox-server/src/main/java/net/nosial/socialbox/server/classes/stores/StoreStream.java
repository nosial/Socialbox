package net.nosial.socialbox.server.classes.stores;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class StoreStream<V> extends StoreCollection<V>
{
    /**
     * One value of a stream.
     *
     * @param seq Its sequence number.
     * @param key Its key, or null.
     * @param value The value.
     * @param <V> The value type.
     */
    public record Entry<V>(long seq, String key, V value)
    {
    }

    /**
     * Creates the view.
     *
     * @param name The collection's name.
     * @param type The value type.
     */
    StoreStream(String name, Class<V> type)
    {
        super(name, type, Data.CollectionType.STREAM);
    }

    /**
     * Appends a value.
     *
     * @param owner The owner.
     * @param value The value.
     * @return Its sequence number.
     */
    public long append(String owner, V value)
    {
        return this.put(owner, null, value);
    }

    /**
     * Appends a keyed value, replacing the key's previous value.
     *
     * @param owner The owner.
     * @param key The key, or null for none.
     * @param value The value.
     * @return Its sequence number.
     */
    public long put(String owner, String key, V value)
    {
        Value stored = this.encode(value);
        Record record = this.store().mutate(this.data(), owner, data ->
        {
            Data.OwnerStream stream = data.streams.get(owner);
            long seq = stream == null ? 1 : stream.next;
            return new Record(Record.Op.APPEND, this.name, owner, key == null ? "" : key, seq, 0, stored);
        });

        return record.seq();
    }

    /**
     * Appends a value at a given sequence number, which must be after the stream's last one.
     *
     * @param owner The owner.
     * @param seq The sequence number.
     * @param value The value.
     * @return The sequence number.
     */
    public long putAt(String owner, long seq, V value)
    {
        Value stored = this.encode(value);
        this.store().mutate(this.data(), owner, data ->
        {
            Data.OwnerStream stream = data.streams.get(owner);
            if(stream != null && seq < stream.next)
            {
                throw new IllegalStateException("A stream only grows: " + seq + " is not after " + (stream.next - 1));
            }

            return new Record(Record.Op.APPEND, this.name, owner, "", seq, 0, stored);
        });
        return seq;
    }

    /**
     * Returns values before a cursor, in reverse order.
     *
     * @param owner The owner.
     * @param before The cursor. Values with a smaller sequence number are returned.
     * @param limit The most to return.
     * @return The values.
     */
    public List<Entry<V>> before(String owner, long before, int limit)
    {
        List<Entry<V>> entries = new ArrayList<>();
        Data.OwnerStream stream = this.data().streams.get(owner);
        if(stream == null || limit <= 0)
        {
            return entries;
        }

        for(Map.Entry<Long, Data.StreamEntry> entry : stream.entries.headMap(before, false).descendingMap().entrySet())
        {
            entries.add(new Entry<>(entry.getKey(), entry.getValue().key().isEmpty() ? null : entry.getValue().key(), this.decode(entry.getValue().value())));
            if(entries.size() >= limit)
            {
                break;
            }
        }

        return entries;
    }

    /**
     * Trims the owner's stream so that at most the newest requested number of values remain.
     * If the owner has no stream, or the stream already contains no more than the requested count,
     * this method does nothing. A negative count is treated as zero.
     *
     * @param owner The owner.
     * @param keep The number of newest values to keep.
     */
    public void trimToCount(String owner, int keep)
    {
        Data.OwnerStream stream = this.data().streams.get(owner);
        int size = stream == null ? 0 : stream.entries.size();
        if(size <= keep)
        {
            return;
        }

        Long floor = stream.entries.keySet().stream().skip(size - Math.max(0, keep) - 1L).findFirst().orElse(null);
        if(floor != null)
        {
            this.trim(owner, floor);
        }
    }

    /**
     * Returns the entry associated with a key for an owner.
     *
     * @param owner The owner.
     * @param key The key.
     * @return The entry, or null if the owner or key does not exist.
     */
    public Entry<V> get(String owner, String key)
    {
        Data data = this.data();
        Data.OwnerStream stream = data.streams.get(owner);
        if(stream == null)
        {
            return null;
        }

        Long seq;
        Data.StreamEntry entry;
        ReentrantLock lock = data.lock(owner);
        lock.lock();
        try
        {
            seq = stream.keys.get(key);
            entry = seq == null ? null : stream.entries.get(seq);
        }
        finally
        {
            lock.unlock();
        }

        return entry == null ? null : new Entry<>(seq, key, this.decode(entry.value()));
    }

    /**
     * Returns the value at a sequence number.
     *
     * @param owner The owner.
     * @param seq The sequence number.
     * @return The entry, or null.
     */
    public Entry<V> at(String owner, long seq)
    {
        Data.OwnerStream stream = this.data().streams.get(owner);
        Data.StreamEntry entry = stream == null ? null : stream.entries.get(seq);
        return entry == null ? null : new Entry<>(seq, entry.key().isEmpty() ? null : entry.key(), this.decode(entry.value()));
    }

    /**
     * Returns values after a cursor, in order.
     *
     * @param owner The owner.
     * @param after The cursor. Values with a larger sequence number are returned.
     * @param limit The most to return.
     * @return The values.
     */
    public List<Entry<V>> after(String owner, long after, int limit)
    {
        return this.after(owner, after, limit, null);
    }

    /**
     * Returns values after a cursor that match a filter, in order.
     *
     * @param owner The owner.
     * @param after The cursor.
     * @param limit The most to return.
     * @param filter Which values to return, may be null for all.
     * @return The values.
     */
    public List<Entry<V>> after(String owner, long after, int limit, Predicate<V> filter)
    {
        return this.scan(owner, after, limit, filter).collect(Collectors.toCollection(ArrayList::new));
    }

    /**
     * Reads values after a cursor that match a filter, in order, decoding each only when the caller reaches it. For
     * callers that usually stop early.
     *
     * @param owner The owner.
     * @param after The cursor.
     * @param limit The most to return.
     * @param filter Which values to return, may be null for all.
     * @return The values.
     */
    public Stream<Entry<V>> scan(String owner, long after, int limit, Predicate<V> filter)
    {
        Data.OwnerStream stream = this.data().streams.get(owner);
        if(stream == null || limit <= 0)
        {
            return Stream.empty();
        }

        return stream.entries.tailMap(after, false).entrySet().stream()
                .map(entry -> new Entry<>(entry.getKey(), entry.getValue().key().isEmpty() ? null : entry.getValue().key(), this.decode(entry.getValue().value())))
                .filter(entry -> filter == null || filter.test(entry.value()))
                .limit(limit);
    }

    /**
     * Removes the value at a sequence number.
     *
     * @param owner The owner.
     * @param seq The sequence number.
     * @return True if it existed.
     */
    public boolean remove(String owner, long seq)
    {
        return this.store().mutate(this.data(), owner, data ->
        {
            Data.OwnerStream stream = data.streams.get(owner);
            return stream == null || !stream.entries.containsKey(seq) ? null : new Record(Record.Op.REMOVE, this.name, owner, "", seq, 0, null);
        }) != null;
    }

    /**
     * Removes every value up to a sequence number and remembers it as the floor, so a reader whose cursor is below it
     * missed values.
     *
     * @param owner The owner.
     * @param floor The new floor.
     */
    public void trim(String owner, long floor)
    {
        this.store().mutate(this.data(), owner, data ->
        {
            Data.OwnerStream stream = data.streams.get(owner);
            if(stream == null || floor <= stream.floor)
            {
                return null;
            }

            return new Record(Record.Op.STATE, this.name, owner, "", stream.next, floor, null);
        });
    }

    /**
     * Returns the last sequence number written for an owner.
     *
     * @param owner The owner.
     * @return The sequence number, 0 if none.
     */
    public long last(String owner)
    {
        Data.OwnerStream stream = this.data().streams.get(owner);
        return stream == null ? 0 : stream.next - 1;
    }

    /**
     * Returns an owner's floor. Values at or below it were trimmed.
     *
     * @param owner The owner.
     * @return The floor.
     */
    public long floor(String owner)
    {
        Data.OwnerStream stream = this.data().streams.get(owner);
        return stream == null ? 0 : stream.floor;
    }

    /**
     * Returns how many values an owner holds.
     *
     * @param owner The owner.
     * @return The count.
     */
    public int count(String owner)
    {
        Data.OwnerStream stream = this.data().streams.get(owner);
        return stream == null ? 0 : stream.entries.size();
    }

    /**
     * Returns how many bytes an owner's values take.
     *
     * @param owner The owner.
     * @return The bytes.
     */
    public long bytes(String owner)
    {
        Data.OwnerStream stream = this.data().streams.get(owner);
        return stream == null ? 0 : stream.bytes;
    }

    /**
     * Returns the owners with values or state.
     *
     * @return The owners.
     */
    public List<String> owners()
    {
        return new ArrayList<>(this.data().streams.keySet());
    }
}
