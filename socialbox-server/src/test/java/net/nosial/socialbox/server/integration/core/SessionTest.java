package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.AccountState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionTest extends SocialboxTestCase
{
    @Test
    public void testMultipleSessions()
    {
        TestUser user = this.register("sessions", TestServers.COFFEE);
        this.signIn(user.identity());
        this.signIn(user.identity());
        List<AccountSession> sessions = user.client().settings().listSessions();
        assertEquals(3, sessions.size());
        assertTrue(sessions.stream().allMatch(session -> session.status() == SessionStatus.ACTIVE));

        AccountState state = user.client().resolveAccountState(user.address());
        assertEquals(user.identity().accountKeyPair().publicKey(), state.getAccountKey());
        assertEquals(3, state.countActiveSessions());
    }

    @Test
    public void testUnlistedSessionIsLimited()
    {
        TestUser user = this.register("unlisted", TestServers.TEAPOT);
        SocialboxClient unlisted = this.track(SocialboxClient.builder().session(SessionIdentity.generate(user.address())).connect());
        assertFalse(unlisted.getSessionInfo().authenticated());
        assertTrue(unlisted.getSessionInfo().flags().contains(SessionFlag.LOG_SESSION));
        assertTrue(unlisted.ping());
        assertError(StandardError.AUTHENTICATION_REQUIRED, () -> unlisted.sync().list(0, null));

        IdentityFile forger = IdentityFile.generate(user.address());
        AccountState state = unlisted.resolveAccountState(user.address());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> unlisted.settings().appendAccountLog(
                List.of(forger.addSession(state, unlisted.getSessionIdentity()))));
    }

    @Test
    public void testRevocation()
    {
        TestUser user = this.register("revoke", TestServers.TEAPOT);
        SessionIdentity phone = SessionIdentity.generate(user.address());
        AccountState state = user.client().resolveAccountState(user.address());
        user.client().settings().appendAccountLog(List.of(user.identity().addSession(state, phone)));

        SocialboxClient phoneClient = this.track(SocialboxClient.builder().session(phone).connect());
        assertTrue(phoneClient.getSessionInfo().authenticated());

        user.client().settings().revokeSession(user.identity(), phone.signingKeyPair().publicKey());
        assertError(StandardError.SESSION_EXPIRED, phoneClient::ping);
        assertRefused(StandardError.SESSION_NOT_ACTIVE, () -> this.track(SocialboxClient.builder().session(phone).connect()));

        AccountSession revoked = user.client().settings().listSessions().stream()
                .filter(session -> session.signingKey().equals(phone.signingKeyPair().publicKey())).findFirst().orElseThrow();
        assertEquals(SessionStatus.REVOKED, revoked.status());
    }
}
