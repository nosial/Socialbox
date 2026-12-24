package net.nosial.socialbox.server.classes;

import net.nosial.socialbox.server.enums.InvitationPolicy;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.management.ManagementPermission;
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
    private static final Set<ManagementPermission> ALL = ManagementPermission.ALL;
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
        assertEquals(List.of(new PeerAddress("alice", "example.org")), Administrators.addresses(null));
        assertEquals(Set.of(), ManagementConfiguration.parse(List.of("alice@example.org"), "other.org"));
    }

    @Test
    public void testListedActiveAccountQualifies()
    {
        assertTrue(Administrators.qualifies(account("alice", AccountStatus.ACTIVE), SESSION_CREATED, false, 0, false, 0));
    }

    @Test
    public void testOtherAccountsNeverQualify()
    {
        assertFalse(Administrators.qualifies(null, SESSION_CREATED, false, 0, false, 0));
        assertFalse(Administrators.qualifies(account("alice", AccountStatus.PENDING), SESSION_CREATED, false, 0, false, 0));
        assertFalse(Administrators.qualifies(account("alice", AccountStatus.DISABLED), SESSION_CREATED, false, 0, false, 0));
        assertFalse(Administrators.qualifies(account("alicebot", AccountStatus.ACTIVE), SESSION_CREATED, false, 0, false, 0));
    }

    @Test
    public void testRequiredFactorsMustPredateTheSession()
    {
        AccountRow alice = account("alice", AccountStatus.ACTIVE);
        assertFalse(Administrators.qualifies(alice, SESSION_CREATED, true, 0, false, 0));
        assertFalse(Administrators.qualifies(alice, SESSION_CREATED, true, SESSION_CREATED, false, 0));
        assertFalse(Administrators.qualifies(alice, SESSION_CREATED, true, SESSION_CREATED + 1, false, 0));
        assertTrue(Administrators.qualifies(alice, SESSION_CREATED, true, SESSION_CREATED - 1, false, 0));

        assertFalse(Administrators.qualifies(alice, SESSION_CREATED, true, 1, true, 0));
        assertFalse(Administrators.qualifies(alice, SESSION_CREATED, true, 1, true, SESSION_CREATED + 5));
        assertTrue(Administrators.qualifies(alice, SESSION_CREATED, true, 1, true, 2));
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
            if(method.getDefinition().getFunctionSet() == FunctionSet.MANAGEMENT)
            {
                assertFalse(method.getDefinition().allowsSession(remote), method.name());
                assertFalse(method.getDefinition().allowsSession(host), method.name());
            }
        }
    }

    @Test
    public void testChosenRegistrationReplacesTheConfiguredOne()
    {
        assertTrue(Configuration.getRegistrationConfiguration().enabled());
        Configuration.overrideRegistration(false, InvitationPolicy.EVERYONE);
        assertTrue(Configuration.isRegistrationOverridden());
        assertFalse(Configuration.getRegistrationConfiguration().enabled());
        assertFalse(Configuration.getLimitsConfiguration().getFlag(ServerProperty.REGISTRATION));
        assertTrue(Configuration.getLimitsConfiguration().getFlag(ServerProperty.MEMBER_INVITATIONS));

        Configuration.overrideRegistration(null, null);
        assertFalse(Configuration.isRegistrationOverridden());
        assertTrue(Configuration.getLimitsConfiguration().getFlag(ServerProperty.REGISTRATION));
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
        assertTrue(ServerMethod.MANAGEMENT_GET_SERVER.getDefinition().isEnabled());
        assertTrue(ServerMethod.MANAGEMENT_DELETE_ACCOUNT.getDefinition().isEnabled());
        assertTrue(ServerMethod.MANAGEMENT_DELETE_PICTURE.getDefinition().isEnabled());
        assertFalse(ServerMethod.MANAGEMENT_LIST_SPACES.getDefinition().isEnabled());
        assertFalse(ServerMethod.MANAGEMENT_WITHHOLD_ITEM.getDefinition().isEnabled());
        assertFalse(ServerMethod.MANAGEMENT_TRANSFER_BOT.getDefinition().isEnabled());

        Files.writeString(file, """
                capabilities:
                  enabled: "boards"
                """);
        Configuration.initialize(file);
        assertFalse(ServerMethod.MANAGEMENT_GET_SERVER.getDefinition().isEnabled());
    }

    @Test
    public void testTheOperatorHoldsTheCurrentHostKey(@TempDir Path directory) throws IOException
    {
        SigningKeyPair hostKey = SigningKeyPair.generate();
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, "instance:\n  domain: example.org\ncryptography:\n  host_private_key: \"" + hostKey.toPrivateString() + "\"\nmanagement:\n  host_sign_in: true\n");
        Configuration.initialize(file);

        SessionRow operator = hostSession("example.org", hostKey);
        assertTrue(Administrators.isAdministrator(operator));
        assertFalse(Administrators.isOperator(hostSession("example.org", SigningKeyPair.generate())), "a key the server replaced still operates it");
        assertFalse(Administrators.isOperator(hostSession("other.org", hostKey)));

        assertTrue(ServerMethod.MANAGEMENT_WITHHOLD_SPACE.getDefinition().allowsSession(operator));
        assertTrue(ServerMethod.INVITATIONS_CREATE.getDefinition().allowsSession(operator));
        assertTrue(ServerMethod.BOARDS_LIST_POSTS.getDefinition().allowsSession(operator));
        assertTrue(ServerMethod.BOTS_CREATE.getDefinition().allowsSession(operator));
        assertFalse(ServerMethod.BOTS_PRESS.getDefinition().allowsSession(operator), "hosts press no buttons");
        assertFalse(ServerMethod.BOTS_CREATE.getDefinition().allowsSession(hostSession("other.org", hostKey)));
        assertFalse(ServerMethod.INBOX_DELIVER.getDefinition().allowsSession(operator));
        assertFalse(ServerMethod.CHATS_DELIVER.getDefinition().allowsSession(operator));
        assertFalse(ServerMethod.BOARDS_CREATE.getDefinition().allowsSession(operator));
        assertFalse(ServerMethod.INBOX_SEND.getDefinition().allowsSession(operator));
        assertTrue(ServerMethod.INBOX_DELIVER.getDefinition().allowsSession(hostSession("other.org", hostKey)));
        assertFalse(ServerMethod.INVITATIONS_CREATE.getDefinition().allowsSession(hostSession("other.org", hostKey)));
    }

    @Test
    public void testTheHostFollowsItsSwitches(@TempDir Path directory) throws IOException
    {
        SigningKeyPair hostKey = SigningKeyPair.generate();
        SessionRow operator = hostSession("example.org", hostKey);
        this.configure(directory, hostKey, "host_sign_in: true\n  host_management: false");
        assertTrue(Administrators.isOperator(operator));
        assertFalse(Administrators.isAdministrator(operator));
        assertFalse(ServerMethod.MANAGEMENT_GET_SERVER.getDefinition().allowsSession(operator));
        assertTrue(ServerMethod.INVITATIONS_CREATE.getDefinition().allowsSession(operator), "invitations are not management");
        assertTrue(Administrators.list().isEmpty());
        assertTrue(ServerMethod.BOTS_CREATE.getDefinition().allowsSession(operator), "bots are not management");

        this.configure(directory, hostKey, "host_sign_in: true\n  host_bots: false");
        assertFalse(ServerMethod.BOTS_CREATE.getDefinition().allowsSession(operator));
        assertTrue(Administrators.isAdministrator(operator));

        this.configure(directory, hostKey, "host_management: true");
        assertFalse(Administrators.isOperator(operator), "an open session outlives the switch");
        assertFalse(ServerMethod.BOTS_CREATE.getDefinition().allowsSession(operator));
        assertFalse(ServerMethod.INVITATIONS_CREATE.getDefinition().allowsSession(operator));
        assertTrue(ServerMethod.INBOX_DELIVER.getDefinition().allowsSession(hostSession("other.org", hostKey)), "other servers stopped delivering");
    }

    @Test
    public void testWhoMayChangeWhom()
    {
        Set<ManagementPermission> promoter = Set.of(ManagementPermission.PROMOTE, ManagementPermission.ACCOUNTS);
        Set<ManagementPermission> moderator = Set.of(ManagementPermission.CONTENT);
        Set<ManagementPermission> none = Set.of();
        assertTrue(Administrators.mayChange(true, ALL, promoter, none), "the configured ones demote anyone who was promoted");
        assertTrue(Administrators.mayChange(false, promoter, none, Set.of(ManagementPermission.ACCOUNTS)));
        assertTrue(Administrators.mayChange(false, promoter, none, promoter));
        assertTrue(Administrators.mayChange(false, promoter, moderator, none));
        assertTrue(Administrators.mayChange(false, promoter, moderator, Set.of(ManagementPermission.CONTENT, ManagementPermission.ACCOUNTS)));
        assertFalse(Administrators.mayChange(false, promoter, none, moderator), "it gave what it does not hold");
        assertFalse(Administrators.mayChange(false, promoter, promoter, none), "promoters push each other out");
        assertFalse(Administrators.mayChange(false, moderator, none, moderator), "it may not promote at all");
    }

    private void configure(Path directory, SigningKeyPair hostKey, String setting) throws IOException
    {
        Path file = directory.resolve("socialbox.yml");
        Files.writeString(file, "instance:\n  domain: example.org\ncryptography:\n  host_private_key: \"" + hostKey.toPrivateString() + "\"\nmanagement:\n  " + setting + "\n");
        Configuration.initialize(file);
    }

    private static SessionRow hostSession(String domain, SigningKeyPair key)
    {
        return new SessionRow(UUID.randomUUID(), PeerAddress.host(domain), null, key.publicKey(), "test", "1", null, null, Set.of(), true, 0, 0, 0, SESSION_CREATED,
                SESSION_CREATED, false);
    }

    private static AccountRow account(String username, AccountStatus status)
    {
        return new AccountRow(UUID.randomUUID(), username, null, status, Set.of(), 1, 1, false, null);
    }

    private static SessionRow session(PeerAddress address, UUID accountUuid, boolean authenticated, boolean closed)
    {
        return new SessionRow(UUID.randomUUID(), address, accountUuid, null, "test", "1", null, null, Set.of(), authenticated, 0, 0, 0, SESSION_CREATED,
                SESSION_CREATED, closed);
    }
}
