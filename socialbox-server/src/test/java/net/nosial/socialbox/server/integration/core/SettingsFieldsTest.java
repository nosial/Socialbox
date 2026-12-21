package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.TransportType;
import net.nosial.socialbox.objects.InformationField;
import net.nosial.socialbox.objects.Peer;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestUser;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SettingsFieldsTest extends SocialboxTestCase
{
    private static final Map<InformationFieldName, String> SAMPLES = new EnumMap<>(Map.ofEntries(
            Map.entry(InformationFieldName.DISPLAY_NAME, "Sample Name"),
            Map.entry(InformationFieldName.FIRST_NAME, "Sample"),
            Map.entry(InformationFieldName.MIDDLE_NAME, "Middle"),
            Map.entry(InformationFieldName.LAST_NAME, "Person"),
            Map.entry(InformationFieldName.EMAIL_ADDRESS, "sample@example.org"),
            Map.entry(InformationFieldName.PHONE_NUMBER, "+1-555-555-0100"),
            Map.entry(InformationFieldName.BIRTHDAY, "1990-01-31"),
            Map.entry(InformationFieldName.URL, "https://example.org/sample"),
            Map.entry(InformationFieldName.STATUS, "BUSY"),
            Map.entry(InformationFieldName.LAST_SEEN, String.valueOf(System.currentTimeMillis() - 60_000)),
            Map.entry(InformationFieldName.ACCENT_COLOR, "TEAL"),
            Map.entry(InformationFieldName.BIOGRAPHY, "Grows apples.\nAnd pears."),
            Map.entry(InformationFieldName.LOCATION, "Sample Town")));

    @Test
    public void testEveryFieldRoundTrips()
    {
        TestUser user = this.register("fields", this.home);
        TestUser stranger = this.register("stranger", this.remote);
        assertEquals(Set.of(InformationFieldName.values()), SAMPLES.keySet(), "a field has no sample value");
        for(Map.Entry<InformationFieldName, String> sample : SAMPLES.entrySet())
        {
            InformationFieldName field = sample.getKey();
            if(user.client().settings().informationFieldExists(field))
            {
                assertTrue(user.client().settings().updateInformationField(field, sample.getValue()), field.name());
            }
            else
            {
                assertTrue(user.client().settings().addInformationField(field, sample.getValue(), null), field.name());
            }

            assertTrue(user.client().settings().updateInformationPrivacy(field, PrivacyState.PUBLIC), field.name());
            assertEquals(sample.getValue(), user.client().settings().getInformationField(field).value(), field.name());
        }

        assertEquals(SAMPLES.keySet(), names(stranger.client().resolvePeer(user.address())));
        for(InformationFieldName field : InformationFieldName.values())
        {
            assertTrue(user.client().settings().updateInformationPrivacy(field, PrivacyState.PRIVATE), field.name());
        }

        assertTrue(names(this.register("later", this.third).client().resolvePeer(user.address())).isEmpty());
        for(InformationFieldName field : InformationFieldName.values())
        {
            if(field == InformationFieldName.DISPLAY_NAME)
            {
                assertError(StandardError.FORBIDDEN, () -> user.client().settings().deleteInformationField(field));
                continue;
            }

            assertTrue(user.client().settings().deleteInformationField(field), field.name());
        }

        assertEquals(List.of(InformationFieldName.DISPLAY_NAME), user.client().settings().listInformationFields().stream()
                .map(InformationField::name).toList());
    }

    @Test
    public void testParallelAddsOneWins()
    {
        int sessions = 6;
        TestUser user = this.register("race", this.remote);
        List<SocialboxClient> clients = parallel(sessions, index -> index == 0 ? user.client() : this.signIn(user.identity()));
        List<Boolean> added = parallel(sessions, index -> clients.get(index).settings().addInformationField(InformationFieldName.FIRST_NAME,
                "Racer" + (char) ('a' + index), null));
        assertEquals(1, added.stream().filter(Boolean::booleanValue).count(), added.toString());
        String winner = "Racer" + (char) ('a' + added.indexOf(true));
        assertEquals(winner, user.client().settings().getInformationField(InformationFieldName.FIRST_NAME).value());
    }

    @Test
    public void testRefusalsKeepState()
    {
        TestUser alice = this.register("alice", this.third);
        TestUser bob = this.register("bob", this.third);
        assertError(StandardError.NOT_FOUND, () -> alice.client().settings().updateInformationPrivacy(InformationFieldName.MIDDLE_NAME,
                PrivacyState.PUBLIC));
        assertError(StandardError.NOT_FOUND, () -> alice.client().settings().updateInformationField(InformationFieldName.MIDDLE_NAME, "Middle"));

        String name = alice.client().settings().getInformationField(InformationFieldName.DISPLAY_NAME).value();
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().settings().updateInformationField(InformationFieldName.DISPLAY_NAME, ""));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> alice.client().settings().updateInformationField(InformationFieldName.DISPLAY_NAME,
                "x".repeat(10_000)));
        assertEquals(name, alice.client().settings().getInformationField(InformationFieldName.DISPLAY_NAME).value());

        alice.client().settings().addInformationField(InformationFieldName.EMAIL_ADDRESS, "alice@example.org", null);
        assertFalse(bob.client().settings().informationFieldExists(InformationFieldName.EMAIL_ADDRESS));
        assertError(StandardError.NOT_FOUND, () -> bob.client().settings().getInformationField(InformationFieldName.EMAIL_ADDRESS));
    }

    @Test
    public void testOnlyTheAccountReachesItsFields()
    {
        TestUser user = this.register("owner", this.fourth);
        user.client().settings().addInformationField(InformationFieldName.EMAIL_ADDRESS, "owner@example.org", null);
        SocialboxClient visitor = this.register("visitor", this.home).client().forDomain(this.fourth);
        SocialboxClient anonymous = this.anonymous(this.fourth, TransportType.HTTP);
        for(SocialboxClient caller : List.of(visitor, anonymous))
        {
            assertNoAccountRefusal(() -> caller.settings().getInformationField(InformationFieldName.EMAIL_ADDRESS));
            assertNoAccountRefusal(() -> caller.settings().listInformationFields());
            assertNoAccountRefusal(() -> caller.settings().informationFieldExists(InformationFieldName.EMAIL_ADDRESS));
            assertNoAccountRefusal(() -> caller.settings().addInformationField(InformationFieldName.FIRST_NAME, "Intruder", null));
            assertNoAccountRefusal(() -> caller.settings().updateInformationPrivacy(InformationFieldName.EMAIL_ADDRESS, PrivacyState.PUBLIC));
        }

        assertEquals(InformationFieldName.EMAIL_ADDRESS.getDefaultPrivacy(), user.client().settings()
                .getInformationField(InformationFieldName.EMAIL_ADDRESS).privacy());
        assertFalse(user.client().settings().informationFieldExists(InformationFieldName.FIRST_NAME));
    }

    private static Set<InformationFieldName> names(Peer peer)
    {
        return peer.information().stream().map(InformationField::name).collect(Collectors.toSet());
    }
}
