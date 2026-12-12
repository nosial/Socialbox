package net.nosial.socialbox.classes.encoding.capnp;

import java.util.List;

/**
 * An enum of a compiled schema.
 *
 * @param id The node id.
 * @param name The display name, {@code file:Path}.
 * @param enumerants The enumerant names, in ordinal order.
 */
public record EnumSchema(long id, String name, List<String> enumerants)
{
}
