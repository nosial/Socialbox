package net.nosial.socialbox.client.objects.inbox;

import net.nosial.socialbox.classes.Uuids;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.cryptography.DomainLabel;
import net.nosial.socialbox.objects.Folder;

import java.util.List;
import java.util.UUID;

public final class MailFolder
{
    public static final UUID INBOX = standard("inbox");
    public static final UUID NOTIFICATIONS = standard("notifications");
    public static final UUID INVITATIONS = standard("invitations");
    public static final UUID SHARED = standard("shared");
    public static final UUID SENT = standard("sent");
    public static final UUID ARCHIVE = standard("archive");
    public static final UUID SPAM = standard("spam");
    public static final UUID TRASH = standard("trash");

    public static final String FLAG_SEEN = "seen";
    public static final String FLAG_FLAGGED = "flagged";
    public static final String FLAG_ANSWERED = "answered";
    public static final String FLAG_FORWARDED = "forwarded";
    public static final String FLAG_RECEIPT = "receipt";

    /**
     * The prefix of the flag that records how an invitation or a notification's action was answered, for example
     * {@code answer:accept}, {@code answer:decline} or {@code answer:action:<id>}. Every device reads it to show the
     * message as answered.
     */
    public static final String ANSWER_PREFIX = "answer:";

    /**
     * The standard folders, in the order clients show them.
     */
    public static final List<Folder> STANDARD = List.of(new Folder(INBOX, "Inbox", null, 0, 0),
            new Folder(NOTIFICATIONS, "Notifications", null, 0, 0), new Folder(INVITATIONS, "Invitations", null, 0, 0),
            new Folder(SHARED, "Shared", null, 0, 0), new Folder(SENT, "Sent", null, 0, 0),
            new Folder(ARCHIVE, "Archive", null, 0, 0), new Folder(SPAM, "Spam", null, 0, 0), new Folder(TRASH, "Trash", null, 0, 0));

    /**
     * Returns the fixed identifier of a standard folder.
     *
     * @param name The folder's standard name.
     * @return The identifier.
     */
    public static UUID standard(String name)
    {
        return Uuids.fromHash(Cryptography.hash(LpWriter.label(DomainLabel.INBOX_FOLDER).str(name).toByteArray()));
    }

    /**
     * Returns whether a folder is one of the standard ones, which cannot be renamed, moved or deleted.
     *
     * @param folderUuid The folder.
     * @return True if standard.
     */
    public static boolean isStandard(UUID folderUuid)
    {
        return STANDARD.stream().anyMatch(folder -> folder.folderUuid().equals(folderUuid));
    }
}
