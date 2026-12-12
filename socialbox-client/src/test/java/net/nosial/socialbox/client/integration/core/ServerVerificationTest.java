package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.VerificationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

public class ServerVerificationTest extends SocialboxTestCase
{
    @ParameterizedTest
    // The test servers run without TLS, and HTTP/3 needs it
    @EnumSource(value = TransportType.class, names = "HTTP3", mode = EnumSource.Mode.EXCLUDE)
    public void testDnsMismatchIsRefused(TransportType transport)
    {
        assertVerification(VerificationException.Reason.DNS_MISMATCH, () -> this.anonymous(TestServers.MALLORY, transport));
    }

    @Test
    public void testUnknownDomain()
    {
        assertError(StandardError.SERVER_UNAVAILABLE, () -> this.anonymous(TestServers.NONEXISTENT, TransportType.TCP));
    }
}
