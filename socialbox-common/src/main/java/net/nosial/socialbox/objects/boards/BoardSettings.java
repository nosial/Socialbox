package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.classes.Validate;
import net.nosial.socialbox.interfaces.SpaceSettingsInterface;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.boards.BoardMode;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.files.FileReference;

/**
 * What a board allows, set by its owners and administrators. Every feature is a setting, so one model covers a
 * discussion board (everyone posts and comments), a broadcast (the owner and administrators post, everyone else reads,
 * votes and comments) and a personal board; the two {@link BoardMode modes} are presets over these settings.
 * <p>
 * Nobody joins a public or personal board. anyone who is not banned reads it and writes on it as its settings allow,
 * and follows it on its own devices only. Its only roles are its owner and the administrators the owner invited. A
 * private board is read by its members, who join it by invitation.
 *
 * @param title The title shown for the board.
 * @param description The description, may be null.
 * @param posting Who may start posts (and so the board's {@link #mode()}).
 * @param comments Whether posts take comments.
 * @param votes Whether posts and comments take votes.
 * @param media Whether posts may carry files.
 * @param remote Whether accounts of other domains may write (post, comment, vote); the owner and administrators always may.
 * @param listed Whether the board is listed in its server's directory.
 * @param cleanup Auto Cleanup, content inactive for longer than this is removed by the origin (ms); 0 keeps it. On by
 *                default (two weeks); pinned content and governance are always kept.
 * @param picture The board's display picture (core section 12.1), a file of the board's container; null if none.
 * @param newcomerWait The seconds after an author's first item on a public board before its items may carry files, links
 *                     or shared items, 0 to 604,800.
 */
