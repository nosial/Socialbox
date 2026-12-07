package net.nosial.socialbox.client.objects.inbox;

import java.util.UUID;
import java.util.List;

/**
 * The state of one message, a record of the sealed {@code inbox.state} collection named by the hexadecimal
 * delivery id. A message without one is unread, in the folder the account's routing gives
 * its type and sender ({@link InboxPreferences}, {@link ContactRule}). The server never sees folders, flags or labels.
 *
 * @param folderUuid The folder, a role name ({@code inbox}, {@code notifications}, {@code sent}, {@code trash}, ...) or a
 *                 custom folder's id; null while the message stays where routing files it.
 * @param flags The flags, any of {@code seen}, {@code flagged}, {@code answered} and {@code forwarded}.
 * @param labels The ids of the labels attached.
 */
public record MailboxState(UUID folderUuid, List<String> flags, List<String> labels)
{
    public static final MailboxState DEFAULT = new MailboxState(null, List.of(), List.of());

    /**
     * Normalizes the lists.
     */
    public MailboxState
    {
        flags = flags == null ? List.of() : List.copyOf(flags);
        labels = labels == null ? List.of() : List.copyOf(labels);
    }

    /**
     * Returns whether a flag is set.
     *
     * @param flag The flag.
     * @return True if set.
     */
    public boolean hasFlag(String flag)
    {
        return this.flags.contains(flag);
    }
}
