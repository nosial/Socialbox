package net.nosial.socialbox.client.interfaces;

import net.nosial.socialbox.objects.updates.UpdatePage;

@FunctionalInterface
public interface UpdateListenerInterface
{
    /**
     * Called with a pushed page.
     *
     * @param page The page.
     */
    void onUpdate(UpdatePage page);
}
