package net.nosial.socialbox.client.interfaces;

import net.nosial.socialbox.objects.Event;
import net.nosial.socialbox.objects.updates.UpdatePage;

@FunctionalInterface
public interface EventListenerInterface
{
    /**
     * Called with an event of the account's journal. Events arrive one at a time on a single thread; a listener that
     * blocks delays the next.
     *
     * @param event The event.
     */
    void onEvent(Event event);

    /**
     * Called with every non-empty page of a followed stream, the account's journal included, after its events.
     *
     * @param page The page.
     */
    default void onUpdate(UpdatePage page)
    {
    }

    /**
     * Called when a stream's position was no longer covered (what it held expired): the listener reloads that stream's
     * state with the listing methods.
     *
     * @param stream The stream.
     */
    default void onReset(String stream)
    {
    }
}
