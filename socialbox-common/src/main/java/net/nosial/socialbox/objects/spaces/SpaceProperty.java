package net.nosial.socialbox.objects.spaces;

import net.nosial.socialbox.classes.encoding.LpWriter;
import net.nosial.socialbox.enums.spaces.SpacePropertyName;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public record SpaceProperty(SpacePropertyName name, String value)
{
    /**
     * Returns the properties of a space that has only a title and a description.
     *
     * @param title The title, null for none.
     * @param description The description, null or blank for none.
     * @return The properties.
     */
    public static List<SpaceProperty> of(String title, String description)
    {
        return with(with(List.of(), SpacePropertyName.TITLE, title), SpacePropertyName.DESCRIPTION, description);
    }

    /**
     * Returns a property's value.
     *
     * @param properties The properties.
     * @param name The property.
     * @return The value, null if not set.
     */
    public static String get(List<SpaceProperty> properties, SpacePropertyName name)
    {
        return properties.stream().filter(property -> property.name() == name).map(SpaceProperty::value).findFirst().orElse(null);
    }

    /**
     * Returns the properties with one set or removed.
     *
     * @param properties The properties.
     * @param name The property.
     * @param value The value, null or blank to remove it.
     * @return The new properties, in order.
     */
    public static List<SpaceProperty> with(List<SpaceProperty> properties, SpacePropertyName name, String value)
    {
        List<SpaceProperty> next = new ArrayList<>(properties);
        next.removeIf(property -> property.name() == name);
        if(value != null && !value.isBlank())
        {
            next.add(new SpaceProperty(name, value));
            next.sort(Comparator.comparing(SpaceProperty::name));
        }

        return List.copyOf(next);
    }

    /**
     * Returns what changed between two sets of properties.
     *
     * @param before The properties before.
     * @param after The properties after.
     * @return The changed ones with their new values, null for those removed.
     */
    public static List<SpaceProperty> changes(List<SpaceProperty> before, List<SpaceProperty> after)
    {
        List<SpaceProperty> changed = new ArrayList<>();
        for(SpacePropertyName name : SpacePropertyName.values())
        {
            String value = get(after, name);
            if(value == null ? get(before, name) != null : !value.equals(get(before, name)))
            {
                changed.add(new SpaceProperty(name, value));
            }
        }

        return changed;
    }

    /**
     * Returns whether a space may have these properties, which are a title and valid values, each name once and in order.
     *
     * @param properties The properties.
     * @return True if valid.
     */
    public static boolean areValid(List<SpaceProperty> properties)
    {
        if(properties.isEmpty() || properties.getFirst().name() != SpacePropertyName.TITLE)
        {
            return false;
        }

        SpacePropertyName previous = null;
        for(SpaceProperty property : properties)
        {
            if(property.name() == null || (previous != null && property.name().compareTo(previous) <= 0) || !property.name().validate(property.value()))
            {
                return false;
            }

            previous = property.name();
        }

        return true;
    }

    /**
     * Writes the properties for the settings' signed bytes, as {@code int(count)} and {@code str(name) || str(value)} of
     * each.
     *
     * @param writer The writer.
     * @param properties The properties.
     * @return The writer.
     */
    public static LpWriter write(LpWriter writer, List<SpaceProperty> properties)
    {
        writer.integer(properties.size());
        properties.forEach(property -> writer.str(property.name() == null ? null : property.name().getName()).str(property.value()));
        return writer;
    }
}
