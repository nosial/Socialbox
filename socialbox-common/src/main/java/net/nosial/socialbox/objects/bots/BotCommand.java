package net.nosial.socialbox.objects.bots;

import net.nosial.socialbox.classes.Validate;
import java.util.regex.Pattern;

/**
 * A command a bot answers, shown by clients for completion and written {@code /name} or {@code /name:bot@domain}.
 *
 * @param command The command's name, 1 to 32 characters of {@code [a-z0-9_]}.
 * @param description What it does, at most 256 characters.
 */
public record BotCommand(String command, String description)
{
    /**
     * The shape of a command's name.
     */
    public static final String NAME_REGEX = "[a-z0-9_]{1,32}";
    public static final Pattern NAME = Pattern.compile("^" + NAME_REGEX + "$");
    public static final int MAX_DESCRIPTION = 256;

    /**
     * Returns whether the command has a sane shape.
     *
     * @return True if well formed.
     */
    public boolean isWellFormed()
    {
        return this.command != null && NAME.matcher(this.command).matches() && Validate.optionalText(this.description, MAX_DESCRIPTION);
    }
}
