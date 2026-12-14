package net.nosial.socialbox.server.classes;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class OutboundGuardTest
{
    @Test
    public void testInternalAddressesAreRefused()
    {
        for(String address : new String[]{"127.0.0.1", "10.1.2.3", "172.31.0.1", "192.168.1.1", "100.64.0.1", "169.254.169.254",
                "0.0.0.0", "192.0.2.1", "198.51.100.7", "203.0.113.9", "198.19.0.1", "240.0.0.1", "255.255.255.255", "224.0.0.1",
                "::", "::1", "::127.0.0.1", "::ffff:127.0.0.1", "64:ff9b::a00:1", "64:ff9b::7f00:1", "64:ff9b:1::1", "2002:7f00:1::",
                "2001::1", "2001:db8::1", "fc00::1", "fd12::1", "fe80::1", "fec0::1", "ff02::1", "100::1"})
        {
            assertFalse(OutboundGuard.isPublic(InetAddress.ofLiteral(address)), address);
        }
    }

    @Test
    public void testPublicAddressesPass()
    {
        for(String address : new String[]{"1.1.1.1", "8.8.8.8", "93.184.216.34", "2606:4700::1111", "2a00:1450:4001::1", "64:ff9b::101:101"})
        {
            assertTrue(OutboundGuard.isPublic(InetAddress.ofLiteral(address)), address);
        }
    }

    @Test
    public void testResolverIsInertUntilEnabled()
    {
        assertFalse(OutboundGuard.isGuarded("example.com"));
    }
}
