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

package net.nosial.socialbox.classes.encoding.capnp;

import org.capnproto.AnyPointer;
import org.capnproto.Data;
import org.capnproto.DecodeException;
import org.capnproto.ListReader;
import org.capnproto.SegmentBuilder;
import org.capnproto.SegmentReader;
import org.capnproto.StructBuilder;
import org.capnproto.StructFactory;
import org.capnproto.StructReader;
import org.capnproto.StructSize;
import org.capnproto.Text;

public final class CapnpStruct
{
    private static final int BYTES_PER_WORD = 8;
    private static final long CAPABILITY_POINTER = 3;

    /**
     * Returns an integer field's default, sign- or zero-extended as its type is.
     *
     * @param field The field.
     * @return The default.
     */
    private static long defaultLong(FieldSchema field)
    {
        long bits = field.defaultBits();
        return switch(field.type())
        {
            case INT8 -> (byte) bits;
            case INT16 -> (short) bits;
            case INT32 -> (int) bits;
            case UINT8 -> bits & 0xFFL;
            case UINT16, ENUM -> bits & 0xFFFFL;
            case UINT32 -> bits & 0xFFFFFFFFL;
            default -> bits;
        };
    }

    public static final class Reader extends StructReader
    {
        private final StructSchema schema;

        Reader(StructSchema schema, SegmentReader segment, int data, int pointers, int dataSize, short pointerCount,
               int nestingLimit)
        {
            super(segment, data, pointers, dataSize, pointerCount, nestingLimit);
            this.schema = schema;
        }

        /**
         * Returns the struct's schema.
         *
         * @return The schema.
         */
        public StructSchema schema()
        {
            return this.schema;
        }

        /**
         * Returns whether every bit of the struct's data and every pointer is zero, as in a struct never written.
         *
         * @return True if the struct is empty.
         */
        public boolean isEmpty()
        {
            int bytes = this.dataSize / 8;
            for(int i = 0; i < bytes; i++)
            {
                if(this.segment.buffer.get(this.data + i) != 0)
                {
                    return false;
                }
            }

            for(int i = 0; i < this.pointerCount; i++)
            {
                if(this.segment.buffer.getLong((this.pointers + i) * BYTES_PER_WORD) != 0)
                {
                    return false;
                }
            }

            return true;
        }

        /**
         * Returns the discriminant of the struct's union.
         *
         * @return The discriminant.
         * @throws IllegalStateException If the struct has no union.
         */
        public int which()
        {
            if(this.schema.discriminantOffset() < 0)
            {
                throw new IllegalStateException(this.schema + " has no union");
            }

            return _getShortField(this.schema.discriminantOffset()) & 0xFFFF;
        }

        /**
         * Returns whether a field is set. A union member is set only while it is the union's member, a pointer field
         * only if it is not null, and any other field always.
         *
         * @param field The field.
         * @return True if the field is set.
         */
        public boolean has(FieldSchema field)
        {
            if(!this.isActive(field))
            {
                return false;
            }

            return !field.type().isPointer() || !_pointerFieldIsNull(field.offset());
        }

        /**
         * Reads a Bool.
         *
         * @param field The field.
         * @return The value.
         */
        public boolean getBool(FieldSchema field)
        {
            boolean fallback = field.defaultBits() != 0;
            return this.isActive(field) ? _getBooleanField(field.offset(), fallback) : fallback;
        }

