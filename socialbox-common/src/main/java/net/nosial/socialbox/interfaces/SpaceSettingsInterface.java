package net.nosial.socialbox.interfaces;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.spaces.SpacePropertyName;
import net.nosial.socialbox.objects.Picture;
import net.nosial.socialbox.objects.spaces.SpaceProperty;

import java.util.List;

public interface SpaceSettingsInterface
{
    /**
     * Returns the space's Auto Cleanup, how long its content is kept (ms), 0 for forever.
     *
     * @return The cleanup.
     */
    long cleanup();

    /**
     * Returns whether the settings are well formed and within the protocol's limits.
     *
     * @return True if valid.
     */
    boolean isValid();

    /**
     * Returns what people read of the space, such as its title and its topic.
     *
     * @return The properties, in order.
     */
    List<SpaceProperty> properties();

    /**
     * Returns one property.
     *
     * @param name The property.
     * @return Its value, null if not set.
     */
    default String property(SpacePropertyName name)
    {
        return SpaceProperty.get(this.properties(), name);
    }

    /**
     * Returns the title.
     *
     * @return The title.
     */
    default String title()
    {
        return this.property(SpacePropertyName.TITLE);
    }

    /**
     * Returns the description.
     *
     * @return The description, null if none.
     */
    default String description()
    {
        return this.property(SpacePropertyName.DESCRIPTION);
    }

    /**
     * Returns the space's picture.
     *
     * @return The picture, null if none.
     */
    Picture picture();

    /**
     * Returns whether accounts of other servers may take part.
     *
     * @return True if remote accounts are allowed.
     */
    boolean remote();

    /**
     * Writes the settings' signed bytes.
     *
     * @param writer The writer.
     * @return The writer.
     */
    LpWriter writeTo(LpWriter writer);
}
