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

package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.enums.notifications.NotificationActionType;
import net.nosial.socialbox.enums.notifications.NotificationActionStyle;
import net.nosial.socialbox.enums.notifications.NotificationCommand;

/**
 * An interactive button of a notification.
 *
 * @param id The action's identifier within the notification, what a response names.
 * @param label The button's text. The standard actions {@link #OPEN}, {@link #ACCEPT} and {@link #DECLINE} have none, and
 *              clients word them in their own language.
 * @param style How the button is presented.
 * @param type What the button does.
 * @param command For {@link NotificationActionType#CLIENT}, the client command (such as {@code boards.join}); otherwise null.
 */
public record NotificationAction(String id, String label, NotificationActionStyle style, NotificationActionType type, String command)
{
    public static final String OPEN = "open";
    public static final String ACCEPT = "accept";
    public static final String DECLINE = "decline";
    public static final int MAX_ID = 64;
    public static final int MAX_LABEL = 64;

    /**
     * Creates a button that opens the notification's link.
     *
     * @param id The identifier.
     * @param label The text.
     * @return The action.
     */
    public static NotificationAction open(String id, String label)
    {
        return new NotificationAction(id, label, NotificationActionStyle.DEFAULT, NotificationActionType.OPEN, null);
    }

    /**
     * Returns the standard action that opens the notification's link ({@link #OPEN}).
     *
     * @return The action.
     */
    public static NotificationAction open()
    {
        return open(OPEN, null);
    }

    /**
     * Returns the standard action that accepts an invitation by running a client command ({@link #ACCEPT}).
     *
     * @param command The command that accepts.
     * @return The action.
     */
    public static NotificationAction accept(NotificationCommand command)
    {
        return client(ACCEPT, null, NotificationActionStyle.PRIMARY, command.getName());
    }

    /**
     * Returns the standard action that declines an invitation by running a client command ({@link #DECLINE}).
     *
     * @param command The command that declines.
     * @return The action.
     */
    public static NotificationAction decline(NotificationCommand command)
    {
        return client(DECLINE, null, NotificationActionStyle.DANGER, command.getName());
    }

    /**
     * Creates a button that runs a client command.
     *
     * @param id The identifier.
     * @param label The text.
     * @param style The presentation.
     * @param command The command.
     * @return The action.
     */
    public static NotificationAction client(String id, String label, NotificationActionStyle style, String command)
    {
        return new NotificationAction(id, label, style, NotificationActionType.CLIENT, command);
    }

    /**
     * Creates a button whose choice is answered to the sender.
     *
     * @param id The identifier.
     * @param label The text.
     * @param style The presentation.
     * @return The action.
     */
    public static NotificationAction respond(String id, String label, NotificationActionStyle style)
    {
        return new NotificationAction(id, label, style, NotificationActionType.RESPOND, null);
    }

    /**
     * Returns whether clients know the action by its identifier, so it needs no label.
     *
     * @return True for the standard actions.
     */
    public boolean isStandard()
    {
        return OPEN.equals(this.id) || ACCEPT.equals(this.id) || DECLINE.equals(this.id);
    }

    /**
     * Returns whether the action is well formed.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return Validate.text(this.id, MAX_ID) && (this.label == null ? this.isStandard() : Validate.text(this.label, MAX_LABEL)) && this.type != null && this.type != NotificationActionType.UNKNOWN &&
                ((this.type == NotificationActionType.CLIENT) == (this.command != null && !this.command.isBlank() && this.command.length() <= MAX_ID));
    }
}
