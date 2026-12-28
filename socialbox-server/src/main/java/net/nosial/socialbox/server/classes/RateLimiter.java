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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import net.nosial.socialbox.classes.cryptography.ProofOfWork;
import net.nosial.socialbox.classes.encoding.Base64Url;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.server.annotations.RateLimit;
import net.nosial.socialbox.server.classes.configuration.RateLimitsConfiguration;
import net.nosial.socialbox.server.classes.rpc.RequestContext;
import net.nosial.socialbox.server.enums.RateLimitScope;

import java.net.InetAddress;
import java.time.Duration;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import net.nosial.socialbox.server.enums.RateClass;

public final class RateLimiter
{
    private static final Cache<String, Bucket> BUCKETS = Caffeine.newBuilder()
            .maximumSize(4_000_000)
            .expireAfter(new Expiry<String, Bucket>()
            {
                @Override
                public long expireAfterCreate(String key, Bucket bucket, long now)
                {
                    return bucket.refillNanos;
                }

                @Override
                public long expireAfterUpdate(String key, Bucket bucket, long now, long current)
                {
                    return bucket.refillNanos;
                }

                @Override
                public long expireAfterRead(String key, Bucket bucket, long now, long current)
                {
                    return bucket.refillNanos;
                }
            }).build();

    /**
     * Returns the rate limits configuration.
     *
     * @return The rate limits configuration.
     */
    private static RateLimitsConfiguration settings()
    {
        return Configuration.getRateLimitsConfiguration();
    }

    /**
     * Charges a call to its class's budget, before any limit of its own. Reads count per device (anonymous callers
     * per network) and writes per account. Host sessions (other servers) are held to their per-domain limits only.
     *
     * @param name The method's name, for the error.
     * @param rateClass The call's class.
     * @param context The request.
     */
    public static void acquireClass(String name, RateClass rateClass, RequestContext context)
    {
        if(context.isHost())
        {
            return;
        }

        RateLimitsConfiguration current = settings();
        double bot = BotPolicy.rateScale(context.getAddress());
        if(context.getAddress() == null)
        {
            String key = classKey(null, context);
            if(key != null)
            {
                acquireRefillable(key, scaled(current.anonymousPerMinute()), context);
                acquirePeerDomain("class/anonymous/", scaled(current.anonymousPerMinute()), 60, 1);
            }

            return;
        }

        switch(rateClass)
        {
            case READ -> acquireRefillable(classKey(RateClass.READ, context), (int) Math.max(1, Math.round(scaled(current.readPerMinute()) * bot)), context);
            case WRITE -> acquireRefillable(classKey(RateClass.WRITE, context), (int) Math.max(1, Math.round(scaled(current.writePerMinute()) * bot)), context);
        }
    }

    /**
     * Returns the bucket of the caller's class budget.
     *
     * @param rateClass The class, ignored for anonymous callers, who have one budget for every class.
     * @param context The request.
     * @return The bucket's key, null if the caller has none.
     */
    private static String classKey(RateClass rateClass, RequestContext context)
    {
        if(context.getAddress() == null)
        {
            String network = networkKey(context.getRemoteAddress());
            return network != null ? "class/anonymous/net/" + network : context.getSession() == null ? null :
                    "class/anonymous/anon/" + context.getSession().getUuid();
        }

        return rateClass == RateClass.READ ? "class/read/" + (context.getSession() == null ? context.getAddress() : context.getSession().getDeviceUuid()) :
                "class/write/" + context.getAddress();
    }

    private static final Cache<UUID, Integer> REFILLS_USED = Caffeine.newBuilder()
            .maximumSize(1_000_000)
            .expireAfterWrite(Duration.ofHours(12))
            .build();

