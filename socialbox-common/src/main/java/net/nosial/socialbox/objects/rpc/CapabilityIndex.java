package net.nosial.socialbox.objects.rpc;

/**
 * A capability passed in a call's parameters or results, as its index in the payload's capability table.
 *
 * @param index The capability table index.
 */
public record CapabilityIndex(int index)
{
}
