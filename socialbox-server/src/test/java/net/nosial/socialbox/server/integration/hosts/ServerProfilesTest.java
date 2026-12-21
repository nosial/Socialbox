package net.nosial.socialbox.server.integration.hosts;

import net.nosial.socialbox.enums.FunctionSet;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.ServerProperty;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.objects.addresses.PeerAddress;
import net.nosial.socialbox.objects.server.ServerInfo;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ServerProfilesTest extends SocialboxTestCase
{
    @Test
    public void testAdvertisedFunctionSets()
    {
        for(String domain : TestServers.ALL)
        {
            Set<String> expected = TestServers.functionSets(domain).stream().filter(set -> set != FunctionSet.CORE && set != FunctionSet.MANAGEMENT)
                    .map(FunctionSet::getName).collect(Collectors.toSet());
            assertEquals(new TreeSet<>(expected), new TreeSet<>(this.information(domain).capabilities()), domain);
        }
    }

    @Test
    public void testAdvertisedSwitches()
    {
        this.assertFlags(TestServers.COFFEE, true, false, true, false, false, true);
        this.assertFlags(TestServers.TEAPOT, false, true, true, false, false, false);
        this.assertFlags(TestServers.MILK, false, true, true, true, false, false);
        this.assertFlags(TestServers.SUGAR, false, true, true, false, true, true);
        assertTrue(this.information(TestServers.SUGAR).getFlag(ServerProperty.MEMBER_INVITATIONS));
        for(String domain : List.of(TestServers.COFFEE, TestServers.TEAPOT, TestServers.MILK))
        {
            assertFalse(this.information(domain).getFlag(ServerProperty.MEMBER_INVITATIONS), domain);
        }
    }

    @Test
    public void testOnlyTheAdministratorSeesManagement()
    {
        for(String domain : List.of(TestServers.TEAPOT, TestServers.MILK, TestServers.SUGAR))
        {
            assertTrue(this.track(TestServers.administrator(domain)).management().isAvailable(), domain);
            assertFalse(this.register("member", domain).client().management().isAvailable(), domain);
        }
    }

    @Test
    public void testEveryServerSaysWhoItIs()
    {
        for(String domain : TestServers.ALL)
        {
            Peer host = this.anonymous(domain, TransportType.HTTP).resolvePeer(PeerAddress.host(domain));
            Map<InformationFieldName, String> profile = host.information().stream().collect(Collectors.toMap(InformationField::name, InformationField::value));
            assertEquals(domain, profile.get(InformationFieldName.DISPLAY_NAME).toLowerCase(Locale.ROOT) + ".com");
            assertTrue(profile.keySet().containsAll(List.of(InformationFieldName.BIOGRAPHY, InformationFieldName.URL, InformationFieldName.LOCATION,
                    InformationFieldName.ACCENT_COLOR)), domain);
            assertTrue(host.information().stream().allMatch(field -> field.privacy() == PrivacyState.PUBLIC), domain);
        }

        Peer remote = this.register("visitor", this.home).client().resolvePeer(PeerAddress.host(this.remote));
        assertEquals(PeerAddress.host(this.remote), remote.address());
        assertFalse(remote.information().isEmpty());
    }

    private ServerInfo information(String domain)
    {
        return this.anonymous(domain, TransportType.HTTP).getServer().information();
    }

    private void assertFlags(String domain, boolean registration, boolean invitation, boolean imports, boolean remoteBoards, boolean remoteChats, boolean privateSpaces)
    {
        ServerInfo information = this.information(domain);
        assertEquals(List.of(registration, invitation, imports, remoteBoards, remoteChats, privateSpaces), List.of(
                information.getFlag(ServerProperty.REGISTRATION), information.getFlag(ServerProperty.REGISTRATION_INVITATION),
                information.getFlag(ServerProperty.IMPORTS), information.getFlag(ServerProperty.BOARDS_REMOTE_CREATE),
                information.getFlag(ServerProperty.CHATS_REMOTE_CREATE), information.getFlag(ServerProperty.PRIVATE_SPACES)), domain);
    }
}
