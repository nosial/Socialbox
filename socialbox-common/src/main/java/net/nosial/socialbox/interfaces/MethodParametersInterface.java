package net.nosial.socialbox.interfaces;

/**
 * Implemented by the parameter record of an RPC method, naming the method's result type. The record of method
 * {@code inboxList} is {@code objects.methods.inbox.InboxListParameters}, in the package of the method's function set.
 * The server's method implementations take the record and return {@code R}, so javac keeps the two in step.
 *
 * @param <R> The method's result type.
 */
public interface MethodParametersInterface<R>
{
}
