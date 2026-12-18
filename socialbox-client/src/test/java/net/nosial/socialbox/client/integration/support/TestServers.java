package net.nosial.socialbox.client.integration.support;

import net.nosial.socialbox.client.classes.ServerResolver;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public final class TestServers
{
    public static final String COFFEE = "coffee.com";
    public static final String TEAPOT = "teapot.com";
    public static final String MILK = "milk.com";
    public static final String SUGAR = "sugar.com";
    public static final List<String> ALL = List.of(COFFEE, TEAPOT, MILK, SUGAR);
    public static final String MALLORY = "mallory.com";
    public static final String NONEXISTENT = "socialbox.invalid";
    public static final String MOCKS_PROPERTY = "socialbox.dns.mocks";
    private static final String DEFAULT_MOCKS = "../docker/test/dns-mocks.txt";
    public static final String SEED_PROPERTY = "socialbox.test.seed";
    public static final long SEED = Long.getLong(SEED_PROPERTY, new SecureRandom().nextLong());
    private static boolean installed;

    public static List<String> shuffled(String testId)
    {
        List<String> domains = new ArrayList<>(ALL);
        Collections.shuffle(domains, new Random(SEED ^ testId.hashCode()));
        return List.copyOf(domains);
    }

    public static synchronized void installDnsMocks()
    {
        if(installed)
        {
            return;
        }

        ServerResolver.getDefault().loadMocks(Path.of(System.getProperty(MOCKS_PROPERTY, DEFAULT_MOCKS)));
        installed = true;
    }
}
