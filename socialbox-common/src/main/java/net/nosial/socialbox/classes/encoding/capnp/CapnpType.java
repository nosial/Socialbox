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

/**
 * The type of a Cap'n Proto field or list element. The constants up to {@link #ANY_POINTER} are in the order of the
 * {@code Type} union of the upstream {@code schema.capnp}, so a type's ordinal is its tag in a compiled schema.
 * {@link #GROUP} is a field that is a group rather than a slot.
 */
public enum CapnpType
{
    VOID,
    BOOL,
    INT8,
    INT16,
    INT32,
    INT64,
    UINT8,
    UINT16,
    UINT32,
    UINT64,
    FLOAT32,
    FLOAT64,
    TEXT,
    DATA,
    LIST,
    ENUM,
    STRUCT,
    INTERFACE,
    ANY_POINTER,
    GROUP;

    /**
     * Returns whether values of the type live in the data section.
     *
     * @return True for Void, Bool, the numbers and enums.
     */
    public boolean isData()
    {
        return this.ordinal() <= FLOAT64.ordinal() || this == ENUM;
    }

    /**
     * Returns whether values of the type are pointers.
     *
     * @return True for Text, Data, lists, structs, interfaces and AnyPointer.
     */
    public boolean isPointer()
    {
        return !this.isData() && this != GROUP;
    }
}
