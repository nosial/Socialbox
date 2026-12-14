package net.nosial.socialbox.server.classes.stores;

import net.nosial.socialbox.classes.encoding.Codec;
import net.nosial.socialbox.enums.Encoding;

abstract sealed class StoreCollection<V> permits StoreMap, StoreStream, StoreQueue
{
    protected final String name;
    protected final Class<V> type;
    private final Data.CollectionType collectionType;

    /**
     * Creates the view.
     *
     * @param name The collection's name.
     * @param type The value type.
     * @param collectionType The collection type.
     */
    StoreCollection(String name, Class<V> type, Data.CollectionType collectionType)
    {
        this.name = name;
        this.type = type;
        this.collectionType = collectionType;
    }

    /**
     * Returns the store.
     *
     * @return The store.
     */
    protected TransientStore store()
    {
        return TransientStore.get();
    }

    /**
     * Returns the collection's data.
     *
     * @return The data.
     */
    protected Data data()
    {
        return this.store().data(this.name, this.collectionType);
    }

    /**
     * Stores a value.
     *
     * @param value The value.
     * @return The stored value.
     */
    protected Value encode(V value)
    {
        byte[] bytes = value instanceof byte[] raw ? raw : Codec.encode(Encoding.MSGPACK, value);
        return this.store().value(bytes);
    }

    /**
     * Reads a value.
     *
     * @param value The stored value.
     * @return The value.
     */
    protected V decode(Value value)
    {
        byte[] bytes = this.store().bytes(value);
        // Validated when it was stored
        return this.type == byte[].class ? (V) bytes : Codec.decodeStored(Encoding.MSGPACK, bytes, this.type);
    }

    /**
     * Drops everything an owner has in this collection.
     *
     * @param owner The owner.
     */
    public void drop(String owner)
    {
        this.store().mutate(this.data(), owner, data -> new Record(Record.Op.DROP, this.name, owner, "", 0, 0, null));
    }
}