        /**
         * Reads an integer, an enum's ordinal or a Bool as 0 or 1. Unsigned values are zero-extended.
         *
         * @param field The field.
         * @return The value.
         */
        public long getLong(FieldSchema field)
        {
            if(!this.isActive(field))
            {
                return defaultLong(field);
            }

            int offset = field.offset();
            long mask = field.defaultBits();
            return switch(field.type())
            {
                case VOID -> 0;
                case BOOL -> _getBooleanField(offset, mask != 0) ? 1 : 0;
                case INT8 -> _getByteField(offset, (byte) mask);
                case UINT8 -> _getByteField(offset, (byte) mask) & 0xFFL;
                case INT16 -> _getShortField(offset, (short) mask);
                case UINT16, ENUM -> _getShortField(offset, (short) mask) & 0xFFFFL;
                case INT32 -> _getIntField(offset, (int) mask);
                case UINT32 -> _getIntField(offset, (int) mask) & 0xFFFFFFFFL;
                case INT64, UINT64 -> _getLongField(offset, mask);
                default -> throw new IllegalArgumentException(field + " is not an integer");
            };
        }

        /**
         * Reads a floating-point number.
         *
         * @param field The field.
         * @return The value.
         */
        public double getDouble(FieldSchema field)
        {
            if(!this.isActive(field))
            {
                return field.type() == CapnpType.FLOAT32 ? Float.intBitsToFloat((int) field.defaultBits())
                        : Double.longBitsToDouble(field.defaultBits());
            }

            return switch(field.type())
            {
                case FLOAT32 -> _getFloatField(field.offset(), (int) field.defaultBits());
                case FLOAT64 -> _getDoubleField(field.offset(), field.defaultBits());
                default -> throw new IllegalArgumentException(field + " is not a floating-point number");
            };
        }

        /**
         * Reads a Text.
         *
         * @param field The field.
         * @return The text, or null if the field is not set.
         */
        public String getText(FieldSchema field)
        {
            return this.has(field) ? _getPointerField(Text.factory, field.offset(), null, 0, 0).toString() : null;
        }

        /**
         * Reads a Data.
         *
         * @param field The field.
         * @return The bytes, or null if the field is not set.
         */
        public byte[] getData(FieldSchema field)
        {
            return this.has(field) ? _getPointerField(Data.factory, field.offset(), null, 0, 0).toArray() : null;
        }

        /**
         * Reads a struct field.
         *
         * @param field The field.
         * @return The struct, or null if the field is not set.
         */
        public Reader getStruct(FieldSchema field)
        {
            return this.has(field) ? _getPointerField(field.struct().factory(), field.offset(), null, 0) : null;
        }

        /**
         * Returns a group of the struct.
         *
         * @param field The group field.
         * @return The group's reader, over the same sections.
         */
        public Reader getGroup(FieldSchema field)
        {
            return new Reader(field.struct(), this.segment, this.data, this.pointers, this.dataSize, this.pointerCount,
                    this.nestingLimit);
        }

        /**
         * Reads a list field. The list is a {@code StructList.Reader<CapnpStruct.Reader>}, a {@code TextList.Reader},
         * a {@code DataList.Reader} or a {@code PrimitiveList} reader, as the element type decides; enum lists are
         * lists of 16-bit ordinals.
         *
         * @param field The field.
         * @param <L> The list type.
         * @return The list, or null if the field is not set.
         */
        @SuppressWarnings("unchecked")
        public <L extends ListReader> L getList(FieldSchema field)
        {
            return this.has(field) ? (L) _getPointerField(field.listFactory(), field.offset(), null, 0) : null;
        }

        /**
         * Returns an AnyPointer field.
         *
         * @param field The field.
         * @return The pointer.
         */
        public AnyPointer.Reader getAnyPointer(FieldSchema field)
        {
            return _getPointerField(AnyPointer.factory, field.offset());
        }

        /**
         * Reads a capability pointer.
         *
         * @param field The field.
         * @return The capability's index in the message's capability table, or -1 if the field is null.
         * @throws DecodeException If the field holds something other than a capability.
         */
        public int getCapability(FieldSchema field)
        {
            if(!this.has(field))
            {
                return -1;
            }

            long word = this.segment.buffer.getLong((this.pointers + field.offset()) * BYTES_PER_WORD);
            if((word & 0xFFFFFFFFL) != CAPABILITY_POINTER || (word >>> 32) > Integer.MAX_VALUE)
            {
                throw new DecodeException("Expected a capability pointer in " + field);
            }

            return (int) (word >>> 32);
        }

