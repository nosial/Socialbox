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

import net.nosial.socialbox.classes.Markup;
import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.TextFormat;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.objects.addresses.Hotlink;
import net.nosial.socialbox.objects.addresses.PeerAddress;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The content of an {@code inbox.notification} message. A notification is a message like any other (sealed, stamped,
 * filed and synced like mail) that a host or a bot sends about something the recipient takes part in, and that clients
 * render as a notification. Its parts work as follows.
 *
 * @param category What happened, namespaced by the function set (e.g. {@code boards.reply}).
 * @param title The name of what it is about (a space or a post), or a bot's own title; plain text
 *              ({@link TextFormat#NONE}), may be null. A host writes no sentence here.
 * @param text An excerpt of what someone wrote, or a bot's own text; {@link TextFormat#BASIC} markup, may be null.
 * @param count How many events it sums up, at least 1.
 * @param link What it is about, may be null.
 * @param unsubscribable Whether the sender stops sending the thread when asked.
 * @param actions The buttons, at most {@link #MAX_ACTIONS}.
 * @param details The values of what happened, null if the category says it all.
 * @param participants The accounts it is about, newest first, at most {@link #MAX_PARTICIPANTS}.
 */
public record NotificationContent(String category, String title, String text, int count, Hotlink link, boolean unsubscribable, List<NotificationAction> actions,
                                  NotificationDetails details, List<PeerAddress> participants)
{
    private static final String ACCOUNT_PREFIX = "account.";
    public static final int MAX_CATEGORY = 64;
    public static final int MAX_TITLE = 500;
    public static final int MAX_TEXT = 10_000;
    public static final int MAX_ACTIONS = 4;
    public static final int MAX_PARTICIPANTS = 50;
    public static final int MAX_TOPIC = 256;
    public static final int EXCERPT_LENGTH = 280;

    /**
     * Normalizes the lists.
     */
    public NotificationContent
    {
        actions = actions == null ? List.of() : List.copyOf(actions);
        participants = participants == null ? List.of() : List.copyOf(participants);
    }

    /**
     * Creates content without details and participants.
     *
     * @param category What happened.
     * @param title The title, may be null.
     * @param text The text, may be null.
     * @param count How many events it sums up.
     * @param link What it is about, may be null.
     * @param unsubscribable Whether the sender stops sending the thread when asked.
     * @param actions The buttons.
     */
    public NotificationContent(String category, String title, String text, int count, Hotlink link, boolean unsubscribable, List<NotificationAction> actions)
    {
        this(category, title, text, count, link, unsubscribable, actions, null, null);
    }

    /**
     * Returns the thread id that notifications about one topic of one sender stack under, which is
     * {@code H(str("SB notification-thread") || str(sender) || str(topic))} as a name-based UUID (its first 16 bytes,
     * version 8).
     *
     * @param sender The sender ({@code host@domain} for a host).
     * @param topic The sender's own name of the topic, such as {@code board:!tech@example.com#<post>}.
     * @return The thread's UUID (version 8, named by the hash).
     */
    public static UUID threadUuid(PeerAddress sender, String topic)
    {
        return Uuids.fromHash(Cryptography.hash(LpWriter.label(DomainLabel.NOTIFICATION_THREAD).str(sender.toString()).str(topic).toByteArray()));
    }


    /**
     * Returns whether a sender may send this as a notification for the mailbox. Only hosts and bots send notifications.
     * The categories of the function sets are the hosts' alone, those about the account itself belong to its own
     * server's host, and those of alerts never come as mail. What it links to is the sender's own, except that a plain
     * account may be anywhere (a report names whom it is about).
     *
     * @param sender The verified sender.
     * @param recipient The account it reached.
     * @return True if it may.
     */
    public boolean mayComeFrom(PeerAddress sender, PeerAddress recipient)
    {
        NotificationCategory known = NotificationCategory.of(this.category);
        boolean linksToOwn = this.link == null || this.link.target().domain().equals(sender.domain()) ||
                (this.link.target() instanceof PeerAddress && this.link.fileUuid() == null);
        return (sender.isHost() || (sender.isBot() && known == null)) && (known == null || !known.isAlert()) && linksToOwn &&
                (!this.category.startsWith(ACCOUNT_PREFIX) || sender.domain().equals(recipient.domain()));
    }
    /**
     * Returns whether the content is well formed, with bounded sizes and actions with distinct
     * identifiers.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        if(this.category == null || this.category.isBlank() || this.category.length() > MAX_CATEGORY || (this.title != null &&
                this.title.length() > MAX_TITLE) || (this.text != null && this.text.length() > MAX_TEXT) || this.count < 1 ||
                this.actions.size() > MAX_ACTIONS || this.participants.size() > MAX_PARTICIPANTS || (this.details != null && !this.details.isWellFormed()))
        {
            return false;
        }

        Set<String> ids = new HashSet<>();
        for(NotificationAction action : this.actions)
        {
            if(action == null || !action.isWellFormed() || !ids.add(action.id()))
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns an action by its identifier.
     *
     * @param id The identifier.
     * @return The action, or null.
     */
    public NotificationAction getAction(String id)
    {
        return this.actions.stream().filter(action -> action.id().equals(id)).findFirst().orElse(null);
    }

    /**
     * Returns the text as a reader shows it, parsed as Basic markup.
     *
     * @return The nodes.
     */
    public List<Markup.Node> body()
    {
        return Markup.parse(this.text, TextFormat.BASIC, null);
    }

    /**
     * Returns the text without its markup.
     *
     * @return The plain text, or null.
     */
    public String plainText()
    {
        return Markup.plainText(this.text, TextFormat.BASIC);
    }

    /**
     * Returns the plain text excerpt a notification quotes from Rich markup (a message, a post), with its whitespace
     * collapsed, cut to {@value #EXCERPT_LENGTH} characters with an ellipsis. Escape it ({@link Markup#escape}) to
     * carry it as a notification's text.
     *
     * @param text The markup, may be null.
     * @return The excerpt, or null.
     */
    public static String excerpt(String text)
    {
        String plain = Markup.plainText(text, TextFormat.RICH);
        return plain == null ? null : shorten(plain.strip().replaceAll("\\s+", " "), EXCERPT_LENGTH);
    }

    /**
     * Shortens a text to at most a number of characters, ending it with an ellipsis when it was cut.
     *
     * @param text The text.
     * @param max The most characters, at least 1.
     * @return The text, shortened.
     */
    public static String shorten(String text, int max)
    {
        return text.length() <= max ? text : text.substring(0, max - 1) + "\u2026";
    }
}
