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

package net.nosial.socialbox.objects.chats;

import net.nosial.socialbox.interfaces.SpaceSettingsInterface;
import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.ProtocolConstant;
import net.nosial.socialbox.enums.spaces.SpaceJoin;
import net.nosial.socialbox.enums.spaces.SpacePosting;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.spaces.SpaceProperty;
import net.nosial.socialbox.enums.spaces.SpacePropertyName;

import java.util.List;

/**
 * What a group chat allows, set by its owner and the administrators it allows to. Every feature is a setting
 *
 * @param properties What people read of it, such as its title and its topic ({@link SpacePropertyName}).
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
 * @param picture The group's display picture, null if none.
 * @param newcomerWait The seconds a member who joined a public group waits before its messages may carry files, links or
 *                     forwards, 0 to 604,800.
 */
public record ChatSettings(List<SpaceProperty> properties, SpacePosting posting, SpaceJoin join, boolean files, boolean reactions, int slowMode,
                           boolean history, boolean listed, boolean remote, long cleanup, Picture picture, int newcomerWait) implements SpaceSettingsInterface
{
    public static final long DEFAULT_CLEANUP = ProtocolConstant.SPACE_DEFAULT_CLEANUP.getDefault();
    public static final int MAX_SLOW_MODE = 86_400;
    public static final int MAX_NEWCOMER_WAIT = 604_800;

    /**
     * Normalizes the properties.
     */
    public ChatSettings
    {
        properties = properties == null ? List.of() : List.copyOf(properties);
    }

    /**
     * Creates settings with a title and a description.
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
     * @param picture The picture, null for none.
     * @param newcomerWait The seconds newcomers wait, 0 for none.
     */
    public ChatSettings(String title, String description, SpacePosting posting, SpaceJoin join, boolean files, boolean reactions, int slowMode, boolean history,
                        boolean listed, boolean remote, long cleanup, Picture picture, int newcomerWait)
    {
        this(SpaceProperty.of(title, description), posting, join, files, reactions, slowMode, history, listed, remote, cleanup, picture, newcomerWait);
    }

    /**
     * Creates settings without a newcomer wait.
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
     * @param picture The picture, null for none.
     */
    public ChatSettings(String title, String description, SpacePosting posting, SpaceJoin join, boolean files, boolean reactions, int slowMode,
                        boolean history, boolean listed, boolean remote, long cleanup, Picture picture)
    {
        this(title, description, posting, join, files, reactions, slowMode, history, listed, remote, cleanup, picture, 0);
    }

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
     * Returns these settings with a property set or removed.
     *
     * @param name The property.
     * @param value The value, null or blank to remove it.
     * @return The settings.
     */
    public ChatSettings withProperty(SpacePropertyName name, String value)
    {
        return new ChatSettings(SpaceProperty.with(this.properties, name, value), this.posting, this.join, this.files, this.reactions, this.slowMode, this.history, this.listed, this.remote, this.cleanup,
                this.picture, this.newcomerWait);
    }

    /**
     * Returns these settings with another display picture.
     *
     * @param picture The picture, null for none.
     * @return The settings.
     */
    public ChatSettings withPicture(Picture picture)
    {
        return new ChatSettings(this.properties, this.posting, this.join, this.files, this.reactions, this.slowMode, this.history,
                this.listed, this.remote, this.cleanup, picture, this.newcomerWait);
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
        return SpaceProperty.areValid(this.properties) &&
                this.posting != null && this.join != null && this.slowMode >= 0 && this.slowMode <= MAX_SLOW_MODE &&
                this.newcomerWait >= 0 && this.newcomerWait <= MAX_NEWCOMER_WAIT &&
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
        SpaceProperty.write(writer, this.properties).str(this.posting.getName()).str(this.join.getName()).bool(this.files)
                .bool(this.reactions).integer(this.slowMode).bool(this.history).bool(this.listed).bool(this.remote).integer(this.cleanup);
        return Picture.writeOptional(writer, this.picture).integer(this.newcomerWait);
    }
}
