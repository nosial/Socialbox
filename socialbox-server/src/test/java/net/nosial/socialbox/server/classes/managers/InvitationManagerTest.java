package net.nosial.socialbox.server.classes.managers;

import net.nosial.socialbox.server.enums.InvitationPolicy;
import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.classes.cryptography.Totp;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.server.enums.ServerMethod;
import net.nosial.socialbox.server.objects.SessionRow;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class InvitationManagerTest
{
    @Test
    public void testWhoMayCreateInvitations()
    {
        for(InvitationPolicy policy : InvitationPolicy.values())
        {
            assertTrue(InvitationManager.mayCreate(policy, true, true, false), "the operator always may");
        }

        assertFalse(InvitationManager.mayCreate(InvitationPolicy.OPERATOR, false, true, false));
        assertTrue(InvitationManager.mayCreate(InvitationPolicy.ADMINISTRATORS, false, true, false));
        assertFalse(InvitationManager.mayCreate(InvitationPolicy.ADMINISTRATORS, false, false, false));
        assertTrue(InvitationManager.mayCreate(InvitationPolicy.EVERYONE, false, false, false));
        assertFalse(InvitationManager.mayCreate(InvitationPolicy.EVERYONE, false, false, true));
        assertEquals(InvitationPolicy.OPERATOR, InvitationPolicy.parse("off"));
        assertEquals(InvitationPolicy.OPERATOR, InvitationPolicy.parse("false"));
    }

    @Test
    public void testCodesAreReadAsTyped()
    {
        byte[] code = Cryptography.randomBytes(16);
        String text = Totp.base32Encode(code);
        assertEquals(26, text.length());
        assertArrayEquals(code, InvitationManager.decode(text));
        assertArrayEquals(code, InvitationManager.decode(" " + text.toLowerCase().replaceAll("(.{4})", "$1-") + " "));
        for(String wrong : List.of("", "-", "not a code!", text.substring(1), text + "AA"))
        {
            assertEquals(StandardError.INCORRECT_ANSWER, assertThrows(SocialboxException.class, () -> InvitationManager.decode(wrong)).getError(), wrong);
        }
    }

    @Test
    public void testPendingInvitationAllowsOnlyItsAnswer()
    {
        PeerAddress alice = new PeerAddress("alice", "example.org");
        SessionRow session = new SessionRow(UUID.randomUUID(), alice, UUID.randomUUID(), null, "test", "1", null,
                Set.of(SessionFlag.REGISTRATION_REQUIRED, SessionFlag.VER_INVITATION, SessionFlag.LOG_IMPORT, SessionFlag.VER_TERMS_OF_SERVICE), false, 1, 0, 0, 0, 0, false);
        assertTrue(ServerMethod.VERIFICATION_ANSWER_INVITATION.allowsState(session));
        assertTrue(ServerMethod.SESSIONS_GET_STATE.allowsState(session));
        assertTrue(ServerMethod.SESSIONS_CLOSE.allowsState(session));
        assertFalse(ServerMethod.ACCOUNTS_IMPORT_LOG.allowsState(session));
        assertFalse(ServerMethod.DOCUMENTS_ACCEPT_TERMS_OF_SERVICE.allowsState(session));
        assertFalse(ServerMethod.SETTINGS_ADD_INFORMATION_FIELD.allowsState(session));

        session.removeFlags(SessionFlag.VER_INVITATION);
        assertTrue(ServerMethod.ACCOUNTS_IMPORT_LOG.allowsState(session));
        assertFalse(ServerMethod.VERIFICATION_ANSWER_INVITATION.allowsState(session));
        assertFalse(ServerMethod.DOCUMENTS_ACCEPT_TERMS_OF_SERVICE.allowsState(session));
        assertFalse(ServerMethod.SETTINGS_SET_PASSWORD.allowsState(session));

        session.removeFlags(SessionFlag.LOG_IMPORT);
        assertTrue(ServerMethod.DOCUMENTS_ACCEPT_TERMS_OF_SERVICE.allowsState(session));
        assertFalse(ServerMethod.ACCOUNTS_IMPORT_LOG.allowsState(session));
    }
}
