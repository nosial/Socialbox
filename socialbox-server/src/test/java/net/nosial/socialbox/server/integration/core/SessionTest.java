package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.client.objects.SessionIdentity;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.client.methods.SyncMethods;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.CursorPage;
import net.nosial.socialbox.objects.sync.SyncRecord;
import net.nosial.socialbox.enums.accounts.SessionStatus;
import net.nosial.socialbox.objects.accounts.AccountSession;
import net.nosial.socialbox.objects.accounts.AccountState;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SessionTest extends SocialboxTestCase
{
    @Test
    public void testMultipleSessions()
    {
        TestUser user = this.register("sessions", this.home);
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
        TestUser user = this.register("unlisted", this.remote);
        assertRefused(StandardError.NOT_REGISTERED, () -> this.track(SocialboxClient.builder().session(SessionIdentity.generate(user.address())).connect()));
        assertRefused(StandardError.NOT_REGISTERED, () -> this.track(SocialboxClient.builder()
                .session(SessionIdentity.generate(randomAddress("nobody", this.remote))).connect()));

        IdentityFile forger = IdentityFile.generate(user.address());
        AccountState state = user.client().resolveAccountState(user.address());
        assertError(StandardError.ACCOUNT_LOG_INVALID, () -> user.client().settings().appendAccountLog(
                List.of(forger.addSession(state, SessionIdentity.generate(user.address())))));
    }

    @Test
    public void testRevocation()
    {
        TestUser user = this.register("revoke", this.remote);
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

    @Test
    public void testRevocationWhileWriting() throws Exception
    {
        TestUser user = this.register("busy", this.home);
        SessionIdentity phone = SessionIdentity.generate(user.address());
        AccountState state = user.client().resolveAccountState(user.address());
        user.client().settings().appendAccountLog(List.of(user.identity().addSession(state, phone)));
        user.client().rotateRootSecret(List.of());
        SocialboxClient phoneClient = this.track(SocialboxClient.builder().session(phone).connect());

        AtomicInteger written = new AtomicInteger();
        AtomicReference<RuntimeException> stopped = new AtomicReference<>();
        Thread writer = Thread.ofVirtual().start(() ->
        {
            for(int i = 0; i < 400; i++)
            {
                try
                {
                    phoneClient.sync().put(SyncMethods.SETTINGS, "r" + i, new byte[]{(byte) i});
                    written.incrementAndGet();
                }
                catch(RuntimeException e)
                {
                    stopped.set(e);
                    return;
                }
            }
        });

        eventually(written::get, count -> count >= 3);
        user.client().settings().revokeSession(user.identity(), phone.signingKeyPair().publicKey());
        int afterRevocation = countRecords(user.client());
        writer.join(30_000);
        assertTrue(stopped.get() != null || written.get() == 400, "the writer never noticed");
        assertError(StandardError.SESSION_EXPIRED, phoneClient::ping);
        assertTrue(countRecords(user.client()) <= afterRevocation + 1, "records written after the revocation");
    }

    private static int countRecords(SocialboxClient client)
    {
        int count = 0;
        long after = 0;
        while(true)
        {
            CursorPage<SyncRecord> page = client.sync().list(after, null);
            count += page.items().size();
            if(!page.more())
            {
                return count;
            }

            after = page.cursor();
        }
    }
}