    /**
     * Charges a class budget. A refusal offers the caller a proof of work that refills it, when the server allows refills.
     *
     * @param key The budget's key.
     * @param permits How many calls the budget holds.
     * @param context The request.
     */
    private static void acquireRefillable(String key, int permits, RequestContext context)
    {
        try
        {
            acquire(key, permits, 60);
        }
        catch(SocialboxException e)
        {
            int bits = refillBits();
            if(bits == 0 || context.getSession() == null)
            {
                throw e;
            }

            Map<String, Object> data = new HashMap<>();
            data.put(SocialboxException.RETRY_AFTER, e.getRetryAfter());
            UUID session = context.getSession().getUuid();
            data.put("refill", Map.of("challenge", Base64Url.encode(refillChallenge(session)), "bits", bits, "n", refillsUsed(session)));
            throw new SocialboxException(StandardError.RATE_LIMITED, e.getMessage(), data);
        }
    }

    /**
     * Returns the difficulty of a refill, {@code rate_limits.refill_bits}, 0 when refills are off.
     */
    private static int refillBits()
    {
        return settings().refillBits();
    }

    /**
     * Returns a session's refill challenge, {@code H(label("SB refill") || str(domain) || uuid(session) || int(n))}
     * with {@code n} the refills the session used.
     */
    private static byte[] refillChallenge(UUID session)
    {
        return ProofOfWork.refillChallenge(ServerIdentity.getDomain(), session, refillsUsed(session));
    }

    /**
     * Returns how many refills a session used, which its challenge names.
     */
    private static int refillsUsed(UUID session)
    {
        return REFILLS_USED.asMap().getOrDefault(session, 0);
    }

    /**
     * Refills the caller's class budgets for a solved refill challenge. Each payer (the account, or the network of an
     * anonymous caller) may refill {@code rate_limits.refills} times in 12 hours. Only class budgets refill; fan-out,
     * pair allowances, a method's own limits and lockouts never do.
     *
     * @param context The request.
     * @param solution The solution.
     * @throws SocialboxException With INCORRECT_ANSWER if it does not solve the challenge, RATE_LIMITED past the refills.
     */
    public static void refill(RequestContext context, long solution)
    {
        int bits = refillBits();
        if(bits == 0 || context.getSession() == null || context.isHost())
        {
            throw new SocialboxException(StandardError.FORBIDDEN, "This server does not refill budgets");
        }

        UUID session = context.getSession().getUuid();
        if(!ProofOfWork.check(refillChallenge(session), solution, bits))
        {
            throw new SocialboxException(StandardError.INCORRECT_ANSWER, "The proof of work does not solve the challenge");
        }

        Object payer = context.getAddress() == null ? classKey(null, context) : BotPolicy.payerOf(context.getAddress());
        acquire("refill/" + payer, settings().refills(), 12 * 3600);
        REFILLS_USED.asMap().merge(session, 1, Integer::sum);

        if(context.getAddress() == null)
        {
            BUCKETS.invalidate(classKey(null, context));
        }
        else
        {
            BUCKETS.invalidate(classKey(RateClass.READ, context));
            BUCKETS.invalidate(classKey(RateClass.WRITE, context));
        }
    }

    /**
     * Charges a call that reaches many accounts (mail to many recipients, grants) by the number it reaches. A bot draws
     * from its owner's budget, so many bots are no bigger than one account.
     *
     * @param context The request.
     * @param reached How many accounts the call reaches.
     */
    public static void acquireFanout(RequestContext context, int reached)
    {
        if(context.isHost() || reached <= 0)
        {
            return;
        }

        String payer = context.getAddress() == null ? "net/" + networkKey(context.getRemoteAddress()) : String.valueOf(
                BotPolicy.payerOf(context.getAddress()));
        acquire("class/fanout/" + payer, scaled(settings().fanoutPerMinute()), 60, reached);
    }

    /**
     * Charges a network (an address, or an IPv6 /64) for something it asks for that costs the server, such as a new
     * session; exempt networks are not charged.
     *
     * @param name The budget.
     * @param remote The client's address, may be null.
     * @param permits How many per window.
     * @param seconds The window.
     */
    public static void acquireNetwork(String name, InetAddress remote, int permits, int seconds)
    {
        String network = networkKey(remote);
        if(network != null && permits > 0)
        {
            acquire(name + "/" + network, scaled(permits), seconds);
            acquirePeerDomain(name + "/", scaled(permits), seconds, 1);
        }
    }

