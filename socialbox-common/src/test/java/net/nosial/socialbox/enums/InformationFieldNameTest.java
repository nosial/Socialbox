package net.nosial.socialbox.enums;

import org.junit.jupiter.api.Test;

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
        assertNull(InformationFieldName.STATUS.getRegistrationFlag());
    }
}
