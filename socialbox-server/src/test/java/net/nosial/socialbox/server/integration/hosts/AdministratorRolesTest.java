package net.nosial.socialbox.server.integration.hosts;

import net.nosial.socialbox.classes.cryptography.Cryptography;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.methods.ManagementMethods;
import net.nosial.socialbox.client.objects.IdentityFile;
import net.nosial.socialbox.enums.PeerFlag;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.SessionFlag;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.enums.notifications.NotificationCategory;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.management.ManagementAdministrator;
import net.nosial.socialbox.objects.management.ManagementHostKeys;
import net.nosial.socialbox.objects.management.ManagementLogEntry;
import net.nosial.socialbox.objects.management.ManagementStatus;
import net.nosial.socialbox.objects.server.HostKeyFingerprint;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AdministratorRolesTest extends SocialboxTestCase
{
    private static final String PASSWORD = "a password for the administrators";
    private static final String DOMAIN = TestServers.TEAPOT;

    @Test
    public void testPromotionWorksUntilDemotion()
    {
        ManagementMethods keeper = this.track(TestServers.administrator(DOMAIN)).management();
        TestUser helper = this.helper("helper");
        TestUser member = this.register("member", DOMAIN);
        ManagementMethods management = helper.client().management();
        assertFalse(management.isAvailable());

        assertTrue(keeper.because("Helps with accounts").promote(helper.address(), Set.of(ManagementPermission.ACCOUNTS)));
        assertFalse(keeper.promote(helper.address(), Set.of(ManagementPermission.ACCOUNTS)));
        assertTrue(management.isAvailable());
        assertTrue(management.because("Asked for it").setVerified(member.address(), true));
        assertError(StandardError.RPC_METHOD_NOT_FOUND, () -> management.listBlocks(1));
        assertError(StandardError.RPC_METHOD_NOT_FOUND, () -> management.promote(member.address(), Set.of(ManagementPermission.ACCOUNTS)));
        List<String> offered = helper.client().getAllowedMethodNames();
        assertTrue(offered.contains(StandardMethod.MANAGEMENT_SET_VERIFIED.getName()));
        assertFalse(offered.contains(StandardMethod.MANAGEMENT_BLOCK.getName()));
        assertTrue(helper.client().getSelf().flags().contains(PeerFlag.ADMINISTRATOR));
        this.awaitNotification(helper, NotificationCategory.ACCOUNT_ADMINISTRATOR.getName());

        ManagementAdministrator listed = management.listAdministrators().stream().filter(entry -> entry.address().equals(helper.address())).findFirst().orElseThrow();
        assertFalse(listed.configured());
        assertEquals(new PeerAddress(TestServers.ADMINISTRATOR, DOMAIN), listed.promotedBy());
        ManagementLogEntry logged = keeper.listLog(helper.address(), member.address().toString(), StandardMethod.MANAGEMENT_SET_VERIFIED, 1).items().getFirst();
        assertEquals("Asked for it", logged.reason());
        assertTrue(keeper.listLog(helper.address(), helper.address().toString(), null, 1).items().isEmpty());

        assertError(StandardError.FORBIDDEN, () -> keeper.setAccountStatus(helper.address(), StandingStatus.DISABLED));
        assertTrue(keeper.demote(helper.address()));
        assertFalse(keeper.demote(helper.address()));
        assertFalse(management.isAvailable());
        assertError(StandardError.RPC_METHOD_NOT_FOUND, () -> management.setVerified(member.address(), false));
        assertFalse(helper.client().getSelf().flags().contains(PeerFlag.ADMINISTRATOR));
    }

    @Test
    public void testNobodyReachesPastTheirRole()
    {
        ManagementMethods keeper = this.track(TestServers.administrator(DOMAIN)).management();
        PeerAddress configured = new PeerAddress(TestServers.ADMINISTRATOR, DOMAIN);
        TestUser first = this.helper("first");
        TestUser second = this.helper("second");
        Set<ManagementPermission> promoter = Set.of(ManagementPermission.PROMOTE, ManagementPermission.CONTENT);
        keeper.promote(first.address(), promoter);
        ManagementMethods management = first.client().management();

        assertError(StandardError.FORBIDDEN, () -> management.promote(first.address(), ManagementPermission.ALL));
        assertError(StandardError.FORBIDDEN, () -> management.demote(first.address()));
        assertError(StandardError.FORBIDDEN, () -> management.demote(configured));
        assertError(StandardError.FORBIDDEN, () -> management.promote(second.address(), Set.of(ManagementPermission.ACCOUNTS)));
        assertError(StandardError.FORBIDDEN, () -> keeper.demote(configured));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> keeper.promote(second.address(), Set.of()));
        assertError(StandardError.NOT_FOUND, () -> keeper.promote(randomAddress("nobody", DOMAIN), promoter));
        assertError(StandardError.NOT_FOUND, () -> keeper.promote(this.register("foreign", TestServers.COFFEE).address(), promoter));

        assertTrue(management.promote(second.address(), promoter));
        assertError(StandardError.FORBIDDEN, () -> management.demote(second.address()));
        assertError(StandardError.FORBIDDEN, () -> second.client().management().demote(first.address()));
        assertTrue(this.track(TestServers.operator(DOMAIN)).management().demote(second.address()));
        assertTrue(keeper.demote(first.address()));
    }

    @Test
    public void testPromotionNeedsAPasswordOlderThanTheSession()
    {
        ManagementMethods keeper = this.track(TestServers.administrator(DOMAIN)).management();
        TestUser careless = this.register("careless", DOMAIN);
        assertTrue(keeper.promote(careless.address(), ManagementPermission.ALL));
        assertFalse(careless.client().management().isAvailable());
        careless.client().settings().setPassword(PASSWORD);
        assertFalse(careless.client().management().isAvailable());
        assertTrue(this.again(careless).management().isAvailable());
        assertTrue(keeper.demote(careless.address()));
    }

    @Test
    public void testTheRoleEndsWithAMove()
    {
        ManagementMethods keeper = this.track(TestServers.administrator(DOMAIN)).management();
        TestUser former = this.helper("former");
        keeper.promote(former.address(), ManagementPermission.ALL);
        assertError(StandardError.FORBIDDEN, () -> keeper.deleteAccount(former.address()));

        PeerAddress next = randomAddress("former", TestServers.COFFEE);
        SocialboxClient moved = this.track(former.client().moving().moveTo(former.identity(), next, registrationHandler(next.domain())));
        assertFalse(moved.management().isAvailable());
        assertTrue(keeper.listAdministrators().stream().noneMatch(entry -> entry.address().username().equals(former.address().username())));
    }

    @Test
    public void testLostFactorsAreDeletedWithAWarning()
    {
        ManagementMethods keeper = this.track(TestServers.administrator(DOMAIN)).management();
        TestUser forgetful = this.register("forgetful", DOMAIN);
        assertFalse(keeper.deleteFactors(forgetful.address(), true, true));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> keeper.deleteFactors(forgetful.address(), false, false));
        forgetful.client().settings().setPassword(PASSWORD);
        assertTrue(this.signIn(forgetful.identity()).getSessionState().flags().contains(SessionFlag.VER_PASSWORD));

        assertTrue(keeper.deleteFactors(forgetful.address(), true, false));
        assertFalse(this.signIn(forgetful.identity()).getSessionState().flags().contains(SessionFlag.VER_PASSWORD));
        this.awaitNotification(forgetful, NotificationCategory.ACCOUNT_FACTORS.getName());
    }

    @Test
    public void testRegistrationIsChosenAndHandedBack()
    {
        ManagementMethods keeper = this.track(TestServers.administrator(TestServers.SUGAR)).management();
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> keeper.setRegistration(null, "friends"));
        TestUser member = this.register("member", TestServers.SUGAR);
        String code = member.client().invitations().create().code();
        try
        {
            assertTrue(keeper.setRegistration(true, null));
            assertTrue(keeper.getServer().registration());
            assertTrue(keeper.getServer().registrationSet());
            assertTrue(this.anonymous(TestServers.SUGAR, TransportType.TCP).getServerInfo().getFlag(ServerProperty.REGISTRATION));
            SocialboxClient open = this.signIn(IdentityFile.generate(randomAddress("open", TestServers.SUGAR)));
            assertFalse(open.getSessionState().flags().contains(SessionFlag.VER_INVITATION));

            assertTrue(keeper.setRegistration(false, "administrators"));
            assertFalse(keeper.setRegistration(false, "administrators"));
            assertError(StandardError.FORBIDDEN, () -> member.client().invitations().create());
            assertFalse(this.signIn(IdentityFile.generate(randomAddress("late", TestServers.SUGAR))).verification().answerInvitation(code),
                    "a member's code outlived the right to invite");
        }
        finally
        {
            keeper.setRegistration(null, null);
        }

        assertFalse(keeper.getServer().registrationSet());
        assertEquals("everyone", keeper.getServer().invitations());
        assertTrue(this.signIn(IdentityFile.generate(randomAddress("friend", TestServers.SUGAR))).verification().answerInvitation(code));
    }

    @Test
    public void testStatusAndHostKeys()
    {
        ManagementMethods keeper = this.track(TestServers.administrator(DOMAIN)).management();
        ManagementStatus status = keeper.getStatus();
        assertNotNull(status.version());
        assertTrue(status.started() < System.currentTimeMillis());
        assertTrue(status.connections() > 0);
        assertTrue(status.diskTotal() >= status.diskFree());

        ManagementHostKeys keys = keeper.getHostKeys(TestServers.COFFEE);
        assertFalse(keys.published().isEmpty());
        assertError(StandardError.CONFLICT, () -> keeper.acceptHostKeys(TestServers.COFFEE, List.of(new HostKeyFingerprint(Cryptography.randomBytes(32), 0))));
        assertEquals(keys.known(), keeper.getHostKeys(TestServers.COFFEE).known(), "refused keys were kept");
        assertTrue(keeper.acceptHostKeys(TestServers.COFFEE, keys.published()));
        assertEquals(keys.published(), keeper.getHostKeys(TestServers.COFFEE).known());
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> keeper.getHostKeys(DOMAIN));
    }

    @Test
    public void testAnnouncementsReachEveryoneAndAreRare()
    {
        ManagementMethods keeper = this.track(TestServers.administrator(DOMAIN)).management();
        TestUser member = this.register("member", DOMAIN);
        String title = "Maintenance " + uniqueName("on");
        assertTrue(eventually(() ->
        {
            try
            {
                return keeper.announce(title, "The server restarts at noon");
            }
            catch(SocialboxException e)
            {
                assertEquals(StandardError.RATE_LIMITED, e.getError());
                return false;
            }
        }, sent -> sent, 90_000));
        assertLimited(StandardError.RATE_LIMITED, () -> keeper.announce(title, "Again"));
        assertEquals(title, this.awaitNotification(member, NotificationCategory.ACCOUNT_ANNOUNCEMENT.getName()).content().title());
    }

    private TestUser helper(String prefix)
    {
        TestUser user = this.register(prefix, DOMAIN);
        user.client().settings().setPassword(PASSWORD);
        return new TestUser(user.identity(), this.again(user), user.recoveryCode());
    }

    private SocialboxClient again(TestUser user)
    {
        return this.track(SocialboxClient.builder().identity(user.identity()).challengeHandler(challengeHandler(PASSWORD, null)).connect());
    }
}