    /**
     * Charges the budget an attested peer domain's users share, {@code rate_limits.peer_scale} times a
     * single network's, so a domain forwarding for many users is not throttled as one network, and a malicious domain
     * inventing users still meets a bound. Does nothing for a caller that is not attested.
     *
     * @param name The budget.
     * @param permits How many per window.
     * @param seconds The window.
     * @param cost How many permits the call takes.
     */
    private static void acquirePeerDomain(String name, int permits, int seconds, int cost)
    {
        String domain = PeerAttestations.domainKey();
        if(domain != null)
        {
            int scaled = (int) Math.min(Integer.MAX_VALUE, (long) permits * PeerAttestations.peerScale());
            acquire(name + domain, scaled, seconds, cost);
        }
    }

    /**
     * Charges a call to a budget, which may be shared by many callers. A refusal offers the caller a retry after
     *
     * @param name The budget.
     * @param limits The rate limits.
     * @param context The request context.
     */
    public static void acquire(String name, RateLimit[] limits, RequestContext context)
    {
        for(RateLimit limit : limits)
        {
            String key = key(limit.scope(), context);
            if(key != null)
            {
                double bot = limit.scope() == RateLimitScope.SESSION || limit.scope() == RateLimitScope.ACCOUNT ? BotPolicy.rateScale(context.getAddress()) : 1.0;
                int permits = (int) Math.max(1, Math.round(scaled(limit.permits()) * bot));
                acquire(name + "/" + limit.scope() + "/" + key, permits, limit.seconds());
                if(limit.scope() == RateLimitScope.DOMAIN && context.getAddress() != null && !context.isHost() && !ServerIdentity.isLocal(context.getAddress()))
                {
                    int shared = (int) Math.min(Integer.MAX_VALUE, (long) permits * PeerAttestations.peerScale());
                    acquire(name + "/" + limit.scope() + "/domain/" + context.getAddress().domain(), shared, limit.seconds());
                }
                else if(limit.scope() == RateLimitScope.NETWORK && context.getAddress() == null)
                {
                    acquirePeerDomain(name + "/" + limit.scope() + "/", permits, limit.seconds(), 1);
                }
            }
        }
    }

    /**
     * Returns a method's permits scaled by {@code rate_limits.scale}, so an operator raises or lowers every limit at
     * once.
     *
     * @param permits The permits a method declares.
     * @return The permits in force, at least 1.
     */
    public static int scaled(int permits)
    {
        return (int) Math.max(1, Math.round(permits * settings().scale()));
    }

    /**
     * Takes one call from a named budget.
     *
     * @param key The budget's key.
     * @param permits How many calls the budget holds.
     * @param seconds How long it takes to refill the whole budget.
     * @throws SocialboxException With RATE_LIMITED if the budget is exhausted.
     */
    public static void acquire(String key, int permits, int seconds)
    {
        acquire(key, permits, seconds, 1);
    }

    /**
     * Takes several permits from a bucket at once.
     *
     * @param key The bucket.
     * @param permits The bucket's capacity.
     * @param seconds How long a full refill takes.
     * @param cost How many permits the call takes.
     * @throws SocialboxException With RATE_LIMITED and {@code data.retry_after} if the bucket holds too few.
     */
    public static void acquire(String key, int permits, int seconds, int cost)
    {
        Bucket bucket = BUCKETS.get(key, ignored -> new Bucket(permits, seconds));
        long wait = bucket.take(Math.min(cost, permits));
        if(wait > 0)
        {
            Refusals.limited(key);
            throw new SocialboxException(StandardError.RATE_LIMITED, "Too many requests, try again later",
                    Map.of(SocialboxException.RETRY_AFTER, Math.max(1, (wait + 999) / 1000)));
        }
    }

