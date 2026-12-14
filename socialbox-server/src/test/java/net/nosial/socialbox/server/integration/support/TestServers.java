package net.nosial.socialbox.server.integration.support;

import net.nosial.socialbox.client.classes.ServerResolver;

import java.nio.file.Path;
import java.util.List;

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
    private static boolean installed;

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
