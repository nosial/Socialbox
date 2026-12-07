package net.nosial.socialbox.objects.inbox;

import net.nosial.socialbox.enums.notifications.NotificationActionType;
import net.nosial.socialbox.enums.notifications.NotificationActionStyle;
import net.nosial.socialbox.enums.notifications.NotificationCommand;

/**
 * An interactive button of a notification.
 *
 * @param id The action's identifier within the notification, what a response names.
 * @param label The button's text.
 * @param style How the button is presented.
 * @param type What the button does.
 * @param command For {@link NotificationActionType#CLIENT}, the client command (such as {@code boards.join}); otherwise null.
 */
public record NotificationAction(String id, String label, NotificationActionStyle style, NotificationActionType type, String command)
{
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
     * Returns the standard action that opens the notification's link ({@code open}, "Open").
     *
     * @return The action.
     */
    public static NotificationAction open()
    {
        return open("open", "Open");
    }

    /**
     * Returns the standard action that accepts an invitation by running a client command ({@code accept}).
     *
     * @param command The command that accepts.
     * @return The action.
     */
    public static NotificationAction accept(NotificationCommand command)
    {
        return client("accept", "Accept", NotificationActionStyle.PRIMARY, command.getName());
    }

    /**
     * Returns the standard action that declines an invitation by running a client command ({@code decline}).
     *
     * @param command The command that declines.
     * @return The action.
     */
    public static NotificationAction decline(NotificationCommand command)
    {
        return client("decline", "Decline", NotificationActionStyle.DANGER, command.getName());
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
     * Returns whether the action is well formed.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.id != null && !this.id.isBlank() && this.id.length() <= MAX_ID && this.label != null && !this.label.isBlank() &&
                this.label.length() <= MAX_LABEL && this.type != null && this.type != NotificationActionType.UNKNOWN &&
                ((this.type == NotificationActionType.CLIENT) == (this.command != null && !this.command.isBlank() && this.command.length() <= MAX_ID));
    }
}
