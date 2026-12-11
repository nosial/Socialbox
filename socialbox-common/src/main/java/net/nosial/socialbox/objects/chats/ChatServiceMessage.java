package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.enums.chats.ChatRosterEventType;
import net.nosial.socialbox.enums.chats.ChatServiceType;
import net.nosial.socialbox.enums.spaces.SpaceRole;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.files.FileReference;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * A service message of a group chat's transcript (chats section 3.1), one line saying how the group changed, shown in
 * order with the messages. Every one comes from something signed. It is either a log entry signed by its actor (checked
 * against the actor's account log before it is shown) or, for joins and leaves of a public group's roster, an event
 * signed by the origin's host key. Nothing a server says on its own becomes one.
 *
 * @param chat The chat's address.
 * @param type What it tells.
 * @param actor Who acted (the account that joined or left, for roster events).
 * @param target Who was acted on, may be null.
 * @param role The role given (promotions), may be null.
 * @param text The new title or description, null otherwise.
 * @param messageUuid The message acted on (pins, removals), may be null.
 * @param until When a ban or mute ends (ms), 0 for never.
 * @param time When it happened (ms).
 * @param roster Whether it comes from a roster event rather than the log.
 * @param position The entry's log position, or the roster event's change position.
 */
public record ChatServiceMessage(String chat, ChatServiceType type, PeerAddress actor, PeerAddress target, SpaceRole role, String text, UUID messageUuid, long until, long time, boolean roster, long position)
{
    private static final DateTimeFormatter UNTIL = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm").withZone(ZoneId.systemDefault());

    /**
     * Returns an id unique within the chat, to keep each service message once.
     *
     * @return The id.
     */
    public String id()
    {
        return (this.roster ? "roster:" : "log:") + this.position + ":" + this.type.getName();
    }

    /**
     * Returns the service messages a log entry makes, for the state the log stood at before it (which tells, for
     * example, what a settings change changed and whether a role change was a promotion, a demotion or a kick).
     * Entries members do not see as lines (rekeys, purges, withdrawn or declined invitations) make none.
     *
     * @param entry The entry, already checked.
     * @param before The state before it, null when unknown.
     * @return The service messages, in order.
     */
    public static List<ChatServiceMessage> of(ChatEntry entry, ChatState before)
    {
        List<ChatServiceMessage> made = new ArrayList<>(2);
        PeerAddress target = entry.target();
        switch(entry.type())
        {
            case CREATE -> made.add(make(entry, ChatServiceType.CREATED, null, null));
            case SETTINGS ->
            {
                ChatSettings previous = before == null ? null : before.getSettings();
                ChatSettings next = entry.settings();
                boolean title = next != null && (previous == null || !Objects.equals(previous.title(), next.title()));
                boolean description = next != null && previous != null && !Objects.equals(previous.description(), next.description());
                boolean picture = next != null && previous != null && !FileReference.same(previous.picture(), next.picture());
                if(title)
                {
                    made.add(make(entry, ChatServiceType.TITLE_CHANGED, null, next.title()));
                }

                if(description)
                {
                    made.add(make(entry, ChatServiceType.DESCRIPTION_CHANGED, null, next.description()));
                }

                if(picture)
                {
                    made.add(make(entry, ChatServiceType.PICTURE_CHANGED, null, null));
                }

                if(made.isEmpty() || (previous != null && !sameOtherwise(previous, next)))
                {
                    made.add(make(entry, ChatServiceType.SETTINGS_CHANGED, null, null));
                }
            }
            case INVITE -> made.add(make(entry, ChatServiceType.INVITED, entry.role(), null));
            case JOIN -> made.add(make(entry, ChatServiceType.JOINED, null, null));
            case LEAVE -> made.add(make(entry, ChatServiceType.LEFT, null, null));
            case ROLE ->
            {
                SpaceRole was = before == null ? null : before.roleOf(target);
                if(entry.role() == SpaceRole.VISITOR)
                {
                    made.add(make(entry, ChatServiceType.KICKED, null, null));
                }
                else if(entry.role() == SpaceRole.ADMIN)
                {
                    made.add(make(entry, ChatServiceType.PROMOTED, SpaceRole.ADMIN, null));
                }
                else if(was == SpaceRole.ADMIN || was == null)
                {
                    made.add(make(entry, ChatServiceType.DEMOTED, entry.role(), null));
                }
            }
            case TRANSFER -> made.add(make(entry, ChatServiceType.TRANSFERRED, null, null));
            case BAN -> made.add(make(entry, ChatServiceType.BANNED, null, null));
            case UNBAN -> made.add(make(entry, ChatServiceType.UNBANNED, null, null));
            case MUTE -> made.add(make(entry, ChatServiceType.MUTED, null, null));
            case UNMUTE -> made.add(make(entry, ChatServiceType.UNMUTED, null, null));
            case PIN -> made.add(make(entry, ChatServiceType.PINNED, null, null));
            case UNPIN -> made.add(make(entry, ChatServiceType.UNPINNED, null, null));
            case REMOVE_MESSAGE -> made.add(make(entry, ChatServiceType.MESSAGE_REMOVED, null, null));
            case RESTORE_MESSAGE -> made.add(make(entry, ChatServiceType.MESSAGE_RESTORED, null, null));
            case DELETE -> made.add(make(entry, ChatServiceType.DELETED, null, null));
            default ->
            {
            }
        }

        return made;
    }

    /**
     * Returns the service messages a run of log entries makes, replaying them from a state.
     *
     * @param start The state before the first entry (an empty state for a whole log).
     * @param entries The entries, already checked, oldest first.
     * @return The service messages, in order.
     */
    public static List<ChatServiceMessage> replay(ChatState start, List<ChatEntry> entries)
    {
        List<ChatServiceMessage> made = new ArrayList<>();
        ChatState state = start;
        for(ChatEntry entry : entries)
        {
            made.addAll(of(entry, state));
            state = state.apply(entry);
        }

        return made;
    }

    /**
     * Returns the service messages of a roster batch, already checked against the origin's host keys. There is one per
     * join or leave, oldest first, at the batch's change position.
     *
     * @param batch The batch.
     * @return The service messages; changes of an unknown type have none.
     */
    public static List<ChatServiceMessage> of(ChatRosterBatch batch)
    {
        List<ChatServiceMessage> made = new ArrayList<>(batch.changes().size());
        for(ChatRosterChange change : batch.changes())
        {
            ChatServiceType type = change.type() == ChatRosterEventType.JOIN ? ChatServiceType.JOINED : change.type() == ChatRosterEventType.LEAVE ?
                    ChatServiceType.LEFT : null;
            if(type != null)
            {
                made.add(new ChatServiceMessage(batch.chat().toString(), type, change.account(), null, null, null, null, 0, change.time(), true, batch.modseq()));
            }
        }

        return made;
    }

    /**
     * Returns the line as it reads in English.
     *
     * @param names The names shown for accounts.
     * @return The text.
     */
    public String describe(Function<PeerAddress, String> names)
    {
        String actor = this.actor == null ? "Someone" : names.apply(this.actor);
        String target = this.target == null ? "someone" : names.apply(this.target);
        String until = this.until > 0 ? " until " + UNTIL.format(Instant.ofEpochMilli(this.until)) : "";
        return switch(this.type)
        {
            case CREATED -> actor + " created the group";
            case TITLE_CHANGED -> actor + " changed the title to “" + (this.text == null ? "" : this.text) + "”";
            case DESCRIPTION_CHANGED -> this.text == null || this.text.isBlank() ? actor + " removed the description" : actor + " changed the description to “" + this.text + "”";
            case PICTURE_CHANGED -> actor + " changed the group's picture";
            case SETTINGS_CHANGED -> actor + " changed the group's settings";
            case INVITED -> actor + " invited " + target + (this.role == SpaceRole.ADMIN ? " as an administrator" : "");
            case JOINED -> actor + " joined";
            case LEFT -> actor + " left";
            case KICKED -> actor + " removed " + target;
            case PROMOTED -> actor + " made " + target + " an administrator";
            case DEMOTED -> actor + " made " + target + " a member";
            case BANNED -> actor + " banned " + target + until;
            case UNBANNED -> actor + " lifted the ban on " + target;
            case MUTED -> actor + " muted " + target + until;
            case UNMUTED -> actor + " unmuted " + target;
            case PINNED -> actor + " pinned a message";
            case UNPINNED -> actor + " unpinned a message";
            case MESSAGE_REMOVED -> actor + " removed a message of " + target;
            case MESSAGE_RESTORED -> actor + " restored a message of " + target;
            case TRANSFERRED -> actor + " handed the group to " + target;
            case DELETED -> actor + " deleted the group";
            default -> actor + " changed the group";
        };
    }

    /**
     * Creates a service message from a chat log entry and the supplied message details.
     *
     * @param entry The chat entry providing the chat, actor, target, message UUID, expiration time, timestamp, and sequence.
     * @param type The service message type.
     * @param role The related space role, if any.
     * @param text The service message text.
     * @return The created service message.
     */
    private static ChatServiceMessage make(ChatEntry entry, ChatServiceType type, SpaceRole role, String text)
    {
        return new ChatServiceMessage(entry.chat().toString(), type, entry.actor(), entry.target(), role, text, entry.messageUuid(), entry.until(), entry.time(), false, entry.seq());
    }

    /**
     * Returns whether the compared chat settings are otherwise unchanged for the settings relevant to service-message
     * generation. A null second settings value is treated as matching; otherwise, the comparison ignores fields not copied
     * into the normalized settings values.
     *
     * @param a The reference chat settings.
     * @param b The chat settings to compare, or null.
     * @return true if the relevant settings are the same, or if b is null; false otherwise.
     */
    private static boolean sameOtherwise(ChatSettings a, ChatSettings b)
    {
        return b == null || new ChatSettings(null, null, a.posting(), a.join(), a.files(), a.reactions(), a.slowMode(), a.history(), a.listed(),
                a.remote(), a.cleanup(), null, a.newcomerWait()).equals(new ChatSettings(null, null, b.posting(), b.join(), b.files(), b.reactions(), b.slowMode(),
                b.history(), b.listed(), b.remote(), b.cleanup(), null, b.newcomerWait()));
    }
}
