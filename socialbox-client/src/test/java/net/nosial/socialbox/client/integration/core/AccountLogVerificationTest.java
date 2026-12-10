package net.nosial.socialbox.client.integration.core;

import net.nosial.socialbox.client.integration.support.SocialboxTestCase;
import net.nosial.socialbox.client.integration.support.TestServers;
import net.nosial.socialbox.client.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.exceptions.VerificationException;
import net.nosial.socialbox.objects.accounts.AccountState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class AccountLogVerificationTest extends SocialboxTestCase
{
    @Test
    public void testServerCannotForgeTheAccountLog()
    {
        TestUser john = this.register("john", TestServers.COFFEE);
        AccountState state = john.client().resolveAccountState(john.address());
        assertEquals(john.identity().accountKeyPair().publicKey(), state.getAccountKey());

        IdentityFile server = IdentityFile.generate(john.address());
        assertVerification(VerificationException.Reason.LOG_INVALID, () -> state.apply(server.addSession(state, SessionIdentity.generate(john.address()))));
    }
}
