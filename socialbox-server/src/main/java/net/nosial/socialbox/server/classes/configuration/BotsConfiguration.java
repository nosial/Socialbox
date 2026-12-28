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

package net.nosial.socialbox.server.classes.configuration;

import net.nosial.socialbox.enums.bots.BotFeature;
import net.nosial.socialbox.interfaces.NamedEnumInterface;
import net.nosial.socialbox.server.classes.Configuration;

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
        Set<BotFeature> allowed = EnumSet.noneOf(BotFeature.class);
        for(String name : Configuration.getList("bots.features"))
        {
            if(name.equalsIgnoreCase("all"))
            {
                allowed.addAll(EnumSet.complementOf(EnumSet.of(BotFeature.UNKNOWN)));
                continue;
            }

            BotFeature feature = NamedEnumInterface.fromName(BotFeature.class, name);
            if(feature == null || feature == BotFeature.UNKNOWN)
            {
                throw new IllegalStateException("bots.features names '" + name + "', which is not a feature of bots");
            }

            allowed.add(feature);
        }

        return new BotsConfiguration(Configuration.getInt("bots.max_per_account", 0, Integer.MAX_VALUE),
                Set.copyOf(allowed), Configuration.getDouble("bots.rate_scale", 0.1, 100.0),
                Configuration.getDouble("bots.remote_rate_scale", 0.1, 100.0),
                Configuration.getBoolean("bots.accept_remote"));
    }
}