    /**
     * Returns the key a scope counts by.
     *
     * @param scope The scope.
     * @param context The request context.
     * @return The key, null if the limit does not apply to the session.
     */
    private static String key(RateLimitScope scope, RequestContext context)
    {
        String session = context.getSession() == null ? null : context.getSession().getDeviceUuid().toString();
        return switch(scope)
        {
            case SESSION -> session;
            case ACCOUNT -> context.isHost() ? null : context.getAddress() == null ? session : context.getAddress().toString();
            case DOMAIN -> context.getAddress() == null ? session : context.isHost() ? context.getAddress().domain() : context.getAddress().toString();
            case NETWORK -> context.getAddress() != null ? (context.isHost() ? null : "id/" + context.getAddress()) : networkKey(context.getRemoteAddress());
        };
    }

    /**
     * Returns whether an address belongs to a network exempt from limits counted by network address
     * ({@code rate_limits.exempt_networks}).
     *
     * @param address The address, may be null.
     * @return True if exempt.
     */
    public static boolean isExempt(InetAddress address)
    {
        return address != null && matches(settings().exempt(), address.getAddress());
    }

    /**
     * Returns whether an address is a reverse proxy of this server, whose forwarding headers name the real client.
     *
     * @param address The address.
     * @return True if trusted.
     */
    public static boolean isTrustedProxy(InetAddress address)
    {
        return address != null && matches(Configuration.getTransportConfiguration().trustedProxies(), address.getAddress());
    }

    /**
     * Returns the key a caller is counted under by network. It is an attested peer domain's user,
     * otherwise the address for IPv4 and its /64 for IPv6 (one subscriber's network), or null for an exempt or unknown
     * address. Every budget counted by network uses this one key.
     */
    public static String networkKey(InetAddress address)
    {
        return PeerAttestations.networkKey(ipKey(address));
    }

    /**
     * Returns the key a caller is counted under by network. It is an attested peer domain's user,
     * otherwise the address for IPv4 and its /64 for IPv6 (one subscriber's network), or null for an exempt or unknown
     * address. Every budget counted by network uses this one key
     *
     * @param address The address.
     * @return The key, or null.
     */
    private static String ipKey(InetAddress address)
    {
        if(address == null || isExempt(address))
        {
            return null;
        }

        byte[] bytes = address.getAddress();
        if(bytes.length == 16)
        {
            return HexFormat.of().formatHex(bytes, 0, 8) + "::/64";
        }

        return address.getHostAddress();
    }

    /**
     * Charges a budget that counts by an attested peer domain's user, or by the network of an anonymous caller.
     *
     * @param networks The networks that are exempt from limits counted by network.
     * @param bytes The caller's address.
     * @return True if the caller is exempt.
     */
    private static boolean matches(List<byte[][]> networks, byte[] bytes)
    {
        for(byte[][] network : networks)
        {
            byte[] base = network[0];
            byte[] mask = network[1];
            if(base.length != bytes.length)
            {
                continue;
            }

            boolean matches = true;
            for(int i = 0; i < base.length; i++)
            {
                if((base[i] & mask[i]) != (bytes[i] & mask[i]))
                {
                    matches = false;
                    break;
                }
            }

            if(matches)
            {
                return true;
            }
        }

        return false;
    }

    private static final class Bucket
    {
        private final double capacity;
        private final double refillPerMillisecond;
        private final long refillNanos;
        private double tokens;
        private long updated;

        /**
         * Creates a full bucket.
         *
         * @param permits The capacity.
         * @param seconds How long a full refill takes.
         */
        Bucket(int permits, int seconds)
        {
            this.capacity = Math.max(1, permits);
            this.refillPerMillisecond = this.capacity / (Math.max(1, seconds) * 1000.0);
            this.refillNanos = TimeUnit.SECONDS.toNanos(Math.max(1, seconds));
            this.tokens = this.capacity;
            this.updated = System.currentTimeMillis();
        }

        /**
         * Takes a token.
         *
         * @return 0 if a token was taken, otherwise how many milliseconds until one is available.
         */
        synchronized long take(double cost)
        {
            long now = System.currentTimeMillis();
            this.tokens = Math.min(this.capacity, this.tokens + (now - this.updated) * this.refillPerMillisecond);
            this.updated = now;
            if(this.tokens >= cost)
            {
                this.tokens -= cost;
                return 0;
            }

            return (long) Math.ceil((cost - this.tokens) / this.refillPerMillisecond);
        }
    }
}
