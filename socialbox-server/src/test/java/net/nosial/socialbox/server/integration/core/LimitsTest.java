package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.server.ServerInfo;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class LimitsTest extends SocialboxTestCase
{
    @Test
    public void testAdvertisedProperties()
    {
        ServerInfo coffee = this.anonymous(TestServers.COFFEE, TransportType.HTTP).getServer().information();
        ServerInfo teapot = this.anonymous(TestServers.TEAPOT, TransportType.HTTP).getServer().information();
        assertEquals(100, coffee.getProperty(ServerProperty.MAX_PAGE));
        assertEquals(ServerProperty.MAX_PAGE.getDefault(), teapot.getProperty(ServerProperty.MAX_PAGE));
        assertEquals(10, coffee.getProperty(ServerProperty.MAX_PRIVATE_MEMBERS));
        assertTrue(coffee.getFlag(ServerProperty.REGISTRATION));
        assertTrue(coffee.hasPropertiesWithinBounds() && teapot.hasPropertiesWithinBounds());
        for(ServerProperty property : ServerProperty.values())
        {
            assertTrue(coffee.properties().containsKey(property.getName()), property.getName());
        }

        assertTrue(coffee.supports(FunctionSet.BOARDS) && coffee.capabilities().contains("boards"));
        assertFalse(coffee.capabilities().contains("core"));
        assertTrue(coffee.properties().get("registration") instanceof Boolean);
    }

    @Test
    public void testDifferentLimitsInteroperate()
    {
        TestUser user = this.register("limits", TestServers.TEAPOT);
        SocialboxClient restored = this.track(SocialboxClient.restore(user.client().exportSession(true), null));
        user.client().close();
        assertTrue(restored.ping());

        TestUser john = this.register("john", TestServers.COFFEE);
        SocialboxClient remote = this.track(SocialboxClient.builder().session(john.client().getSessionIdentity()).server(TestServers.TEAPOT).connect());
        assertTrue(remote.getSessionInfo().authenticated());
    }
}
