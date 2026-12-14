package net.nosial.socialbox.server.integration.core;

import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.client.abstracts.AbstractMethods;
import net.nosial.socialbox.server.integration.support.SocialboxTestCase;
import net.nosial.socialbox.server.integration.support.TestServers;
import net.nosial.socialbox.server.integration.support.TestUser;
import net.nosial.socialbox.enums.InformationFieldName;
import net.nosial.socialbox.enums.PrivacyState;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.objects.InformationField;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SettingsTest extends SocialboxTestCase
{
    @Test
    public void testInformationFieldLifecycle()
    {
        SocialboxClient client = this.register("fields", TestServers.COFFEE).client();
        assertFalse(client.settings().informationFieldExists(InformationFieldName.EMAIL_ADDRESS));
        assertTrue(client.settings().addInformationField(InformationFieldName.EMAIL_ADDRESS, "john@example.org", null));
        assertFalse(client.settings().addInformationField(InformationFieldName.EMAIL_ADDRESS, "other@example.org", null));

        InformationField field = client.settings().getInformationField(InformationFieldName.EMAIL_ADDRESS);
        assertEquals("john@example.org", field.value());
        assertEquals(InformationFieldName.EMAIL_ADDRESS.getDefaultPrivacy(), field.privacy());

        assertTrue(client.settings().updateInformationField(InformationFieldName.EMAIL_ADDRESS, "jane@example.org"));
        assertTrue(client.settings().updateInformationPrivacy(InformationFieldName.EMAIL_ADDRESS, PrivacyState.PUBLIC));
        field = client.settings().getInformationField(InformationFieldName.EMAIL_ADDRESS);
        assertEquals("jane@example.org", field.value());
        assertEquals(PrivacyState.PUBLIC, field.privacy());

        assertEquals(2, client.settings().listInformationFields().size());
        assertTrue(client.settings().deleteInformationField(InformationFieldName.EMAIL_ADDRESS));
        assertFalse(client.settings().deleteInformationField(InformationFieldName.EMAIL_ADDRESS));
        assertError(StandardError.NOT_FOUND, () -> client.settings().getInformationField(InformationFieldName.EMAIL_ADDRESS));
        assertError(StandardError.NOT_FOUND, () -> client.settings().updateInformationField(InformationFieldName.EMAIL_ADDRESS, "a@b.org"));
    }

    @Test
    public void testFieldValidation()
    {
        SocialboxClient client = this.register("validation", TestServers.TEAPOT).client();
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> client.settings().addInformationField(InformationFieldName.EMAIL_ADDRESS, "not-an-email", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> client.settings().addInformationField(InformationFieldName.PHONE_NUMBER, "12", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> client.settings().addInformationField(InformationFieldName.BIRTHDAY, "2000-13-45", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> client.settings().addInformationField(InformationFieldName.BIRTHDAY, "2999-01-01", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> client.settings().addInformationField(InformationFieldName.URL, "javascript:alert(1)", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> client.settings().addInformationField(InformationFieldName.FIRST_NAME, "J", null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> client.settings().addInformationField(InformationFieldName.FIRST_NAME, "x".repeat(51), null));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> client.call("settingsAddInformationField", AbstractMethods.parameters("field", "SHOE_SIZE", "value", "42"), 0));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> client.call("settingsAddInformationField", AbstractMethods.parameters("field", "URL"), 0));

        assertTrue(client.settings().addInformationField(InformationFieldName.PHONE_NUMBER, "+1-555-555-5555", null));
        assertTrue(client.settings().addInformationField(InformationFieldName.BIRTHDAY, "1990-01-31", null));
        assertTrue(client.settings().addInformationField(InformationFieldName.URL, "https://example.org/john", null));
        assertTrue(client.settings().addInformationField(InformationFieldName.FIRST_NAME, "<script>alert('x')</script>", null));
        assertEquals("<script>alert('x')</script>", client.settings().getInformationField(InformationFieldName.FIRST_NAME).value());
        assertTrue(client.settings().addInformationField(InformationFieldName.LAST_NAME, "Ünïcødé 名前", null));
        assertEquals("Ünïcødé 名前", client.settings().getInformationField(InformationFieldName.LAST_NAME).value());
    }

    @Test
    public void testRequiredFieldCannotBeDeleted()
    {
        SocialboxClient client = this.register("required", TestServers.COFFEE).client();
        assertError(StandardError.FORBIDDEN, () -> client.settings().deleteInformationField(InformationFieldName.DISPLAY_NAME));
    }

    @Test
    public void testPasswordManagement()
    {
        TestUser user = this.register("passwords", TestServers.COFFEE);
        SocialboxClient client = user.client();
        assertError(StandardError.NOT_FOUND, () -> client.settings().deletePassword("anything"));
        assertTrue(client.settings().setPassword("first password"));
        assertError(StandardError.CONFLICT, () -> client.settings().setPassword("second password"));
        assertError(StandardError.INCORRECT_ANSWER, () -> client.settings().updatePassword("second password", "wrong"));
        assertTrue(client.settings().updatePassword("second password", "first password"));
        assertError(StandardError.RPC_INVALID_ARGUMENTS, () -> client.call("settingsDeletePassword", AbstractMethods.parameters("password", "second password"), 0));
        assertError(StandardError.INCORRECT_ANSWER, () -> client.settings().deletePassword("first password"));
        assertTrue(client.settings().deletePassword("second password"));
        assertTrue(this.signIn(user.identity()).getSessionInfo().authenticated());
    }
}
