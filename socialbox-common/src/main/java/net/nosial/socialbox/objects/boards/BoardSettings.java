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

package net.nosial.socialbox.objects.boards;

import net.nosial.socialbox.interfaces.SpaceSettingsInterface;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.boards.BoardMode;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.objects.chats.ChatSettings;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.spaces.SpaceProperty;
import net.nosial.socialbox.enums.spaces.SpacePropertyName;

import java.util.List;

/**
 * What a board allows, set by its owners and administrators. Every feature is a setting, so one model covers a
 * discussion board (everyone posts and comments), a broadcast (the owner and administrators post, everyone else reads,
 * votes and comments) and a personal board; the two {@link BoardMode modes} are presets over these settings.
 *
 * @param properties What people read of it, such as its title and its topic ({@link SpacePropertyName}).
 * @param posting Who may start posts (and so the board's {@link #mode()}).
 * @param comments Whether posts take comments.
 * @param votes Whether posts and comments take votes.
 * @param media Whether posts may carry files.
 * @param remote Whether accounts of other domains may write (post, comment, vote); the owner and administrators always may.
 * @param listed Whether the board is listed in its server's directory.
 * @param cleanup Auto Cleanup, content inactive for longer than this is removed by the origin (ms); 0 keeps it. On by
 *                default (two weeks); pinned content and governance are always kept.
 * @param picture The board's display picture, null if none.
 * @param newcomerWait The seconds after an author's first item on a public board before its items may carry files, links
 *                     or shared items, 0 to 604,800.
 */
public record BoardSettings(List<SpaceProperty> properties, SpacePosting posting, boolean comments, boolean votes, boolean media, boolean remote,
                            boolean listed, long cleanup, Picture picture, int newcomerWait) implements SpaceSettingsInterface
{
    public static final long DEFAULT_CLEANUP = ProtocolConstant.SPACE_DEFAULT_CLEANUP.getDefault();

    public BoardSettings
    {
        properties = properties == null ? List.of() : List.copyOf(properties);
    }

    /**
     * Creates settings with a title and a description.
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
     * @param newcomerWait The seconds newcomers wait, 0 for none.
     */
    public BoardSettings(String title, String description, SpacePosting posting, boolean comments, boolean votes, boolean media, boolean remote, boolean listed, long cleanup,
                         Picture picture, int newcomerWait)
    {
        this(SpaceProperty.of(title, description), posting, comments, votes, media, remote, listed, cleanup, picture, newcomerWait);
    }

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
                         long cleanup, Picture picture)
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
     * Returns these settings with a property set or removed.
     *
     * @param name The property.
     * @param value The value, null or blank to remove it.
     * @return The settings.
     */
    public BoardSettings withProperty(SpacePropertyName name, String value)
    {
        return new BoardSettings(SpaceProperty.with(this.properties, name, value), this.posting, this.comments, this.votes, this.media, this.remote, this.listed, this.cleanup, this.picture, this.newcomerWait);
    }

    /**
     * Returns these settings with another display picture.
     *
     * @param picture The picture, null for none.
     * @return The settings.
     */
    public BoardSettings withPicture(Picture picture)
    {
        return new BoardSettings(this.properties, this.posting, this.comments, this.votes, this.media, this.remote, this.listed, this.cleanup, picture,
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

        return new BoardSettings(this.properties, mode == BoardMode.BROADCAST ? SpacePosting.ADMINS : SpacePosting.EVERYONE, this.comments,
                this.votes, this.media, this.remote, this.listed, this.cleanup, this.picture, this.newcomerWait);
    }

    /**
     * Returns whether the settings are acceptable, with valid properties and a well-formed picture if any.
     *
     * @return True if valid.
     */
    public boolean isValid()
    {
        return SpaceProperty.areValid(this.properties) &&
                this.posting != null && this.cleanup >= 0 &&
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
        SpaceProperty.write(writer, this.properties).str(this.posting.getName()).bool(this.comments).bool(this.votes).bool(this.media)
                .bool(this.remote).bool(this.listed).integer(this.cleanup);
        return Picture.writeOptional(writer, this.picture).integer(this.newcomerWait);
    }
}
