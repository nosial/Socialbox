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

package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.objects.p2p.IceServer;
import net.nosial.socialbox.server.classes.configuration.P2pConfiguration;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

public final class TurnCredentials
{
    private static final Logger log = LoggerFactory.getLogger(TurnCredentials.class);
    private static final int MAX_RESPONSE = 65_536;
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Cache<UUID, Fetched> FETCHED = Caffeine.newBuilder().maximumSize(100_000).expireAfterWrite(Duration.ofMillis(P2pConfiguration.MAX_TURN_TTL)).build();

    /**
     * Returns the configured ICE servers of an account, with fresh TURN credentials.
     *
     * @param account The account.
     * @return The servers, at most {@link IceServer#MAX_SERVERS}, empty when none is configured.
     */
    public static List<IceServer> iceServers(UUID account)
    {
        P2pConfiguration configuration = Configuration.getP2pConfiguration();
        long now = System.currentTimeMillis();
        List<IceServer> servers = new ArrayList<>(2);
        if(!configuration.stunUrls().isEmpty())
        {
            servers.add(new IceServer(configuration.stunUrls(), null, null, 0));
        }

        if(!configuration.turnUrls().isEmpty())
        {
            long expires = now + configuration.turnTtl();
            String username = username(expires, HexFormat.of().formatHex(Cryptography.randomBytes(16)));
            servers.add(new IceServer(configuration.turnUrls(), username, credential(configuration.turnSecret(), username), expires));
        }
        else if(configuration.usesTurnApi())
        {
            servers.addAll(fromApi(account, configuration, now));
        }

        return IceServer.usable(servers, now);
    }

    /**
     * Returns ICE servers for an account from the configured TURN credential API, using a cached response while it is still
     * sufficiently fresh. If the API request or response handling fails, returns an unexpired cached response when available,
     * otherwise an empty list.
     *
     * @param account The account whose cached TURN credentials are used and updated.
     * @param configuration The P2P configuration containing the TURN credential API URL, token, and TTL.
     * @param now The current time in milliseconds.
     * @return The usable ICE servers returned by the API or cache, or an empty list when none are available.
     */
    private static List<IceServer> fromApi(UUID account, P2pConfiguration configuration, long now)
    {
        Fetched cached = FETCHED.getIfPresent(account);
        if(cached != null && cached.expires() - now > configuration.turnTtl() / 2)
        {
            return cached.servers();
        }

        try
        {
            HttpRequest request = HttpRequest.newBuilder(URI.create(configuration.turnApiUrl())).timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + configuration.turnApiToken()).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"ttl\":" + configuration.turnTtl() / 1000 + "}")).build();
            HttpResponse<InputStream> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try(InputStream stream = response.body())
            {
                body = stream.readNBytes(MAX_RESPONSE);
            }

            if(response.statusCode() / 100 != 2)
            {
                throw new IOException("the credential API answered " + response.statusCode());
            }

            long expires = now + configuration.turnTtl();
            List<IceServer> servers = parse(body, expires, now);
            FETCHED.put(account, new Fetched(servers, expires));
            return servers;
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
        catch(Exception e)
        {
            // Never the request itself, which holds the token
            log.warn("Could not get TURN credentials from p2p.turn_api_url: {}", e.getMessage());
        }

        return cached != null && cached.expires() > now ? cached.servers() : List.of();
    }

    /**
     * Reads a credential API's answer. It is the WebRTC {@code iceServers} list, under {@code iceServers} as a list or
     * as one entry, or on its own. Entries a device could not use are dropped.
     *
     * @param body The answer.
     * @param expires When the credentials stop working (ms).
     * @param now The time (ms).
     * @return The usable servers.
     * @throws IOException If the answer is not JSON.
     */
    public static List<IceServer> parse(byte[] body, long expires, long now) throws IOException
    {
        JsonNode root = JSON.readTree(body);
        JsonNode entries = root != null && root.isArray() ? root : root == null ? null : root.get("iceServers");
        if(entries == null)
        {
            return List.of();
        }

        List<IceServer> servers = new ArrayList<>();
        for(JsonNode entry : entries.isObject() ? List.of(entries) : entries)
        {
            if(servers.size() == IceServer.MAX_SERVERS)
            {
                break;
            }

            JsonNode urls = entry.get("urls");
            List<String> list = new ArrayList<>();
            if(urls != null && urls.isTextual())
            {
                list.add(urls.textValue());
            }
            else if(urls != null && urls.isArray())
            {
                urls.forEach(url -> list.add(url.isTextual() ? url.textValue() : null));
            }

            String username = text(entry.get("username"));
            String credential = text(entry.get("credential"));
            IceServer server = new IceServer(list.contains(null) ? List.of() : list, username, credential,
                    username == null && credential == null ? 0 : expires);
            if(server.isUsable(now))
            {
                servers.add(server);
            }
        }

        return List.copyOf(servers);
    }

    /**
     * Returns the string value of a textual JSON node.
     *
     * @param node The JSON node to read.
     * @return The node's text value, or {@code null} when the node is {@code null} or not textual.
     */
    private static String text(JsonNode node)
    {
        return node != null && node.isTextual() ? node.textValue() : null;
    }

    /**
     * Returns a TURN username for credentials that expire at a time.
     *
     * @param expires When they expire (ms).
     * @param id A random id.
     * @return The username, the expiry in seconds and the id.
     */
    public static String username(long expires, String id)
    {
        return (expires / 1000) + ":" + id;
    }

    /**
     * Returns the TURN password of a username.
     *
     * @param secret The secret shared with the TURN server.
     * @param username The username.
     * @return The password.
     */
    public static String credential(String secret, String username)
    {
        try
        {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return Base64.getEncoder().encodeToString(mac.doFinal(username.getBytes(StandardCharsets.UTF_8)));
        }
        catch(GeneralSecurityException e)
        {
            throw new IllegalStateException("HMAC-SHA1 is unavailable", e);
        }
    }

    /**
     * Servers fetched from the credential API for one account.
     *
     * @param servers The servers.
     * @param expires When their credentials stop working (ms).
     */
    private record Fetched(List<IceServer> servers, long expires)
    {
    }
}
