package net.nosial.socialbox.client.integration.support;

import net.nosial.socialbox.client.classes.ServerResolver;

import java.nio.file.Path;

/**
 * The domains of the docker test environment (docker-compose.yml). The tests reach the servers through DNS mocks
 * (docker/test/dns-mocks.txt) that point at the ports the environment publishes on the host, the same way the
 * socialbox-php tests did.
 */
public final class TestServers
{
    /**
     * The coffee.com server, with every transport on one port (host port 8086).
     */
    public static final String COFFEE = "coffee.com";

    /**
     * The teapot.com server, with every transport on one port (host port 8087).
     */
    public static final String TEAPOT = "teapot.com";

    /**
     * A domain whose record points at coffee's server but publishes another host key.
     */
    public static final String MALLORY = "mallory.com";

    /**
     * A domain that can never have a Socialbox record (.invalid is reserved by RFC 2606).
     */
    public static final String NONEXISTENT = "socialbox.invalid";

    /**
     * The system property naming the mock file.
     */
    public static final String MOCKS_PROPERTY = "socialbox.dns.mocks";

    private static final String DEFAULT_MOCKS = "../docker/test/dns-mocks.txt";
    private static boolean installed;

    private TestServers()
    {
    }

    /**
     * Installs the DNS mocks into the default resolver, which every client of the tests uses.
     */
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
