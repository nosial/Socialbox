package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.cryptography.SigningKeyPair;
import net.nosial.socialbox.server.classes.configuration.ManagementConfiguration;
import net.nosial.socialbox.server.enums.AccountStatus;
import net.nosial.socialbox.server.enums.ServerMethod;
import net.nosial.socialbox.server.objects.AccountRow;
import net.nosial.socialbox.server.objects.SessionRow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AdministratorsTest
{
    private static final Set<String> ADMINISTRATORS = Set.of("alice");
    private static final long SESSION_CREATED = 10_000;

    @BeforeEach
    public void configure(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, """
                instance:
                  domain: example.org
                capabilities:
                  enabled: "inbox"
                management:
                  administrators:
                    - Alice@Example.org
                    - bob@other.org
                    - newsbot@example.org
                    - host@example.org
                    - not an address
                """);
        Configuration.initialize(file);
    }

    @AfterEach
    public void reset()
    {
        Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
    }

    @Test
    public void testOnlyLocalAccountsAreAdministrators()
    {
        assertEquals(Set.of("alice"), Configuration.getManagementConfiguration().administrators());
        assertTrue(Administrators.isListed("alice"));
        assertFalse(Administrators.isListed("bob"));
        assertFalse(Administrators.isListed("newsbot"));
        assertEquals(List.of(new PeerAddress("alice", "example.org")), Administrators.addresses());
        assertEquals(Set.of(), ManagementConfiguration.parse(List.of("alice@example.org"), "other.org"));
    }

    @Test
    public void testListedActiveAccountQualifies()
    {
        assertTrue(Administrators.qualifies(account("alice", AccountStatus.ACTIVE), ADMINISTRATORS, SESSION_CREATED, false, 0, false, 0));
    }

    @Test
    public void testOtherAccountsNeverQualify()
    {
        assertFalse(Administrators.qualifies(null, ADMINISTRATORS, SESSION_CREATED, false, 0, false, 0));
        assertFalse(Administrators.qualifies(account("alice", AccountStatus.PENDING), ADMINISTRATORS, SESSION_CREATED, false, 0, false, 0));
        assertFalse(Administrators.qualifies(account("alice", AccountStatus.DISABLED), ADMINISTRATORS, SESSION_CREATED, false, 0, false, 0));
        assertFalse(Administrators.qualifies(account("carol", AccountStatus.ACTIVE), ADMINISTRATORS, SESSION_CREATED, false, 0, false, 0));
        assertFalse(Administrators.qualifies(account("alicebot", AccountStatus.ACTIVE), Set.of("alicebot"), SESSION_CREATED, false, 0, false, 0));
    }

    @Test
    public void testRequiredFactorsMustPredateTheSession()
    {
        AccountRow alice = account("alice", AccountStatus.ACTIVE);
        assertFalse(Administrators.qualifies(alice, ADMINISTRATORS, SESSION_CREATED, true, 0, false, 0));
        assertFalse(Administrators.qualifies(alice, ADMINISTRATORS, SESSION_CREATED, true, SESSION_CREATED, false, 0));
        assertFalse(Administrators.qualifies(alice, ADMINISTRATORS, SESSION_CREATED, true, SESSION_CREATED + 1, false, 0));
        assertTrue(Administrators.qualifies(alice, ADMINISTRATORS, SESSION_CREATED, true, SESSION_CREATED - 1, false, 0));

        assertFalse(Administrators.qualifies(alice, ADMINISTRATORS, SESSION_CREATED, true, 1, true, 0));
        assertFalse(Administrators.qualifies(alice, ADMINISTRATORS, SESSION_CREATED, true, 1, true, SESSION_CREATED + 5));
        assertTrue(Administrators.qualifies(alice, ADMINISTRATORS, SESSION_CREATED, true, 1, true, 2));
    }

    @Test
    public void testSessionsThatAreNotSignedInLocallyNeverAdminister()
    {
        PeerAddress alice = new PeerAddress("alice", "example.org");
        assertFalse(Administrators.isAdministrator(null));
        assertFalse(Administrators.isAdministrator(session(alice, null, true, false)));
        assertFalse(Administrators.isAdministrator(session(new PeerAddress("alice", "other.org"), null, true, false)));
        assertFalse(Administrators.isAdministrator(session(null, null, false, false)));
        assertFalse(Administrators.isAdministrator(session(alice, UUID.randomUUID(), false, false)));
        assertFalse(Administrators.isAdministrator(session(alice, UUID.randomUUID(), true, true)));
        assertFalse(Administrators.isAdministrator(session(new PeerAddress("carol", "example.org"), UUID.randomUUID(), true, false)));
    }

    @Test
    public void testManagementRefusesOtherDomains()
    {
        SessionRow remote = session(new PeerAddress("alice", "example.org"), null, true, false);
        SessionRow host = session(PeerAddress.host("other.org"), null, true, false);
        for(ServerMethod method : ServerMethod.values())
        {
            if(method.getFunctionSet() == FunctionSet.MANAGEMENT)
            {
                assertFalse(method.allowsSession(remote), method.name());
                assertFalse(method.allowsSession(host), method.name());
            }
        }
    }

    @Test
    public void testManagementIsNeverAdvertisedAndFollowsTheFunctionSets()
    {
        Configuration.initialize(Path.of("/nonexistent/socialbox.yml"));
        assertTrue(Configuration.getCapabilitiesConfiguration().isEnabled(FunctionSet.MANAGEMENT));
        assertTrue(Configuration.getCapabilitiesConfiguration().advertised().contains(FunctionSet.INBOX));
        assertFalse(Configuration.getCapabilitiesConfiguration().advertised().contains(FunctionSet.MANAGEMENT));
    }

    @Test
    public void testMethodsFollowTheEnabledFunctionSets(@TempDir Path directory) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, """
                capabilities:
                  enabled: "inbox,management"
                """);
        Configuration.initialize(file);
        assertTrue(ServerMethod.MANAGEMENT_GET_SERVER.isEnabled());
        assertTrue(ServerMethod.MANAGEMENT_DELETE_ACCOUNT.isEnabled());
        assertTrue(ServerMethod.MANAGEMENT_DELETE_PICTURE.isEnabled());
        assertFalse(ServerMethod.MANAGEMENT_LIST_SPACES.isEnabled());
        assertFalse(ServerMethod.MANAGEMENT_WITHHOLD_ITEM.isEnabled());
        assertFalse(ServerMethod.MANAGEMENT_TRANSFER_BOT.isEnabled());
        assertFalse(ServerMethod.MANAGEMENT_LIST_REPORTS.isEnabled());

        Files.writeString(file, """
                capabilities:
                  enabled: "boards"
                """);
        Configuration.initialize(file);
        assertFalse(ServerMethod.MANAGEMENT_GET_SERVER.isEnabled());
    }

    @Test
    public void testTheOperatorHoldsTheCurrentHostKey(@TempDir Path directory) throws IOException
    {
        SigningKeyPair hostKey = SigningKeyPair.generate();
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, "instance:\n  domain: example.org\ncryptography:\n  host_private_key: \"" + hostKey.toPrivateString() + "\"\n");
        Configuration.initialize(file);

        SessionRow operator = hostSession("example.org", hostKey);
        assertTrue(Administrators.isAdministrator(operator));
        assertFalse(Administrators.isOperator(hostSession("example.org", SigningKeyPair.generate())), "a key the server replaced still operates it");
        assertFalse(Administrators.isOperator(hostSession("other.org", hostKey)));

        assertTrue(ServerMethod.MANAGEMENT_WITHHOLD_SPACE.allowsSession(operator));
        assertTrue(ServerMethod.INVITATIONS_CREATE.allowsSession(operator));
        assertTrue(ServerMethod.BOARDS_LIST_POSTS.allowsSession(operator));
        assertFalse(ServerMethod.INBOX_DELIVER.allowsSession(operator));
        assertFalse(ServerMethod.CHATS_DELIVER.allowsSession(operator));
        assertFalse(ServerMethod.BOARDS_CREATE.allowsSession(operator));
        assertFalse(ServerMethod.INBOX_SEND.allowsSession(operator));
        assertTrue(ServerMethod.INBOX_DELIVER.allowsSession(hostSession("other.org", hostKey)));
        assertFalse(ServerMethod.INVITATIONS_CREATE.allowsSession(hostSession("other.org", hostKey)));
    }

    private static SessionRow hostSession(String domain, SigningKeyPair key)
    {
        return new SessionRow(UUID.randomUUID(), PeerAddress.host(domain), null, key.publicKey(), "test", "1", null, Set.of(), true, 0, 0, 0, SESSION_CREATED,
                SESSION_CREATED, false);
    }

    private static AccountRow account(String username, AccountStatus status)
    {
        return new AccountRow(UUID.randomUUID(), username, null, status, Set.of(), 1, 1, false, null);
    }

    private static SessionRow session(PeerAddress address, UUID accountUuid, boolean authenticated, boolean closed)
    {
        return new SessionRow(UUID.randomUUID(), address, accountUuid, null, "test", "1", null, Set.of(), authenticated, 0, 0, 0, SESSION_CREATED,
                SESSION_CREATED, closed);
    }
}
