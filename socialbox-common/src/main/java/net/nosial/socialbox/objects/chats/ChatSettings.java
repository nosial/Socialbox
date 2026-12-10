package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.interfaces.SpaceSettingsInterface;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.spaces.SpaceJoin;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.objects.files.FileReference;

/**
 * What a group chat allows, set by its owner and the administrators it allows to. Every feature is a setting
 *
 * @param title The title, 1 to 300 characters.
 * @param description The description, at most 10,000 characters, may be null.
 * @param posting Who may write.
 * @param join How accounts join.
 * @param files Whether messages may carry files and media.
 * @param reactions Whether members react.
 * @param slowMode The seconds between an account's messages, 0 to 86,400.
 * @param history Whether new members see earlier messages.
 * @param listed Whether a public group is listed in the directory.
 * @param remote Whether accounts of other domains may write.
 * @param cleanup Auto Cleanup, content inactive for longer than this is removed by the origin (ms); 0 keeps it. On by
 *                default (two weeks); pinned content and governance are always kept.
 * @param picture The group's display picture, a file of the group's container; null if none.
 */
public record ChatSettings(String title, String description, SpacePosting posting, SpaceJoin join, boolean files, boolean reactions, int slowMode,
                           boolean history, boolean listed, boolean remote, long cleanup, FileReference picture) implements SpaceSettingsInterface
{
    /**
     * The default Auto Cleanup, content inactive for two weeks is removed (ms).
     */
    public static final long DEFAULT_CLEANUP = ProtocolConstant.SPACE_DEFAULT_CLEANUP.getDefault();

    /**
     * The longest slow mode, a day (seconds).
     */
    public static final int MAX_SLOW_MODE = 86_400;

    /**
     * Creates settings with the default Auto Cleanup.
     *
     * @param title The title.
     * @param description The description, may be null.
     * @param posting Who writes.
     * @param join Who joins.
     * @param files Whether messages carry files.
     * @param reactions Whether reactions are allowed.
     * @param slowMode The seconds between a member's messages, 0 for none.
     * @param history Whether new members read earlier messages.
     * @param listed Whether the directory lists it.
     * @param remote Whether accounts of other servers take part.
     */
    public ChatSettings(String title, String description, SpacePosting posting, SpaceJoin join, boolean files, boolean reactions, int slowMode,
                        boolean history, boolean listed, boolean remote)
    {
        this(title, description, posting, join, files, reactions, slowMode, history, listed, remote, DEFAULT_CLEANUP, null);
    }

    /**
     * Creates settings without a picture.
     *
     * @param title The title.
     * @param description The description, may be null.
     * @param posting Who writes.
     * @param join Who joins.
     * @param files Whether messages carry files.
     * @param reactions Whether reactions are allowed.
     * @param slowMode The seconds between a member's messages, 0 for none.
     * @param history Whether new members read earlier messages.
     * @param listed Whether the directory lists it.
     * @param remote Whether accounts of other servers take part.
     * @param cleanup The Auto Cleanup (ms), 0 to keep content.
     */
    public ChatSettings(String title, String description, SpacePosting posting, SpaceJoin join, boolean files, boolean reactions, int slowMode,
                        boolean history, boolean listed, boolean remote, long cleanup)
    {
        this(title, description, posting, join, files, reactions, slowMode, history, listed, remote, cleanup, null);
    }

    /**
     * Returns these settings with another display picture.
     *
     * @param picture The picture, null for none.
     * @return The settings.
     */
    public ChatSettings withPicture(FileReference picture)
    {
        return new ChatSettings(this.title, this.description, this.posting, this.join, this.files, this.reactions, this.slowMode, this.history,
                this.listed, this.remote, this.cleanup, picture);
    }

    /**
     * The settings of an open group, everyone joins and writes, with files and reactions.
     *
     * @param title The title.
     * @param description The description, may be null.
     * @return The settings.
     */
    public static ChatSettings group(String title, String description)
    {
        return new ChatSettings(title, description, SpacePosting.MEMBERS, SpaceJoin.OPEN, true, true, 0, true, true, true);
    }

    /**
     * The settings of a channel, only the owner and administrators with POST write; members read and react.
     *
     * @param title The title.
     * @param description The description, may be null.
     * @return The settings.
     */
    public static ChatSettings channel(String title, String description)
    {
        return new ChatSettings(title, description, SpacePosting.ADMINS, SpaceJoin.OPEN, true, true, 0, true, true, true);
    }

    /**
     * The settings of a private group, invite only, members write.
     *
     * @param title The title.
     * @param description The description, may be null.
     * @return The settings.
     */
    public static ChatSettings privateGroup(String title, String description)
    {
        return new ChatSettings(title, description, SpacePosting.MEMBERS, SpaceJoin.INVITE, true, true, 0, true, false, true);
    }

    /**
     * Returns whether the settings are valid.
     *
     * @return True if valid.
     */
    public boolean isValid()
    {
        return Validate.text(this.title, (int) ProtocolConstant.SPACE_MAX_TITLE.getDefault()) &&
                this.posting != null && this.join != null && (this.description == null ||
                this.description.length() <= ProtocolConstant.SPACE_MAX_DESCRIPTION.getDefault()) && this.slowMode >= 0 && this.slowMode <= MAX_SLOW_MODE &&
                this.cleanup >= 0 && (this.picture == null || this.picture.isWellFormed());
    }

    /**
     * Writes the settings into a signing input.
     *
     * @param writer The writer.
     * @return The writer.
     */
    public LpWriter writeTo(LpWriter writer)
    {
        writer.str(this.title).str(this.description).str(this.posting.getName()).str(this.join.getName()).bool(this.files)
                .bool(this.reactions).integer(this.slowMode).bool(this.history).bool(this.listed).bool(this.remote).integer(this.cleanup);
        return FileReference.writeOptional(writer, this.picture);
    }
}
