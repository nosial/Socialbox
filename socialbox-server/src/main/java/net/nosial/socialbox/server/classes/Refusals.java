package net.nosial.socialbox.server.classes;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.regex.Pattern;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public final class Refusals
{
    private static final Logger log = LoggerFactory.getLogger(Refusals.class);
    private static final Map<String, AtomicLong> COUNTS = new ConcurrentHashMap<>();
    private static final Pattern SCOPE = Pattern.compile("[A-Za-z_]+");
    private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("socialbox-refusals").daemon().factory());

    static
    {
        TIMER.scheduleWithFixedDelay(Refusals::report, 10, 10, TimeUnit.SECONDS);
    }

    /**
     * Counts a call refused because a budget ran out.
     *
     * @param key The budget's key; only its name and scope are kept, never whom it counts.
     */
    public static void limited(String key)
    {
        String[] parts = key.split("/", 3);
        count(parts.length >= 2 && SCOPE.matcher(parts[1]).matches() ? parts[0] + "/" + parts[1] : parts[0]);
    }

    /**
     * Counts a call refused because the server was busy.
     */
    public static void busy()
    {
        count("busy");
    }

    /**
     * Counts a call refused because the server was overloaded.
     *
     * @param name The kind of overload, such as "inbox" or "p2p".
     */
    private static void count(String name)
    {
        COUNTS.computeIfAbsent(name, ignored -> new AtomicLong()).incrementAndGet();
    }

    /**
     * Reports the counts and resets them.
     */
    private static void report()
    {
        Map<String, Long> counts = new TreeMap<>();
        for(String name : COUNTS.keySet())
        {
            long count = COUNTS.get(name).getAndSet(0);
            if(count > 0)
            {
                counts.put(name, count);
            }
        }

        if(!counts.isEmpty())
        {
            log.info("Refused for load in the last 10 s: {}", counts);
        }
    }
}
