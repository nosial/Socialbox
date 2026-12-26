package net.nosial.socialbox.objects.bots;

import net.nosial.socialbox.enums.bots.BotFeature;

import java.util.List;

/**
 * What resolving a bot shows besides its account (bots function set), what it may do, the commands it answers, and
 * who holds its keys. It never names the bot's owner.
 *
 * @param features The features it has, allowed by its server and enabled by its owner.
 * @param commands The commands it answers.
 * @param custody Who holds its account key, {@code server} (its server can act as the bot).
 * @param requirements What it asks for.
 */
public record BotProfile(List<BotFeature> features, List<BotCommand> commands, String custody, BotRequirements requirements)
{
    public static final String CUSTODY_SERVER = "server";

    /**
     * Normalizes the lists.
     */
    public BotProfile
    {
        features = features == null ? List.of() : List.copyOf(features);
        commands = commands == null ? List.of() : List.copyOf(commands);
        requirements = requirements == null ? BotRequirements.NONE : requirements;
    }

    /**
     * Returns whether the bot has a feature.
     *
     * @param feature The feature.
     * @return True if it has it.
     */
    public boolean has(BotFeature feature)
    {
        return this.features.contains(feature);
    }
}
