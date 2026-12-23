package net.nosial.socialbox.server.integration.core;

import java.util.UUID;
import net.nosial.socialbox.enums.management.ManagementPermission;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.methods.ManagementMethods;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.StandingStatus;
import net.nosial.socialbox.objects.addresses.BoardAddress;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.boards.BoardItemView;
import net.nosial.socialbox.objects.boards.BoardSettings;
import org.junit.jupiter.api.function.Executable;
import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.exceptions.SocialboxException;
import net.nosial.socialbox.objects.bots.BotCreated;
import net.nosial.socialbox.server.integration.support.Servers;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Servers(home = {FunctionSet.BOARDS, FunctionSet.CHATS, FunctionSet.BOTS, FunctionSet.INBOX, FunctionSet.P2P, FunctionSet.REPORTS, FunctionSet.PROXY}, openRegistration = true)
public class PrivilegedMethodsTest extends SocialboxTestCase
{
    private static final List<StandardMethod> HOST_ONLY = List.of(StandardMethod.INBOX_DELIVER, StandardMethod.CHATS_DELIVER,
            StandardMethod.CHATS_DELIVER_SIGNAL, StandardMethod.CHATS_ADMIT_DIRECT, StandardMethod.P2P_DELIVER_SIGNALS);

    private Map<String, SocialboxClient> callers()
    {
        TestUser user = this.register("user", this.home);
        TestUser visitor = this.register("visitor", this.remote);
        BotCreated bot = user.client().bots().create(uniqueName("probe") + "bot", null);
        Map<String, SocialboxClient> callers = new LinkedHashMap<>();
        callers.put("account", user.client());
        callers.put("anonymous", this.anonymous(this.home, TransportType.TCP));
        callers.put("anonymous over HTTP", this.anonymous(this.home, TransportType.HTTP));
        callers.put("remote session", visitor.client().forDomain(this.home));
        callers.put("bot", this.track(SocialboxClient.builder().bot(bot.key()).connect()));
        return callers;
    }

    @Test
    public void testManagementIsHidden()
    {
        List<StandardMethod> management = Arrays.stream(StandardMethod.values()).filter(method -> method.getFunctionSet() == FunctionSet.MANAGEMENT)
                .toList();
        assertFalse(management.isEmpty());
        Map<StandardMethod, String> messages = new HashMap<>();
        for(Map.Entry<String, SocialboxClient> caller : this.callers().entrySet())
        {
            SocialboxClient client = caller.getValue();
            if(!caller.getKey().startsWith("anonymous"))
            {
                assertFalse(client.management().isAvailable(), caller.getKey());
            }

            for(StandardMethod method : management)
            {
                SocialboxException e = assertThrows(SocialboxException.class, () -> client.call(method, Map.of(), 10_000L, Object.class),
                        caller.getKey() + " " + method.getName());
                assertEquals(StandardError.RPC_METHOD_NOT_FOUND, e.getError(), caller.getKey() + " " + method.getName() + " " + e.getMessage());
                String previous = messages.putIfAbsent(method, e.getMessage());
                assertTrue(previous == null || previous.equals(e.getMessage()), method.getName() + " answers callers differently");
            }
        }
    }

    @Test
    public void testHostOnlyMethodsRefuseEveryoneElse()
    {
        for(Map.Entry<String, SocialboxClient> caller : this.callers().entrySet())
        {
            SocialboxClient client = caller.getValue();
            for(StandardMethod method : HOST_ONLY)
            {
                SocialboxException e = assertThrows(SocialboxException.class, () -> client.call(method, Map.of(), 10_000L, Object.class));
                assertEquals(StandardError.METHOD_NOT_ALLOWED, e.getError(), caller.getKey() + " " + method.getName() + " " + e.getMessage());
            }
        }
    }