public record BoardSettings(String title, String description, SpacePosting posting, boolean comments, boolean votes, boolean media, boolean remote,
                            boolean listed, long cleanup, FileReference picture, int newcomerWait) implements SpaceSettingsInterface
{
    public static final long DEFAULT_CLEANUP = ProtocolConstant.SPACE_DEFAULT_CLEANUP.getDefault();

    /**
     * Creates settings without a newcomer wait.
     *
     * @param title The title.
     * @param description The description, may be null.
     * @param posting Who posts.
     * @param comments Whether comments are allowed.
     * @param votes Whether votes are allowed.
     * @param media Whether posts carry files.
     * @param remote Whether accounts of other servers take part.
     * @param listed Whether the directory lists it.
     * @param cleanup The Auto Cleanup (ms), 0 to keep content.
     * @param picture The picture, null for none.
     */
    public BoardSettings(String title, String description, SpacePosting posting, boolean comments, boolean votes, boolean media, boolean remote, boolean listed,
                         long cleanup, FileReference picture)
    {
        this(title, description, posting, comments, votes, media, remote, listed, cleanup, picture, 0);
    }

    /**
     * Creates settings with the default Auto Cleanup.
     *
     * @param title The title.
     * @param description The description, may be null.
     * @param posting Who posts.
     * @param comments Whether comments are allowed.
     * @param votes Whether votes are allowed.
     * @param media Whether posts carry files.
     * @param remote Whether accounts of other servers take part.
     * @param listed Whether the directory lists it.
     */
    public BoardSettings(String title, String description, SpacePosting posting, boolean comments, boolean votes, boolean media, boolean remote, boolean listed)
    {
        this(title, description, posting, comments, votes, media, remote, listed, DEFAULT_CLEANUP, null);
    }

    /**
     * Creates settings without a picture.
     *
     * @param title The title.
     * @param description The description, may be null.
     * @param posting Who posts.
     * @param comments Whether comments are allowed.
     * @param votes Whether votes are allowed.
     * @param media Whether posts carry files.
     * @param remote Whether accounts of other servers take part.
     * @param listed Whether the directory lists it.
     * @param cleanup The Auto Cleanup (ms), 0 to keep content.
     */
    public BoardSettings(String title, String description, SpacePosting posting, boolean comments, boolean votes, boolean media, boolean remote, boolean listed, long cleanup)
    {
        this(title, description, posting, comments, votes, media, remote, listed, cleanup, null);
    }

    /**
     * Returns these settings with another display picture.
     *
     * @param picture The picture, null for none.
     * @return The settings.
     */
    public BoardSettings withPicture(FileReference picture)
    {
        return new BoardSettings(this.title, this.description, this.posting, this.comments, this.votes, this.media, this.remote, this.listed, this.cleanup, picture,
                this.newcomerWait);
    }

    /**
     * The settings of a personal board. a broadcast of its owner (and of the administrators it invites to post), that
     * everyone may comment on and vote on; not listed.
     *
     * @param title The title.
     * @return The settings.
     */
    public static BoardSettings personal(String title)
    {
        return new BoardSettings(title, null, SpacePosting.ADMINS, true, true, true, true, false);
    }

    /**
     * The settings of a discussion board ({@link BoardMode#DISCUSSION}), everyone posts, comments and votes.
     *
     * @param title The title.
     * @param description The description, may be null.
     * @return The settings.
     */
    public static BoardSettings community(String title, String description)
    {
        return new BoardSettings(title, description, SpacePosting.EVERYONE, true, true, true, true, true);
    }

    /**
     * The settings of a broadcast ({@link BoardMode#BROADCAST}), the owner and administrators with POST post; everyone
     * else reads, comments and votes (both can be turned off).
     *
     * @param title The title.
     * @param description The description, may be null.
     * @return The settings.
     */
    public static BoardSettings broadcast(String title, String description)
    {
        return new BoardSettings(title, description, SpacePosting.ADMINS, true, true, true, true, true);
    }

    /**
     * Returns the board's mode, which follows from who may start posts.
     *
     * @return The mode.
     */
    public BoardMode mode()
    {
        return BoardMode.of(this.posting);
    }

    /**
     * Returns these settings in a mode, a discussion lets everyone post, a broadcast its owner and administrators with
     * POST. Settings already in the mode are returned as they are; every other setting is kept.
     *
     * @param mode The mode.
     * @return The settings.
     */
    public BoardSettings withMode(BoardMode mode)
    {
        if(mode == null || mode == this.mode())
        {
            return this;
        }

        return new BoardSettings(this.title, this.description, mode == BoardMode.BROADCAST ? SpacePosting.ADMINS : SpacePosting.EVERYONE, this.comments,
                this.votes, this.media, this.remote, this.listed, this.cleanup, this.picture, this.newcomerWait);
    }

    /**
     * Returns whether the settings are acceptable, a title of 1 to 300 characters, a description of at most 10000, and
     * a well-formed picture reference if any (the picture's own rules are checked against the board's address).
     *
     * @return True if valid.
     */
    public boolean isValid()
    {
        return Validate.text(this.title, (int) ProtocolConstant.SPACE_MAX_TITLE.getDefault()) &&
                this.posting != null && (this.description == null || this.description.length() <= ProtocolConstant.SPACE_MAX_DESCRIPTION.getDefault()) && this.cleanup >= 0 &&
                this.newcomerWait >= 0 && this.newcomerWait <= ChatSettings.MAX_NEWCOMER_WAIT && (this.picture == null || this.picture.isWellFormed());
    }

    /**
     * Writes the settings' canonical bytes; the picture follows the cleanup as {@code bool(present) [|| picture]}, and the
     * newcomer wait comes last.
     *
     * @param writer The writer.
     * @return The writer.
     */
    public LpWriter writeTo(LpWriter writer)
    {
        writer.str(this.title).str(this.description).str(this.posting.getName()).bool(this.comments).bool(this.votes).bool(this.media)
                .bool(this.remote).bool(this.listed).integer(this.cleanup);
        return FileReference.writeOptional(writer, this.picture).integer(this.newcomerWait);
    }
}
