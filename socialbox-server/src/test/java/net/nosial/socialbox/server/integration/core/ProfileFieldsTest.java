package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.StandardError;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ProfileFieldsTest extends SocialboxTestCase
{
    @Test
    public void testPresenceFields()
    {
        TestUser alice = this.register("alice", TestServers.COFFEE);
        assertTrue(alice.client().settings().addInformationField(InformationFieldName.STATUS, "BUSY", null));
        assertTrue(alice.client().settings().addInformationField(InformationFieldName.ACCENT_COLOR, "TEAL", PrivacyState.PUBLIC));
        assertTrue(alice.client().settings().addInformationField(InformationFieldName.LAST_SEEN, String.valueOf(System.currentTimeMillis()), null));
        assertEquals("BUSY", alice.client().settings().getInformationField(InformationFieldName.STATUS).value());
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().settings().updateInformationField(InformationFieldName.STATUS,
                "SLEEPING"));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().settings().updateInformationField(InformationFieldName.LAST_SEEN,
                String.valueOf(System.currentTimeMillis() + 86_400_000L)));
    }
}