        private boolean isActive(FieldSchema field)
        {
            return field.discriminant() < 0 || this.which() == field.discriminant();
        }
    }

    /**
     * Writes a struct.
     */
    public static final class Builder extends StructBuilder
    {
        private final StructSchema schema;

        Builder(StructSchema schema, SegmentBuilder segment, int data, int pointers, int dataSize, short pointerCount)
        {
            super(segment, data, pointers, dataSize, pointerCount);
            this.schema = schema;
        }

        /**
         * Returns the struct's schema.
         *
         * @return The schema.
         */
        public StructSchema schema()
        {
            return this.schema;
        }

        /**
         * Returns a reader of what has been written.
         *
         * @return The reader.
         */
        public Reader asReader()
        {
            return new Reader(this.schema, this.segment, this.data, this.pointers, this.dataSize, this.pointerCount, Integer.MAX_VALUE);
        }

        /**
         * Writes a Void, which only selects it as its union's member.
         *
         * @param field The field.
         */
        public void setVoid(FieldSchema field)
        {
            this.select(field);
        }

        /**
         * Writes a Bool.
         *
         * @param field The field.
         * @param value The value.
         */
        public void setBool(FieldSchema field, boolean value)
        {
            this.select(field);
            _setBooleanField(field.offset(), value, field.defaultBits() != 0);
        }

        /**
         * Writes an integer, an enum's ordinal or a Bool as 0 or 1, truncated to the field's width.
         *
         * @param field The field.
         * @param value The value.
         */
        public void setLong(FieldSchema field, long value)
        {
            this.select(field);
            int offset = field.offset();
            long mask = field.defaultBits();
            switch(field.type())
            {
                case BOOL -> _setBooleanField(offset, value != 0, mask != 0);
                case INT8, UINT8 -> _setByteField(offset, (byte) value, (byte) mask);
                case INT16, UINT16, ENUM -> _setShortField(offset, (short) value, (short) mask);
                case INT32, UINT32 -> _setIntField(offset, (int) value, (int) mask);
                case INT64, UINT64 -> _setLongField(offset, value, mask);
                default -> throw new IllegalArgumentException(field + " is not an integer");
            }
        }

        /**
         * Writes a floating-point number.
         *
         * @param field The field.
         * @param value The value.
         */
        public void setDouble(FieldSchema field, double value)
        {
            this.select(field);
            switch(field.type())
            {
                case FLOAT32 -> _setFloatField(field.offset(), (float) value, (int) field.defaultBits());
                case FLOAT64 -> _setDoubleField(field.offset(), value, field.defaultBits());
                default -> throw new IllegalArgumentException(field + " is not a floating-point number");
            }
        }

        /**
         * Writes a Text.
         *
         * @param field The field.
         * @param value The text.
         */
        public void setText(FieldSchema field, String value)
        {
            this.select(field);
            _setPointerField(Text.factory, field.offset(), new Text.Reader(value));
        }

        /**
         * Writes a Data.
         *
         * @param field The field.
         * @param value The bytes.
         */
        public void setData(FieldSchema field, byte[] value)
        {
            this.select(field);
            _setPointerField(Data.factory, field.offset(), new Data.Reader(value));
        }

        /**
         * Starts a struct field.
         *
         * @param field The field.
         * @return The struct's builder.
         */
        public Builder initStruct(FieldSchema field)
        {
            this.select(field);
            return _initPointerField(field.struct().factory(), field.offset(), 0);
        }

        /**
         * Copies a struct into a struct field, as it is, including fields this side's schema does not know.
         *
         * @param field The field.
         * @param value The struct to copy.
         */
        public void setStruct(FieldSchema field, Reader value)
        {
            this.select(field);
            _setPointerField(field.struct().factory(), field.offset(), value);
        }