    @Test
    public void testAdvertisedMethodsMatchEnforcement()
    {
        Set<StandardError> refusals = Set.of(StandardError.METHOD_NOT_ALLOWED, StandardError.METHOD_NOT_SUPPORTED_ON_TRANSPORT,
                StandardError.AUTHENTICATION_REQUIRED, StandardError.RPC_METHOD_NOT_FOUND, StandardError.BOT_REFUSED);
        for(Map.Entry<String, SocialboxClient> caller : this.callers().entrySet())
        {
            SocialboxClient client = caller.getValue();
            List<String> allowed = client.getAllowedMethodNames();
            for(StandardMethod method : HOST_ONLY)
            {
                assertFalse(allowed.contains(method.getName()), caller.getKey() + " is offered " + method.getName());
            }

            for(StandardMethod method : StandardMethod.values())
            {
                if(allowed.contains(method.getName()))
                {
                    continue;
                }

                SocialboxException e = assertThrows(SocialboxException.class, () -> client.call(method, Map.of(), 10_000L, Object.class),
                        caller.getKey() + " ran " + method.getName() + ", which it was not offered");
                assertTrue(refusals.contains(e.getError()), caller.getKey() + " " + method.getName() + " answered " + e.getError() + ": " + e.getMessage());
            }
        }
    }

    @Test
    public void testManagementCallsChangeNothing()
    {
        TestUser lookalike = this.register("administrator", this.home);
        TestUser victim = this.register("victim", this.home);
        BoardAddress board = victim.client().boards().create(uniqueName("victim"), BoardSettings.community("Victim", null)).board();
        BoardItemView post = victim.client().boards().post(board, "Still here", "Nobody withheld this", List.of());
        ManagementMethods management = lookalike.client().management();
        assertFalse(management.isAvailable());
        List<Executable> attempts = List.of(
                management::getServer,
                () -> management.listAccounts(null, null, 0),
                () -> management.getAccount(victim.address()),
                () -> management.listSessions(victim.address()),
                () -> management.closeSessions(victim.address()),
                () -> management.setAccountStatus(victim.address(), StandingStatus.DISABLED),
                () -> management.setVerified(lookalike.address(), true),
                () -> management.deleteInformationField(victim.address(), InformationFieldName.DISPLAY_NAME),
                () -> management.deletePicture(victim.address()),
                () -> management.listSpaces(FunctionSet.BOARDS, false, null, 0),
                () -> management.withholdItem(board, post.item().itemUuid()),
                () -> management.withholdSpace(board),
                () -> management.listReports(0),
                () -> management.getReports(victim.address().toString()),
                () -> management.deleteReports(victim.address().toString()),
                () -> management.listLog(0),
                () -> management.block(new PeerAddress("host", this.remote), null),
                () -> management.unblock(new PeerAddress("host", this.remote)),
                () -> management.listBlocks(0),
                () -> management.promote(lookalike.address(), ManagementPermission.ALL),
                () -> management.demote(victim.address()),
                management::listAdministrators,
                () -> management.setRegistration(false, "operator"),
                () -> management.listInvitations(0),
                () -> management.deleteInvitation(UUID.randomUUID()),
                () -> management.deleteFactors(victim.address(), true, true),
                management::getStatus,
                () -> management.getHostKeys(this.remote),
                () -> management.acceptHostKeys(this.remote, List.of()),
                () -> management.announce("Title", "Text"),
                () -> management.deleteAccount(victim.address()));
        for(Executable attempt : attempts)
        {
            assertError(StandardError.RPC_METHOD_NOT_FOUND, attempt);
        }

        assertTrue(victim.client().ping());
        assertEquals(DISPLAY_NAME, victim.client().getSelf().information().stream()
                .filter(field -> field.name() == InformationFieldName.DISPLAY_NAME).findFirst().orElseThrow().value());
        assertEquals(StandingStatus.ACTIVE, lookalike.client().getStanding(victim.address()).status());
        assertEquals(post.item().itemUuid(), victim.client().boards().getItems(board, List.of(post.item().itemUuid())).getFirst().item().itemUuid());
    }
}
