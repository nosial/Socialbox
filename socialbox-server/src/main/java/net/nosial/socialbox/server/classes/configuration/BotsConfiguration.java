package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.server.classes.Configuration;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

/**
 * The {@code bots} section. Whether accounts may create bots at all is the {@code bots} function set
 * ({@code capabilities.enabled}); this sets how many, which features this server allows its bots, how much more
 * traffic bots may make, and whether other servers' bots are served (which holds whether or not the function set runs).
 *
 * @param maxPerAccount The most bots one account owns.
 * @param features The features this server allows its bots.
 * @param rateScale The factor this server's bots' per-session and per-account rate limits are multiplied by.
 * @param remoteRateScale The factor other servers' bots' rate limits are multiplied by.
 * @param acceptRemote Whether other servers' bots may sign in, deliver mail and write to spaces here.
 */
public record BotsConfiguration(int maxPerAccount, Set<BotFeature> features, double rateScale, double remoteRateScale, boolean acceptRemote)
{
    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static BotsConfiguration load()
    {
        String features = Configuration.getString("bots.features");
        Set<BotFeature> allowed = EnumSet.noneOf(BotFeature.class);
        if("all".equalsIgnoreCase(features.strip()))
        {
            allowed.addAll(EnumSet.complementOf(EnumSet.of(BotFeature.UNKNOWN)));
        }
        else
        {
            Arrays.stream(features.split(",")).map(String::strip).filter(name -> !name.isEmpty())
                    .map(name -> NamedEnumInterface.fromName(BotFeature.class, name)).filter(feature -> feature != BotFeature.UNKNOWN).forEach(allowed::add);
        }

        return new BotsConfiguration(Math.max(0, Configuration.getInt("bots.max_per_account")),
                Set.copyOf(allowed), Math.clamp(Double.parseDouble(Configuration.getString("bots.rate_scale")), 0.1, 100.0),
                Math.clamp(Double.parseDouble(Configuration.getString("bots.remote_rate_scale")), 0.1, 100.0),
                Configuration.getBoolean("bots.accept_remote"));
    }
}
