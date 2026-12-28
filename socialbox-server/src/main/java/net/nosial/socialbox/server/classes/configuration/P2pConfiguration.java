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

import net.nosial.socialbox.objects.p2p.IceServer;
import net.nosial.socialbox.server.classes.Configuration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * The {@code p2p} section. It names the STUN and TURN servers this server's accounts use, and where their TURN
 * credentials come from. They are signed with a secret shared with the TURN server (coturn's {@code static-auth-secret}),
 * or taken from a TURN service's credential API, which then also names the TURN servers. It also holds the policy of
 * call signal mailboxes. TURN servers are left out when no secret is set, because their credentials could not be made.
 *
 * @param stunUrls The STUN servers' {@code stun:} URLs.
 * @param turnUrls The TURN servers' {@code turn:} and {@code turns:} URLs, empty when the API is used.
 * @param turnSecret The secret shared with the TURN servers, empty for none.
 * @param turnApiUrl The {@code https:} URL of the TURN service's credential API, empty for none.
 * @param turnApiToken The bearer token of the credential API, empty for none.
 * @param turnTtl How long TURN credentials last (ms).
 * @param mailboxMax The most envelopes one mailbox keeps.
 * @param maxCallSessionsPerNetwork The most sessions from one network in one group call, so one host cannot fill a call
 *                                  with sessions. Networks exempt from rate limits are not counted.
 * @param maxCallSessionsPerAccount The most devices of one account in a public scope's call.
 */
public record P2pConfiguration(List<String> stunUrls, List<String> turnUrls, String turnSecret, String turnApiUrl, String turnApiToken,
                               long turnTtl, int mailboxMax, int maxCallSessionsPerNetwork, int maxCallSessionsPerAccount)
{
    private static final Logger log = LoggerFactory.getLogger(P2pConfiguration.class);
    public static final long MIN_TURN_TTL = 60_000;
    public static final long MAX_TURN_TTL = 86_400_000;
    public static final int MAX_MAILBOX = 4_096;

    /**
     * Loads the section.
     *
     * @return The section.
     */
    public static P2pConfiguration load()
    {
        String secret = Configuration.getString("p2p.turn_secret");
        List<String> turn = urls(Configuration.getList("p2p.turn_urls"), "turn:", "turns:");
        String apiUrl = Configuration.getString("p2p.turn_api_url");
        String apiToken = Configuration.getString("p2p.turn_api_token");
        if(!apiUrl.isEmpty() && (!IceServer.isUrl(apiUrl, "https://") || apiToken.isEmpty()))
        {
            // The token is a bearer secret, so it only ever travels over TLS
            log.warn("Ignoring p2p.turn_api_url, which needs an https:// URL and p2p.turn_api_token");
            apiUrl = "";
        }

        if(!apiUrl.isEmpty())
        {
            if(!turn.isEmpty() || !secret.isEmpty())
            {
                log.warn("Ignoring p2p.turn_urls and p2p.turn_secret, because p2p.turn_api_url names the TURN servers");
            }

            turn = List.of();
            secret = "";
        }
        else if(!turn.isEmpty() && secret.isEmpty())
        {
            log.warn("Ignoring the TURN servers {}, because p2p.turn_secret is not set", turn);
            turn = List.of();
        }

        return new P2pConfiguration(urls(Configuration.getList("p2p.stun_urls"), "stun:", "stuns:"), turn, secret, apiUrl, apiUrl.isEmpty() ? "" : apiToken,
                Configuration.getLong("p2p.turn_ttl", MIN_TURN_TTL, MAX_TURN_TTL),
                Configuration.getInt("p2p.mailbox_max", 16, MAX_MAILBOX),
                Configuration.getInt("p2p.max_call_sessions_per_network", 1, 10_000),
                Configuration.getInt("p2p.max_call_sessions_per_account", 1, 64));
    }

    /**
     * Returns whether TURN credentials come from a TURN service's credential API, which is run by a third party.
     *
     * @return True if they do.
     */
    public boolean usesTurnApi()
    {
        return !this.turnApiUrl.isEmpty();
    }

    /**
     * Keeps only the configured ICE server URLs that use one of the allowed schemes, logging and dropping the rest.
     *
     * @param configured The configured URLs.
     * @param schemes The allowed URL schemes, such as {@code "stun:"} or {@code "turn:"}.
     * @return The URLs that use one of the allowed schemes.
     */
    private static List<String> urls(List<String> configured, String... schemes)
    {
        return configured.stream().filter(url ->
        {
            if(IceServer.isUrl(url, schemes))
            {
                return true;
            }

            log.warn("Ignoring the ICE server URL '{}', which is not a {} URL", url, String.join(" or ", schemes));
            return false;
        }).toList();
    }
}