        /**
         * Returns a group of the struct, selecting it in its union and clearing it.
         *
         * @param field The group field.
         * @return The group's builder, over the same sections.
         */
        public Builder initGroup(FieldSchema field)
        {
            this.select(field);
            Builder group = new Builder(field.struct(), this.segment, this.data, this.pointers, this.dataSize, this.pointerCount);
            group.clear();
            return group;
        }

        /**
         * Starts a list field. The list is a {@code StructList.Builder<CapnpStruct.Builder>}, a
         * {@code TextList.Builder}, a {@code DataList.Builder} or a {@code PrimitiveList} builder, as the element type
         * decides; enum lists are lists of 16-bit ordinals.
         *
         * @param field The field.
         * @param size The number of elements.
         * @param <L> The list type.
         * @return The list.
         */
        @SuppressWarnings("unchecked")
        public <L> L initList(FieldSchema field, int size)
        {
            this.select(field);
            return (L) _initPointerField(field.listFactory(), field.offset(), size);
        }

        /**
         * Returns an AnyPointer field to write.
         *
         * @param field The field.
         * @return The pointer.
         */
        public AnyPointer.Builder getAnyPointer(FieldSchema field)
        {
            this.select(field);
            return _getPointerField(AnyPointer.factory, field.offset());
        }

        /**
         * Points a pointer field at an entry of the message's capability table.
         *
         * @param field The field.
         * @param index The capability's index.
         */
        public void setCapability(FieldSchema field, int index)
        {
            this.select(field);
            _clearPointerField(field.offset());
            this.segment.buffer.putLong((this.pointers + field.offset()) * BYTES_PER_WORD,
                    ((long) index << 32) | CAPABILITY_POINTER);
        }

        private void select(FieldSchema field)
        {
            if(field.discriminant() >= 0)
            {
                _setShortField(field.owner().discriminantOffset(), (short) field.discriminant());
            }
        }

        private void clear()
        {
            for(FieldSchema field : this.schema.fields().values())
            {
                switch(field.type())
                {
                    case VOID -> { }
                    case GROUP -> new Builder(field.struct(), this.segment, this.data, this.pointers, this.dataSize,
                            this.pointerCount).clear();
                    case BOOL -> _setBooleanField(field.offset(), false);
                    case INT8, UINT8 -> _setByteField(field.offset(), (byte) 0);
                    case INT16, UINT16, ENUM -> _setShortField(field.offset(), (short) 0);
                    case INT32, UINT32, FLOAT32 -> _setIntField(field.offset(), 0);
                    case INT64, UINT64, FLOAT64 -> _setLongField(field.offset(), 0);
                    default -> _clearPointerField(field.offset());
                }
            }

            if(this.schema.discriminantOffset() >= 0)
            {
                _setShortField(this.schema.discriminantOffset(), (short) 0);
            }
        }
    }

    public static final class Factory extends StructFactory<Builder, Reader>
    {
        private final StructSchema schema;
        private final StructSize size;

        Factory(StructSchema schema)
        {
            this.schema = schema;
            this.size = new StructSize((short) schema.dataWords(), (short) schema.pointerCount());
        }

        @Override
        public Reader constructReader(SegmentReader segment, int data, int pointers, int dataSize, short pointerCount, int nestingLimit)
        {
            return new Reader(this.schema, segment, data, pointers, dataSize, pointerCount, nestingLimit);
        }

        @Override
        public Builder constructBuilder(SegmentBuilder segment, int data, int pointers, int dataSize, short pointerCount)
        {
            return new Builder(this.schema, segment, data, pointers, dataSize, pointerCount);
        }

        @Override
        public StructSize structSize()
        {
            return this.size;
        }

        @Override
        public Reader asReader(Builder builder)
        {
            return builder.asReader();
        }
    }
}
