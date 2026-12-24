package net.nosial.socialbox.client.objects;

import net.nosial.socialbox.exceptions.SocialboxException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RecoveryCodeTest
{
    @Test
    public void testRecoveryCodeRoundTrip()
    {
        RecoveryCode made = RecoveryCode.generate();
        String code = made.format();
        assertEquals(52, code.replace(" ", "").length());
        assertEquals(12, code.chars().filter(c -> c == ' ').count());
        assertEquals(made.publicKey(), RecoveryCode.parse(code.toLowerCase()).publicKey());
        assertThrows(SocialboxException.class, () -> RecoveryCode.parse("ABCD EFGH"));
    }

    @Test
    public void testMalformedCodesAreRefused()
    {
        String code = RecoveryCode.generate().format();
        assertThrows(SocialboxException.class, () -> RecoveryCode.parse(null));
        assertThrows(SocialboxException.class, () -> RecoveryCode.parse(""));
        assertThrows(SocialboxException.class, () -> RecoveryCode.parse(code.replace(code.charAt(0), '0')), "0 is not base32");
        assertThrows(SocialboxException.class, () -> RecoveryCode.parse(code.substring(0, code.length() - 1) + "!"));
        assertThrows(SocialboxException.class, () -> RecoveryCode.parse(code + "AAAA"), "too long");
        assertThrows(SocialboxException.class, () -> RecoveryCode.parse(code.substring(0, code.length() - 4)), "too short");
        assertThrows(SocialboxException.class, () -> RecoveryCode.parse(code.replace(" ", "\u200B")), "hidden characters");
    }

    @Test
    public void testSeparatorsAreIgnored()
    {
        RecoveryCode made = RecoveryCode.generate();
        String code = made.format();
        assertEquals(made.publicKey(), RecoveryCode.parse(code.replace(" ", "-")).publicKey());
        assertEquals(made.publicKey(), RecoveryCode.parse(code.replace(" ", "")).publicKey());
        assertEquals(made.publicKey(), RecoveryCode.parse("  " + code.replace(" ", "  ") + " ").publicKey());
    }

    @Test
    public void testTheUserTypesAGroupBack()
    {
        RecoveryCode code = RecoveryCode.generate();
        String[] groups = code.format().split(" ");
        assertEquals(RecoveryCode.GROUPS, groups.length);
        assertTrue(code.isGroup(12, groups[12].toLowerCase() + " "));
        assertFalse(code.isGroup(3, null));
        assertFalse(code.isGroup(3, ""));
        assertFalse(code.isGroup(3, code.format()));
    }
}
