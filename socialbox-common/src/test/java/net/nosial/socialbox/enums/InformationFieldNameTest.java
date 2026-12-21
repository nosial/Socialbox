package net.nosial.socialbox.enums;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class InformationFieldNameTest
{
    @Test
    public void testPresenceFields()
    {
        assertTrue(InformationFieldName.STATUS.validate("BUSY"));
        assertFalse(InformationFieldName.STATUS.validate("busy"));
        assertFalse(InformationFieldName.STATUS.validate("SLEEPING"));
        assertTrue(InformationFieldName.ACCENT_COLOR.validate("TEAL"));
        assertFalse(InformationFieldName.ACCENT_COLOR.validate("#00FF00"));
        assertTrue(InformationFieldName.LAST_SEEN.validate(String.valueOf(System.currentTimeMillis() - 1000)));
        assertFalse(InformationFieldName.LAST_SEEN.validate(String.valueOf(System.currentTimeMillis() + 3_600_000)));
        assertFalse(InformationFieldName.LAST_SEEN.validate("yesterday"));
        assertFalse(InformationFieldName.LAST_SEEN.validate("-1"));
        assertFalse(InformationFieldName.LAST_SEEN.validate("1234567890123456"), "more digits than any time in ms");
        assertFalse(InformationFieldName.LAST_SEEN.validate("１２３"), "digits of another script");
        assertNull(InformationFieldName.STATUS.getRegistrationFlag());
    }

    /**
     * Names are labels shown to people, so none may hide control or bidi characters that make one pose as another
     * (core section 2.2).
     */
    @Test
    public void testNamesRefuseHiddenCharacters()
    {
        assertFalse(InformationFieldName.DISPLAY_NAME.validate("ab"));
        assertTrue(InformationFieldName.DISPLAY_NAME.validate("abc"));
        assertTrue(InformationFieldName.DISPLAY_NAME.validate("x".repeat(InformationFieldName.MAX_NAME_LENGTH)));
        assertFalse(InformationFieldName.DISPLAY_NAME.validate("x".repeat(InformationFieldName.MAX_NAME_LENGTH + 1)));
        assertFalse(InformationFieldName.DISPLAY_NAME.validate("   "));
        assertFalse(InformationFieldName.DISPLAY_NAME.validate(null));
        for(String hidden : new String[]{"\u0000", "\n", "‮", "⁦", "‏", "؜", "\u007F"})
        {
            assertFalse(InformationFieldName.DISPLAY_NAME.validate("Alice" + hidden + "Admin"), "U+" + Integer.toHexString(hidden.charAt(0)));
            assertFalse(InformationFieldName.FIRST_NAME.validate("Al" + hidden + "ice"));
        }

        assertTrue(InformationFieldName.DISPLAY_NAME.validate("Zoë Ångström 李"));
    }

    @Test
    public void testStructuredFields()
    {
        assertFalse(InformationFieldName.BIRTHDAY.validate(LocalDate.now().plusDays(1).toString()));
        assertFalse(InformationFieldName.BIRTHDAY.validate("2024-02-30"));
        assertFalse(InformationFieldName.BIRTHDAY.validate("2000-1-1"));
        assertTrue(InformationFieldName.BIRTHDAY.validate("2000-01-01"));
        assertFalse(InformationFieldName.URL.validate("javascript:alert(1)"));
        assertFalse(InformationFieldName.URL.validate("ftp://example.org"));
        assertFalse(InformationFieldName.URL.validate("https://"));
        assertFalse(InformationFieldName.URL.validate("file:///etc/passwd"));
        assertTrue(InformationFieldName.URL.validate("https://example.org/me"));
        assertFalse(InformationFieldName.EMAIL_ADDRESS.validate("not an email"));
        assertFalse(InformationFieldName.EMAIL_ADDRESS.validate("a@b.c\r\nBcc: x@y.z"));
        assertFalse(InformationFieldName.PHONE_NUMBER.validate("call me"));
        for(InformationFieldName field : InformationFieldName.values())
        {
            assertFalse(field.validate("x".repeat(InformationFieldName.MAX_VALUE_LENGTH + 1)), field.name());
            assertFalse(field.validate(""), field.name());
        }
    }

    @Test
    public void testBiographyAndLocation()
    {
        assertTrue(InformationFieldName.BIOGRAPHY.validate("Gardener\n\tand baker"));
        assertTrue(InformationFieldName.BIOGRAPHY.validate("x".repeat(2_000)));
        assertFalse(InformationFieldName.BIOGRAPHY.validate("x".repeat(2_001)));
        assertFalse(InformationFieldName.BIOGRAPHY.validate("\n \t"));
        assertFalse(InformationFieldName.BIOGRAPHY.validate("Gardener\u202E"));
        assertFalse(InformationFieldName.BIOGRAPHY.validate("Gardener\u0000"));
        assertTrue(InformationFieldName.LOCATION.validate("Porto, Portugal"));
        assertFalse(InformationFieldName.LOCATION.validate("Porto\nPortugal"));
        assertFalse(InformationFieldName.LOCATION.validate("x".repeat(101)));
        assertEquals(PrivacyState.CONTACTS, InformationFieldName.BIOGRAPHY.getDefaultPrivacy());
        assertEquals(PrivacyState.PRIVATE, InformationFieldName.LOCATION.getDefaultPrivacy());
    }

    @Test
    public void testDefaultsHideFromStrangers()
    {
        for(InformationFieldName field : InformationFieldName.values())
        {
            assertTrue(field.getDefaultPrivacy() != PrivacyState.PUBLIC, field + " starts public");
        }

        for(InformationFieldName field : Set.of(InformationFieldName.EMAIL_ADDRESS, InformationFieldName.PHONE_NUMBER, InformationFieldName.BIRTHDAY,
                InformationFieldName.LAST_SEEN))
        {
            assertEquals(PrivacyState.PRIVATE, field.getDefaultPrivacy(), field.name());
        }
    }
}
