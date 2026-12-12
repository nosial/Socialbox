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
