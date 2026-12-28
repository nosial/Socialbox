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
