package net.nosial.socialbox.classes.encoding.capnp;

/**
 * A Cap'n Proto type as a compiled schema describes it.
 *
 * @param type The type.
 * @param element The element type of a list, otherwise null.
 * @param id The node id of an enum, struct or interface, otherwise 0.
 */
public record TypeSchema(CapnpType type, TypeSchema element, long id)
{
}
